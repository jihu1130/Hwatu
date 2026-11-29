package com.hwatubang.match.service;

import com.hwatubang.achv.service.AchievementService;
import com.hwatubang.game.AiFactory;
import com.hwatubang.game.BaccaratRoom;
import com.hwatubang.game.BlackjackRoom;
import com.hwatubang.game.Conn;
import com.hwatubang.game.GameType;
import com.hwatubang.game.GoStopRoom;
import com.hwatubang.game.GoStopRules;
import com.hwatubang.game.HoldemRoom;
import com.hwatubang.game.Player;
import com.hwatubang.game.Room;
import com.hwatubang.game.RoomHost;
import com.hwatubang.game.SeotdaRoom;
import com.hwatubang.record.service.RecordService;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.service.UserService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 매칭 대기열. 같은 게임·판돈·인원을 고른 사람끼리 묶는다.
 * 인원이 다 차면 바로 시작하고, 가장 오래 기다린 사람이 fill-delay 초를 넘기면 빈자리를 AI로 채운다.
 * 친구 방: 방 코드를 아는 사람끼리 모이고, 방장이 시작하거나 자리가 다 차면 시작한다.
 */
@Service
public class MatchService implements RoomHost {
    private static final Logger log = LoggerFactory.getLogger(MatchService.class);
    /** 판돈 목록 (열림 조건은 Stakes) */
    public static final Set<Long> STAKES = com.hwatubang.game.Stakes.UNLOCK.keySet();

    private record Key(GameType type, long stake, int size) {}

    private static final class Waiting {
        final User user;
        final Conn conn;
        final Key key;
        /** 친구 방 코드. 일반 매칭이면 null */
        final String code;
        /** 빈자리를 채울 AI 실력 (null이면 섞어서) */
        final String aiLevel;
        final long since = System.currentTimeMillis();

        Waiting(User user, Conn conn, Key key, String code, String aiLevel) {
            this.user = user;
            this.conn = conn;
            this.key = key;
            this.code = code;
            this.aiLevel = aiLevel;
        }
    }

    /** 친구 방 대기실 */
    private static final class FriendLobby {
        final String code;
        final Key key;
        /** 맞고·고스톱 규칙 (다른 게임은 null) */
        final GoStopRules rules;
        final String aiLevel;
        Long hostId;
        final List<Waiting> members = new ArrayList<>();

        FriendLobby(String code, Key key, GoStopRules rules, String aiLevel, Long hostId) {
            this.code = code;
            this.key = key;
            this.rules = rules;
            this.aiLevel = aiLevel;
            this.hostId = hostId;
        }
    }

    /** 시작한 친구 방 코드를 잠시 기억해 두고, '한 판 더'를 누르면 같은 코드로 다시 모이게 한다 */
    private record Recent(Key key, GoStopRules rules, String aiLevel, long until) {}

    private static String level(String s) {
        return s != null && AiFactory.LEVELS.contains(s) ? s : null;
    }

    /** 헷갈리는 글자(0·O, 1·I)를 뺀 코드 글자 */
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final long RECENT_MS = 60 * 60 * 1000;
    private static final SecureRandom RND = new SecureRandom();

    /** 사용자에게 보일 문장을 담은 거절 */
    private static final class Refuse extends RuntimeException {
        Refuse(String msg) {
            super(msg, null, false, false);
        }
    }

    private final UserService users;
    private final RecordService records;
    private final AchievementService achv;
    private final Map<Key, List<Waiting>> queues = new LinkedHashMap<>();
    private final Map<String, FriendLobby> lobbies = new HashMap<>();
    private final Map<String, Recent> recent = new HashMap<>();
    private final Map<Long, Waiting> waitingByUser = new HashMap<>();
    private final Map<Long, Room> roomByUser = new ConcurrentHashMap<>();
    /** 관전 중인 사람 → 방 */
    private final Map<Long, Room> watching = new ConcurrentHashMap<>();
    private final Map<Long, Conn> watchConn = new ConcurrentHashMap<>();
    private final Set<Room> rooms = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor();

    @Value("${hwatu.match.fill-delay-seconds:8}")
    private int fillDelay;

    public MatchService(UserService users, RecordService records, AchievementService achv) {
        this.users = users;
        this.records = records;
        this.achv = achv;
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

    /** 관리자 화면: 매칭 대기열과 친구 방 대기실 */
    public synchronized List<Map<String, Object>> queuesInfo() {
        List<Map<String, Object>> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        queues.forEach((k, list) -> {
            if (list.isEmpty()) return;
            out.add(queueInfo(k, null, list, now));
        });
        lobbies.values().forEach(l -> out.add(queueInfo(l.key, l.code, l.members, now)));
        return out;
    }

    private static Map<String, Object> queueInfo(Key k, String code, List<Waiting> list, long now) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("game", k.type().title);
        m.put("stake", k.stake());
        m.put("size", k.size());
        m.put("code", code);
        m.put("people", list.stream().map(w -> Map.of("name", w.user.nickname, "userId", w.user.id,
                "waited", (now - w.since) / 1000)).toList());
        return m;
    }

    public long roomCount() {
        return rooms.stream().filter(r -> !r.closed()).count();
    }

    public synchronized int waitingCount() {
        return waitingByUser.size();
    }

    /* ---------- 공통 확인 ---------- */

    private static Key keyOf(String game, long stake, int size) {
        GameType type = GameType.of(game);
        if (type == null) throw new Refuse("알 수 없는 게임입니다.");
        if (!com.hwatubang.game.Stakes.valid(stake)) throw new Refuse("판돈을 다시 골라 주세요.");
        return new Key(type, stake, type.size(size));
    }

    /** 이 사람이 이 판에 들어갈 수 있는지 확인하고 최신 정보를 돌려준다 */
    private User eligible(Long userId, Key key) {
        if (roomOf(userId) != null) throw new Refuse("이미 게임 중입니다.");
        User u = users.find(userId).orElse(null);
        if (u == null) throw new Refuse("로그인이 필요합니다.");
        long need = key.type().need(key.stake());
        if (u.money < need) throw new Refuse("이 판돈으로 하려면 최소 " + String.format("%,d", need) + "냥이 필요합니다.");
        return u;
    }

    /** 판을 여는 사람(매칭 · 친구 방 만들기): 큰 판돈은 머니가 많아야 열린다 */
    private User opener(Long userId, Key key) {
        User u = eligible(userId, key);
        if (!com.hwatubang.game.Stakes.open(key.stake(), u.money))
            throw new Refuse("판돈 " + String.format("%,d", key.stake()) + "냥은 머니가 "
                    + String.format("%,d", com.hwatubang.game.Stakes.unlockAt(key.stake())) + "냥 이상이면 열립니다.");
        return u;
    }

    /* ---------- 대기열 ---------- */

    /** 대기열에 넣는다. 문제가 있으면 사용자에게 보일 문장을 돌려준다 */
    public synchronized String join(Long userId, Conn conn, String game, long stake, int size, String aiLevel) {
        try {
            Key key = keyOf(game, stake, size);
            User u = opener(userId, key);
            cancel(userId);
            unwatch(userId);
            Waiting w = new Waiting(u, conn, key, null, level(aiLevel));
            queues.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
            waitingByUser.put(userId, w);
            List<Waiting> q = queues.get(key);
            if (q.size() >= key.size()) startRoom(key, new ArrayList<>(q.subList(0, key.size())), null, null, q.get(0).aiLevel);
            else broadcastQueue(key);
            return null;
        } catch (Refuse e) {
            return e.getMessage();
        }
    }

    public synchronized void cancel(Long userId) {
        Waiting w = waitingByUser.remove(userId);
        if (w == null) return;
        if (w.code != null) {
            leaveLobby(w);
            return;
        }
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
            if (waited >= fillDelay) startRoom(key, new ArrayList<>(q.subList(0, Math.min(key.size(), q.size()))), null, null, q.get(0).aiLevel);
            else broadcastQueue(key);
        }
        // 친구 방: 연결이 끊긴 사람을 빼고, 오래된 코드는 잊는다
        for (FriendLobby l : List.copyOf(lobbies.values())) {
            for (Waiting w : List.copyOf(l.members)) {
                if (!w.conn.isOpen() && waitingByUser.get(w.user.id) == w) cancel(w.user.id);
            }
        }
        recent.values().removeIf(r -> r.until() < now);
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

    /* ---------- 친구 방 ---------- */

    private String newCode() {
        while (true) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 5; i++) b.append(CODE_CHARS.charAt(RND.nextInt(CODE_CHARS.length())));
            String c = b.toString();
            if (!lobbies.containsKey(c) && !recent.containsKey(c)) return c;
        }
    }

    /** 친구 방을 만든다. 만든 사람이 방장 */
    public synchronized String createFriend(Long userId, Conn conn, String game, long stake, int size,
                                            Integer winScore, Boolean bak, Boolean gobak, String aiLevel) {
        try {
            // 친구 방은 둘 이상
            Key key = keyOf(game, stake, Math.max(2, size));
            if (key.size() < 2) throw new Refuse(key.type().title + "는 저마다 따로 하는 게임이라 친구 방이 없습니다.");
            User u = opener(userId, key);
            cancel(userId);
            GoStopRules rules = !key.type().goStop() ? null : GoStopRules.of(key.size(), winScore, bak, gobak);
            FriendLobby l = new FriendLobby(newCode(), key, rules, level(aiLevel), userId);
            lobbies.put(l.code, l);
            addToLobby(l, u, conn);
            return null;
        } catch (Refuse e) {
            return e.getMessage();
        }
    }

    /** 방 코드로 들어간다. 이미 시작한 방이면 같은 코드로 새 대기실을 연다 ('한 판 더') */
    public synchronized String joinFriend(Long userId, Conn conn, String rawCode) {
        try {
            String code = rawCode == null ? "" : rawCode.strip().toUpperCase(Locale.ROOT);
            Waiting cur = waitingByUser.get(userId);
            FriendLobby l = lobbies.get(code);
            if (l != null && cur != null && code.equals(cur.code)) {
                broadcastLobby(l);
                return null;
            }
            if (l == null && runningRoom(code) != null)
                throw new Refuse("이미 게임이 진행 중인 방입니다. '관전하기'로 볼 수 있습니다.");
            if (l == null) {
                Recent r = recent.get(code);
                if (r == null || r.until() < System.currentTimeMillis())
                    throw new Refuse("없는 방 코드입니다. 코드를 다시 확인해 주세요.");
                l = new FriendLobby(code, r.key(), r.rules(), r.aiLevel(), userId);
            }
            if (l.members.size() >= l.key.size()) throw new Refuse("방이 꽉 찼습니다.");
            User u = eligible(userId, l.key);
            cancel(userId);
            lobbies.put(l.code, l);
            addToLobby(l, u, conn);
            return null;
        } catch (Refuse e) {
            return e.getMessage();
        }
    }

    /** 이 사람이 기다리는 친구 방 (초대 보낼 때). 없으면 null */
    public synchronized Map<String, Object> friendLobbyOf(Long userId) {
        Waiting w = waitingByUser.get(userId);
        FriendLobby l = w == null || w.code == null ? null : lobbies.get(w.code);
        if (l == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", l.code);
        m.put("game", l.key.type().code);
        m.put("stake", l.key.stake());
        m.put("size", l.key.size());
        m.put("people", l.members.size());
        return m;
    }

    /** 방장이 지금 시작한다 (빈자리는 AI) */
    public synchronized String startFriend(Long userId) {
        Waiting w = waitingByUser.get(userId);
        FriendLobby l = w == null || w.code == null ? null : lobbies.get(w.code);
        if (l == null) return "친구 방에 들어가 있지 않습니다.";
        if (!userId.equals(l.hostId)) return "방장만 시작할 수 있습니다.";
        startLobby(l);
        return null;
    }

    private void addToLobby(FriendLobby l, User u, Conn conn) {
        unwatch(u.id);
        Waiting w = new Waiting(u, conn, l.key, l.code, l.aiLevel);
        l.members.add(w);
        waitingByUser.put(u.id, w);
        if (l.members.size() >= l.key.size()) startLobby(l);
        else broadcastLobby(l);
    }

    private void leaveLobby(Waiting w) {
        FriendLobby l = lobbies.get(w.code);
        if (l == null) return;
        l.members.remove(w);
        if (l.members.isEmpty()) {
            lobbies.remove(l.code);
            return;
        }
        if (w.user.id.equals(l.hostId)) l.hostId = l.members.get(0).user.id;
        broadcastLobby(l);
    }

    private void startLobby(FriendLobby l) {
        lobbies.remove(l.code);
        recent.put(l.code, new Recent(l.key, l.rules, l.aiLevel, System.currentTimeMillis() + RECENT_MS));
        startRoom(l.key, new ArrayList<>(l.members), l.code, l.rules, l.aiLevel);
    }

    private void broadcastLobby(FriendLobby l) {
        List<Map<String, Object>> people = l.members.stream()
                .map(w -> Map.<String, Object>of("name", w.user.nickname, "avatar", w.user.avatar, "money", w.user.money,
                        "host", w.user.id.equals(l.hostId)))
                .toList();
        for (Waiting w : l.members) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("t", "friend");
            m.put("code", l.code);
            m.put("game", l.key.type().code);
            m.put("stake", l.key.stake());
            m.put("size", l.key.size());
            m.put("people", people);
            m.put("host", w.user.id.equals(l.hostId));
            m.put("rules", l.rules == null ? null : l.rules.summary());
            m.put("ai", l.aiLevel);
            w.conn.send(m);
        }
    }

    /* ---------- 관전 ---------- */

    /** 친구 방 코드로 진행 중인 게임을 본다 */
    public synchronized String watch(Long userId, Conn conn, String rawCode) {
        String code = rawCode == null ? "" : rawCode.strip().toUpperCase(Locale.ROOT);
        if (roomOf(userId) != null) return "게임 중에는 관전할 수 없습니다.";
        Room r = runningRoom(code);
        if (r == null) return lobbies.containsKey(code)
                ? "아직 시작하지 않은 방입니다. '들어가기'로 함께 하세요."
                : "지금 진행 중인 게임이 없는 코드입니다.";
        cancel(userId);
        unwatch(userId);
        watching.put(userId, r);
        watchConn.put(userId, conn);
        r.addSpectator(conn);
        return null;
    }

    public void unwatch(Long userId) {
        Room r = watching.remove(userId);
        Conn c = watchConn.remove(userId);
        if (r != null && c != null) r.removeSpectator(c);
    }

    private Room runningRoom(String code) {
        for (Room r : rooms) if (!r.closed() && code.equals(r.code)) return r;
        return null;
    }

    /* ---------- 방 시작 ---------- */

    private void startRoom(Key key, List<Waiting> ws, String code, GoStopRules rules, String aiLevel) {
        if (code == null) {
            List<Waiting> q = queues.get(key);
            if (q != null) {
                q.removeAll(ws);
                if (q.isEmpty()) queues.remove(key);
            }
        }
        List<Player> players = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (Waiting w : ws) {
            waitingByUser.remove(w.user.id);
            User fresh = users.find(w.user.id).orElse(w.user);
            Player hp = Player.human(fresh, w.conn);
            switch (key.type()) {
                case MATGO -> { hp.statW = fresh.matgoW; hp.statL = fresh.matgoL; }
                case GOSTOP -> { hp.statW = fresh.gostopW; hp.statL = fresh.gostopL; }
                case SEOTDA -> { hp.statW = fresh.seotdaW; hp.statL = fresh.seotdaL; }
                case BLACKJACK -> { hp.statW = fresh.blackjackW; hp.statL = fresh.blackjackL; }
                case BACCARAT -> { hp.statW = fresh.baccaratW; hp.statL = fresh.baccaratL; }
                case HOLDEM -> { hp.statW = fresh.holdemW; hp.statL = fresh.holdemL; }
            }
            players.add(hp);
            used.add(fresh.nickname);
        }
        while (players.size() < key.size()) players.add(AiFactory.make(key.stake(), used, aiLevel));
        Room room = switch (key.type()) {
            case MATGO, GOSTOP -> new GoStopRoom(key.type(), key.stake(), players, this, rules);
            case SEOTDA -> new SeotdaRoom(key.stake(), players, this, aiLevel);
            case BLACKJACK -> new BlackjackRoom(key.stake(), players, this, aiLevel);
            case BACCARAT -> new BaccaratRoom(key.stake(), players, this, aiLevel);
            case HOLDEM -> new HoldemRoom(key.stake(), players, this, aiLevel);
        };
        room.code = code;
        rooms.add(room);
        for (Player p : players) {
            if (p.ai) continue;
            roomByUser.put(p.userId, room);
            p.conn.send(room.matchedMsg(p));
        }
        log.info("room {} started: {} stake={} humans={}{}", room.id, key.type(), key.stake(), ws.size(),
                code != null ? " (friend room)" : "");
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
        if (watchConn.get(userId) == conn) unwatch(userId);
    }

    /* ---------- RoomHost ---------- */

    @Override
    public void persist(Player p, Room room, boolean win, String note, Set<String> feats) {
        if (p.ai || p.userId == null) return;
        long delta = p.money - p.savedMoney;
        p.savedMoney = p.money;
        try {
            users.addMoney(p.userId, delta);
            users.record(p.userId, room.type, win);
            if (win) p.statW++;
            else p.statL++;
        } catch (Exception e) {
            log.error("persist failed for user {}", p.userId, e);
        }
        try {
            records.add(p.userId, room.type.code, room.stake, delta, p.money, win, room.code != null, note, room.othersOf(p));
        } catch (Exception e) {
            log.warn("game record failed for user {}", p.userId, e);
        }
        Conn c = p.conn;
        User after = users.find(p.userId).orElse(null);
        if (c != null && after != null) c.send(Map.of("t", "money", "money", after.money));
        // 업적
        try {
            Set<String> got = new HashSet<>(feats == null ? Set.of() : feats);
            if (win) got.add("first_win");
            if (after != null) {
                int wins = after.matgoW + after.gostopW + after.seotdaW + after.blackjackW + after.baccaratW + after.holdemW;
                if (wins >= 10) got.add("win10");
                if (wins >= 100) got.add("win100");
                if (after.money >= 100_000_000L) got.add("rich");
            }
            if (delta >= 1_000_000) got.add("jackpot");
            if (room.code != null) got.add("friend");
            var fresh = achv.grant(p.userId, got);
            if (!fresh.isEmpty() && c != null)
                c.send(Map.of("t", "achv", "items", fresh.stream().map(AchievementService.Def::brief).toList()));
        } catch (Exception e) {
            log.warn("achievement check failed for user {}", p.userId, e);
        }
    }

    @Override
    public void detach(Player p, Room room) {
        if (p.userId != null) roomByUser.remove(p.userId, room);
    }

    @Override
    public void roomClosed(Room room) {
        rooms.remove(room);
        room.endSpectators();
        watching.entrySet().removeIf(e -> {
            if (e.getValue() != room) return false;
            watchConn.remove(e.getKey());
            return true;
        });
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
