package com.hwatubang.match;

import com.hwatubang.game.AiFactory;
import com.hwatubang.game.Conn;
import com.hwatubang.game.GameType;
import com.hwatubang.game.GoStopRoom;
import com.hwatubang.game.Player;
import com.hwatubang.game.Room;
import com.hwatubang.game.RoomHost;
import com.hwatubang.game.SeotdaRoom;
import com.hwatubang.user.User;
import com.hwatubang.user.UserService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 매칭 대기열. 같은 게임·판돈·인원을 고른 사람끼리 묶는다.
 * 인원이 다 차면 바로 시작하고, 가장 오래 기다린 사람이 fill-delay 초를 넘기면 빈자리를 AI로 채운다.
 */
@Service
public class MatchService implements RoomHost {
    private static final Logger log = LoggerFactory.getLogger(MatchService.class);
    public static final Set<Long> STAKES = Set.of(100L, 1000L, 5000L, 10000L);

    private record Key(GameType type, long stake, int size) {}

    private static final class Waiting {
        final User user;
        final Conn conn;
        final Key key;
        final long since = System.currentTimeMillis();

        Waiting(User user, Conn conn, Key key) {
            this.user = user;
            this.conn = conn;
            this.key = key;
        }
    }

    private final UserService users;
    private final Map<Key, List<Waiting>> queues = new LinkedHashMap<>();
    private final Map<Long, Waiting> waitingByUser = new HashMap<>();
    private final Map<Long, Room> roomByUser = new ConcurrentHashMap<>();
    private final Set<Room> rooms = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor();

    @Value("${hwatu.match.fill-delay-seconds:8}")
    private int fillDelay;

    public MatchService(UserService users) {
        this.users = users;
    }

    @PostConstruct
    void startTicker() {
        ticker.scheduleAtFixedRate(() -> {
            try {
                tick();
            } catch (Exception e) {
                log.error("match tick failed", e);
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stopTicker() {
        ticker.shutdownNow();
    }

    /* ---------- 조회 ---------- */

    public Room roomOf(Long userId) {
        Room r = roomByUser.get(userId);
        return r != null && !r.closed() ? r : null;
    }

    public synchronized boolean isBusy(Long userId) {
        return waitingByUser.containsKey(userId) || roomOf(userId) != null;
    }

    public int playingCount() {
        return (int) roomByUser.values().stream().filter(r -> !r.closed()).count();
    }

    /** 관리자 화면: 열린 방 목록 (오래된 순) */
    public List<Map<String, Object>> roomsInfo() {
        return rooms.stream().filter(r -> !r.closed())
                .sorted(java.util.Comparator.comparingLong(r -> r.createdAt))
                .map(r -> {
                    try {
                        return r.adminInfo();
                    } catch (java.util.ConcurrentModificationException e) {
                        return Map.<String, Object>of("id", r.id, "game", r.type.title, "stake", r.stake, "createdAt", r.createdAt, "msg", "", "seats", List.of());
                    }
                }).toList();
    }

    /** 관리자 화면: 매칭 대기열 */
    public synchronized List<Map<String, Object>> queuesInfo() {
        List<Map<String, Object>> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        queues.forEach((k, list) -> {
            if (list.isEmpty()) return;
            out.add(Map.of("game", k.type().title, "stake", k.stake(), "size", k.size(),
                    "people", list.stream().map(w -> Map.of("name", w.user.nickname, "userId", w.user.id,
                            "waited", (now - w.since) / 1000)).toList()));
        });
        return out;
    }

    public long roomCount() {
        return rooms.stream().filter(r -> !r.closed()).count();
    }

    public synchronized int waitingCount() {
        return waitingByUser.size();
    }

    /* ---------- 대기열 ---------- */

    /** 대기열에 넣는다. 문제가 있으면 사용자에게 보일 문장을 돌려준다 */
    public synchronized String join(Long userId, Conn conn, String game, long stake, int size) {
        GameType type = GameType.of(game);
        if (type == null) return "알 수 없는 게임입니다.";
        if (!STAKES.contains(stake)) return "판돈을 다시 골라 주세요.";
        size = switch (type) {
            case MATGO -> 2;
            case GOSTOP -> 3;
            case SEOTDA -> Math.max(2, Math.min(5, size));
        };
        if (roomOf(userId) != null) return "이미 게임 중입니다.";
        User u = users.find(userId).orElse(null);
        if (u == null) return "로그인이 필요합니다.";
        long need = type.need(stake);
        if (u.money < need) return "이 판돈으로 하려면 최소 " + String.format("%,d", need) + "냥이 필요합니다.";
        cancel(userId);
        Key key = new Key(type, stake, size);
        Waiting w = new Waiting(u, conn, key);
        queues.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
        waitingByUser.put(userId, w);
        List<Waiting> q = queues.get(key);
        if (q.size() >= size) startRoom(key, new ArrayList<>(q.subList(0, size)));
        else broadcastQueue(key);
        return null;
    }

    public synchronized void cancel(Long userId) {
        Waiting w = waitingByUser.remove(userId);
        if (w == null) return;
        List<Waiting> q = queues.get(w.key);
        if (q != null) {
            q.remove(w);
            if (q.isEmpty()) queues.remove(w.key);
            else broadcastQueue(w.key);
        }
    }

    private synchronized void tick() {
        long now = System.currentTimeMillis();
        for (Key key : List.copyOf(queues.keySet())) {
            List<Waiting> q = queues.get(key);
            if (q == null || q.isEmpty()) continue;
            q.removeIf(w -> {
                if (w.conn.isOpen()) return false;
                waitingByUser.remove(w.user.id);
                return true;
            });
            if (q.isEmpty()) {
                queues.remove(key);
                continue;
            }
            long waited = (now - q.get(0).since) / 1000;
            if (waited >= fillDelay) startRoom(key, new ArrayList<>(q.subList(0, Math.min(key.size(), q.size()))));
            else broadcastQueue(key);
        }
    }

    private void broadcastQueue(Key key) {
        List<Waiting> q = queues.get(key);
        if (q == null || q.isEmpty()) return;
        long now = System.currentTimeMillis();
        long waited = (now - q.get(0).since) / 1000;
        List<Map<String, Object>> humans = q.stream().limit(key.size())
                .map(w -> Map.<String, Object>of("name", w.user.nickname, "avatar", w.user.avatar, "money", w.user.money))
                .toList();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", "queue");
        m.put("game", key.type().code);
        m.put("size", key.size());
        m.put("humans", humans);
        m.put("fillIn", Math.max(0, fillDelay - waited));
        for (Waiting w : q) {
            m.put("waited", (now - w.since) / 1000);
            w.conn.send(new LinkedHashMap<>(m));
        }
    }

    private void startRoom(Key key, List<Waiting> ws) {
        List<Waiting> q = queues.get(key);
        if (q != null) {
            q.removeAll(ws);
            if (q.isEmpty()) queues.remove(key);
        }
        List<Player> players = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (Waiting w : ws) {
            waitingByUser.remove(w.user.id);
            User fresh = users.find(w.user.id).orElse(w.user);
            players.add(Player.human(fresh, w.conn));
            used.add(fresh.nickname);
        }
        while (players.size() < key.size()) players.add(AiFactory.make(key.stake(), used));
        Room room = key.type() == GameType.SEOTDA
                ? new SeotdaRoom(key.stake(), players, this)
                : new GoStopRoom(key.type(), key.stake(), players, this);
        rooms.add(room);
        for (Player p : players) {
            if (p.ai) continue;
            roomByUser.put(p.userId, room);
            p.conn.send(room.matchedMsg(p));
        }
        log.info("room {} started: {} stake={} humans={}", room.id, key.type(), key.stake(), ws.size());
        room.start();
    }

    /* ---------- 연결 ---------- */

    public void onDisconnect(Long userId, Conn conn) {
        synchronized (this) {
            Waiting w = waitingByUser.get(userId);
            if (w != null && w.conn == conn) cancel(userId);
        }
        Room r = roomOf(userId);
        if (r != null) r.onDisconnect(userId, conn);
    }

    /* ---------- RoomHost ---------- */

    @Override
    public void persist(Player p, GameType type, Boolean win) {
        if (p.ai || p.userId == null) return;
        long delta = p.money - p.savedMoney;
        p.savedMoney = p.money;
        try {
            users.addMoney(p.userId, delta);
            if (win != null) users.record(p.userId, type, win);
        } catch (Exception e) {
            log.error("persist failed for user {}", p.userId, e);
        }
        Conn c = p.conn;
        if (c != null) users.find(p.userId).ifPresent(u -> c.send(Map.of("t", "money", "money", u.money)));
    }

    @Override
    public void detach(Player p, Room room) {
        if (p.userId != null) roomByUser.remove(p.userId, room);
    }

    @Override
    public void roomClosed(Room room) {
        rooms.remove(room);
        roomByUser.entrySet().removeIf(e -> e.getValue() == room);
        log.info("room {} closed", room.id);
    }

    /* ---------- 섯다 패 지정 ---------- */

    /** 최근 패 지정 기록 (서버 메모리에만, 최근 100건). 관리자 페이지에서만 보인다 */
    private final java.util.Deque<Map<String, Object>> dealLog = new java.util.concurrent.ConcurrentLinkedDeque<>();

    @Override
    public boolean canDeal(Long userId) {
        try {
            return users.canDeal(userId);
        } catch (Exception e) {
            log.warn("canDeal check failed for {}", userId, e);
            return false;
        }
    }

    @Override
    public void logDeal(Room room, Player dealer, List<Map<String, Object>> seats) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", System.currentTimeMillis());
        m.put("room", room.id);
        m.put("stake", room.stake);
        m.put("dealer", dealer.name);
        m.put("dealerId", dealer.userId);
        m.put("seats", seats);
        dealLog.addFirst(m);
        while (dealLog.size() > 100) dealLog.pollLast();
        log.info("seotda deal chosen by user {} in room {}", dealer.userId, room.id);
    }

    public List<Map<String, Object>> dealLog() {
        return List.copyOf(dealLog);
    }
}
