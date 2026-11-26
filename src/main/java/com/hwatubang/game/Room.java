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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
    private volatile Pending pending;

    private record Pending(Player p, Map<String, Object> msg, long deadline) {}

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

    /** 관리자 화면용 요약: 방 정보와 자리마다 누가 앉았는지 */
    public Map<String, Object> adminInfo() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("game", type.title);
        m.put("stake", stake);
        m.put("createdAt", createdAt);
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
        m.put("mySeat", p.seat);
        m.put("seats", players.stream().map(Player::brief).toList());
        return m;
    }

    /* ---------- 입력 ---------- */

    /** 사람에게 묻고 답을 기다린다. 시간이 지나거나 자리를 비우면 null */
    protected JsonNode ask(Player p, String kind, Map<String, Object> data, long timeoutMs) throws InterruptedException {
        if (p.ai || p.left) return null;
        p.inbox.clear();
        int pid = pidSeq.incrementAndGet();
        long deadline = System.currentTimeMillis() + timeoutMs;
        Map<String, Object> m = new LinkedHashMap<>(data);
        m.put("t", "prompt");
        m.put("pid", pid);
        m.put("kind", kind);
        Pending pd = new Pending(p, m, deadline);
        pending = pd;
        sendPrompt(pd);
        try {
            while (true) {
                long now = System.currentTimeMillis();
                if (now >= deadline || p.left) return null;
                if (!p.online()) {
                    if (p.goneSince == 0) p.goneSince = now;
                    if (now - p.goneSince > RECONNECT_GRACE_MS) return null;
                }
                JsonNode a = p.inbox.poll(Math.min(deadline - now, 300), TimeUnit.MILLISECONDS);
                if (a != null && a.path("pid").asInt() == pid) return a;
            }
        } finally {
            pending = null;
            send(p, Map.of("t", "promptEnd", "pid", pid));
        }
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
        Pending pd = pending;
        if (pd != null && pd.p() == p) sendPrompt(pd);
    }

    public void onDisconnect(Long userId, Conn c) {
        Player p = playerOf(userId);
        if (p != null && p.conn == c) p.conn = null;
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
