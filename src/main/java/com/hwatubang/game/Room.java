package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 게임 방. 방마다 가상 스레드 하나에서 게임을 순서대로 진행하고,
 * 사람의 입력은 ask()로 기다린다. 시간이 지나거나 연결이 끊기면 AI가 대신 둔다.
 */
public abstract class Room implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(Room.class);
    /** 연결이 끊긴 사람을 기다리는 시간 */
    private static final long RECONNECT_GRACE_MS = 8000;

    public final String id = UUID.randomUUID().toString().substring(0, 8);
    public final GameType type;
    public final long stake;
    protected final List<Player> players;
    protected final RoomHost host;
    protected volatile String msg = "";
    protected volatile boolean closed;

    private final AtomicInteger pidSeq = new AtomicInteger();
    private final Map<Player, Pending> pendings = new ConcurrentHashMap<>();

    private record Pending(Player p, int pid, Map<String, Object> msg, long deadline) {}

    protected Room(GameType type, long stake, List<Player> players, RoomHost host) {
        this.type = type;
        this.stake = stake;
        this.players = new ArrayList<>(players);
        this.host = host;
        for (int i = 0; i < this.players.size(); i++) this.players.get(i).seat = i;
    }

    public void start() {
        Thread.ofVirtual().name("room-" + id).start(this);
    }

    @Override
    public final void run() {
        try {
            play();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("room {} crashed", id, e);
            broadcast(Map.of("t", "error", "text", "게임 진행 중 오류가 나서 방을 닫습니다."));
        } finally {
            closed = true;
            host.roomClosed(this);
        }
    }

    protected abstract void play() throws InterruptedException;

    protected abstract Map<String, Object> view(Player viewer);

    public boolean closed() {
        return closed;
    }

    public final long createdAt = System.currentTimeMillis();

    /** 친구 방 코드. 일반 매칭으로 만든 방이면 null */
    public volatile String code;

    /** 관전하는 사람들의 연결 (손패는 보이지 않는다) */
    private final java.util.Set<Conn> spectators = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public int watchers() {
        spectators.removeIf(c -> !c.isOpen());
        return spectators.size();
    }

    /** 관전 시작: 방 정보와 지금 상태를 보낸다 */
    public void addSpectator(Conn c) {
        spectators.add(c);
        Map<String, Object> m = matchedMsg(null);
        m.put("spectator", true);
        c.send(m);
        for (int i = 0; i < 3; i++) {
            try {
                c.send(Map.of("t", "state", "s", view(null)));
                break;
            } catch (RuntimeException e) {
                // 게임 스레드가 상태를 바꾸는 중이면 한 번 더
            }
        }
    }

    public void removeSpectator(Conn c) {
        spectators.remove(c);
    }

    /** 방이 닫힐 때 관전하던 사람에게 알린다 */
    public void endSpectators() {
        for (Conn c : spectators) c.send(Map.of("t", "watchEnd", "text", "게임이 끝나 방이 닫혔습니다."));
        spectators.clear();
    }

    /** 이 사람을 뺀 나머지 자리 이름 (최근 판 기록용) */
    public String othersOf(Player me) {
        return players.stream().filter(p -> p != me).map(p -> p.name + (p.ai ? "(AI)" : ""))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /** 관리자 화면용 요약: 방 정보와 자리마다 누가 앉았는지 */
    public Map<String, Object> adminInfo() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("game", type.title);
        m.put("stake", stake);
        m.put("createdAt", createdAt);
        m.put("code", code);
        m.put("msg", msg);
        List<Map<String, Object>> seats = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("name", p.name);
            s.put("avatar", p.avatar);
            s.put("ai", p.ai);
            s.put("level", p.level);
            s.put("userId", p.userId);
            s.put("money", p.money);
            s.put("online", p.ai || p.online());
            s.put("left", p.left);
            seats.add(s);
        }
        m.put("seats", seats);
        return m;
    }

    public Player playerOf(Long userId) {
        for (Player p : List.copyOf(players)) if (!p.ai && userId.equals(p.userId)) return p;
        return null;
    }

    /** 판을 시작할 때 부른다: 지금 연결이 끊긴 사람을 표시해 둔다 */
    protected void markRoundStart() {
        for (Player p : List.copyOf(players)) p.awayAtStart = !p.ai && !p.left && !p.online();
    }

    /**
     * 판이 끝났을 때 부른다: 판이 시작할 때부터 끝날 때까지 연결이 끊겨 있던 사람(한 판을 통째로 비운 사람)은
     * 방에서 뺀다. 그 판의 손익은 이미 반영되어 있다.
     * @return 아직 방에 남은 사람이 있으면 true (없으면 방을 닫는다)
     */
    protected boolean dropAway() {
        for (Player p : List.copyOf(players)) {
            if (p.ai || p.left || !p.awayAtStart || p.online()) continue;
            p.left = true;
            p.conn = null;
            host.detach(p, this);
            log.info("room {}: user {} removed after a whole game disconnected", id, p.userId);
        }
        return anyHumanPresent();
    }

    protected boolean anyHumanPresent() {
        return players.stream().anyMatch(p -> !p.ai && !p.left);
    }

    /* ---------- 보내기 ---------- */

    protected void send(Player p, Object m) {
        Conn c = p.conn;
        if (c != null && !p.left) c.send(m);
    }

    protected void broadcast(Object m) {
        for (Player p : List.copyOf(players)) send(p, m);
        for (Conn c : spectators) c.send(m);
    }

    /** 자리 주인이 AI로 바뀐 것을 알리는 글 (AI는 머니가 모자라면 새 AI와 바뀐다) */
    protected static String swapText(Player out, Player in) {
        return out.name + (out.ai ? " 님이 머니가 떨어져 나가고 " : " 님이 나가고 ") + in.name + " 님이 들어왔습니다";
    }

    protected void tellSwaps(List<String> texts) {
        if (!texts.isEmpty()) broadcast(Map.of("t", "info", "text", String.join(" · ", texts)));
    }

    protected void say(String text) {
        msg = text;
    }

    protected void sendState(Player p) {
        Map<String, Object> m = new HashMap<>();
        m.put("t", "state");
        m.put("s", view(p));
        send(p, m);
    }

    protected void broadcastState() {
        for (Player p : List.copyOf(players)) if (p.online()) sendState(p);
        if (!spectators.isEmpty()) {
            Map<String, Object> m = new HashMap<>();
            m.put("t", "state");
            m.put("s", view(null));
            for (Conn c : spectators) c.send(m);
        }
    }

    protected void fx(String text) throws InterruptedException {
        broadcast(Map.of("t", "fx", "text", text));
        pause(750);
    }

    /** 족보 연출: 글자와 함께 해당 화투패를 보여준다 */
    protected void fx(String text, List<Integer> cards) throws InterruptedException {
        broadcast(Map.of("t", "fx", "text", text, "cards", cards));
        pause(1500);
    }

    protected void pause(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }

    public Map<String, Object> matchedMsg(Player p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", "matched");
        m.put("room", id);
        m.put("game", type.code);
        m.put("stake", stake);
        if (code != null) m.put("code", code);
        m.put("mySeat", p == null ? 0 : p.seat);
        m.put("seats", players.stream().map(Player::brief).toList());
        return m;
    }

    /* ---------- 입력 ---------- */

    /** 사람에게 묻고 답을 기다린다. 시간이 지나거나 자리를 비우면 null */
    protected JsonNode ask(Player p, String kind, Map<String, Object> data, long timeoutMs) throws InterruptedException {
        if (p.ai || p.left) return null;
        Pending pd = open(p, kind, data, timeoutMs);
        try {
            while (true) {
                long now = System.currentTimeMillis();
                if (gaveUp(pd, now)) return null;
                JsonNode a = p.inbox.poll(Math.min(pd.deadline() - now, 300), TimeUnit.MILLISECONDS);
                if (a != null && a.path("pid").asInt() == pd.pid()) return a;
            }
        } finally {
            end(pd);
        }
    }

    /**
     * 여러 사람에게 한꺼번에 묻는다. 답하는 대로(시간이 지나거나 자리를 비우면 null) 방 스레드에서 done을 부른다.
     * AI와 나간 사람에게는 묻지 않고 done도 부르지 않는다.
     */
    protected void askAll(List<Player> ps, String kind, Function<Player, Map<String, Object>> data, long timeoutMs,
                          BiConsumer<Player, JsonNode> done) throws InterruptedException {
        List<Pending> wait = new ArrayList<>();
        for (Player p : ps) if (!p.ai && !p.left) wait.add(open(p, kind, data.apply(p), timeoutMs));
        try {
            while (!wait.isEmpty()) {
                for (Pending pd : List.copyOf(wait)) {
                    JsonNode a = pd.p().inbox.poll();
                    boolean mine = a != null && a.path("pid").asInt() == pd.pid();
                    if (!mine && !gaveUp(pd, System.currentTimeMillis())) continue;
                    wait.remove(pd);
                    end(pd);
                    done.accept(pd.p(), mine ? a : null);
                }
                if (!wait.isEmpty()) Thread.sleep(60);
            }
        } finally {
            wait.forEach(this::end);
        }
    }

    private Pending open(Player p, String kind, Map<String, Object> data, long timeoutMs) {
        p.inbox.clear();
        int pid = pidSeq.incrementAndGet();
        Map<String, Object> m = new LinkedHashMap<>(data);
        m.put("t", "prompt");
        m.put("pid", pid);
        m.put("kind", kind);
        Pending pd = new Pending(p, pid, m, System.currentTimeMillis() + timeoutMs);
        pendings.put(p, pd);
        sendPrompt(pd);
        return pd;
    }

    /** 더 기다리지 않는다: 시간 초과, 나감, 오래 끊김 */
    private static boolean gaveUp(Pending pd, long now) {
        Player p = pd.p();
        if (now >= pd.deadline() || p.left) return true;
        if (p.online()) return false;
        if (p.goneSince == 0) p.goneSince = now;
        return now - p.goneSince > RECONNECT_GRACE_MS;
    }

    private void end(Pending pd) {
        pendings.remove(pd.p(), pd);
        send(pd.p(), Map.of("t", "promptEnd", "pid", pd.pid()));
    }

    private void sendPrompt(Pending pd) {
        Map<String, Object> m = new LinkedHashMap<>(pd.msg());
        m.put("ms", Math.max(0, pd.deadline() - System.currentTimeMillis()));
        send(pd.p(), m);
    }

    /* ---------- WebSocket 스레드에서 부르는 것들 ---------- */

    public void onAction(Long userId, JsonNode a) {
        Player p = playerOf(userId);
        if (p != null) p.inbox.offer(a);
    }

    public void onReconnect(Long userId, Conn c) {
        Player p = playerOf(userId);
        if (p == null || p.left) return;
        p.conn = c;
        p.goneSince = 0;
        Map<String, Object> m = matchedMsg(p);
        m.put("reconnect", true);
        c.send(m);
        for (int i = 0; i < 3; i++) {
            try {
                sendState(p);
                break;
            } catch (RuntimeException e) {
                // 게임 스레드가 상태를 바꾸는 중이면 한 번 더
            }
        }
        Pending pd = pendings.get(p);
        if (pd != null) sendPrompt(pd);
    }

    public void onDisconnect(Long userId, Conn c) {
        Player p = playerOf(userId);
        if (p != null && p.conn == c) p.conn = null;
    }

    /** 채팅 한 줄 최대 길이 */
    public static final int CHAT_MAX = 40;

    /**
     * 방 안 채팅. 10초에 5번, 0.7초에 1번까지만 받는다.
     * @return 사용자에게 알릴 문장 (막혔을 때). 보냈으면 null
     */
    public String onChat(Long userId, String raw) {
        Player p = playerOf(userId);
        if (p == null || p.left) return null;
        String text = cleanChat(raw);
        if (text.isEmpty()) return null;
        long now = System.currentTimeMillis();
        synchronized (p.chatTimes) {
            while (!p.chatTimes.isEmpty() && now - p.chatTimes.peekFirst() > 10_000) p.chatTimes.pollFirst();
            Long last = p.chatTimes.peekLast();
            if (p.chatTimes.size() >= 5 || (last != null && now - last < 700)) return "채팅을 너무 빨리 보내고 있습니다. 잠시 뒤에 보내 주세요.";
            p.chatTimes.addLast(now);
        }
        broadcast(Map.of("t", "chat", "seat", p.seat, "name", p.name, "text", text));
        return null;
    }

    /** 줄바꿈·제어 문자를 없애고, 공백을 하나로 줄이고, 길이를 자른다 */
    static String cleanChat(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("[\\p{Cc}\\p{Cf}&&[^\\u200D]]", " ").replaceAll("\\s+", " ").strip();
        int n = s.codePointCount(0, s.length());
        if (n > CHAT_MAX) s = s.substring(0, s.offsetByCodePoints(0, CHAT_MAX));
        return s;
    }

    public void onLeave(Long userId) {
        Player p = playerOf(userId);
        if (p == null) return;
        p.left = true;
        p.conn = null;
        host.detach(p, this);
    }

    protected static List<Integer> ids(List<Card> cs) {
        return cs.stream().map(Card::id).toList();
    }
}
