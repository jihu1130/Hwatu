package com.hwatubang.ws.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hwatubang.game.Conn;
import com.hwatubang.game.Room;
import com.hwatubang.match.service.MatchService;
import com.hwatubang.social.service.SocialService;
import com.hwatubang.user.controller.AuthController;
import com.hwatubang.user.service.UserService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 메시지 (모두 JSON, 필드 t가 종류)
 * 브라우저 → 서버: queue{game,stake,size} · cancel · act{pid,...} · leave · ping · chat{text}
 *              friendCreate{game,stake,size} · friendJoin{code} · friendStart
 * 서버 → 브라우저: hello · queue · friend · matched · state · prompt · promptEnd · fx · result · money · chat · kicked · error
 */
@Component
public class GameSocketHandler extends TextWebSocketHandler {
    private static final String CONN = "conn";

    private final ObjectMapper om;
    private final MatchService match;
    private final UserService users;
    private final Map<Long, Conn> byUser = new ConcurrentHashMap<>();

    private final SocialService social;

    public GameSocketHandler(ObjectMapper om, @Lazy MatchService match, UserService users,
                             @Lazy SocialService social) {
        this.om = om;
        this.match = match;
        this.users = users;
        this.social = social;
    }

    public int onlineCount() {
        return (int) byUser.values().stream().filter(Conn::isOpen).count();
    }

    public boolean isOnline(Long userId) {
        Conn c = byUser.get(userId);
        return c != null && c.isOpen();
    }

    /** 관리자가 머니를 바꿨을 때 그 사람 화면에 바로 반영 */
    public void pushMoney(Long userId, long money) {
        Conn c = byUser.get(userId);
        if (c != null && c.isOpen()) c.send(Map.of("t", "money", "money", money));
    }

    /** 한 사람에게 보낸다 (접속해 있으면 true) */
    public boolean sendTo(Long userId, Object msg) {
        Conn c = userId == null ? null : byUser.get(userId);
        if (c == null || !c.isOpen()) return false;
        c.send(msg);
        return true;
    }

    /** 초대 도배 막기: 보낸 사람·받는 사람 쌍마다 마지막 초대 시각 */
    private final Map<String, Long> lastInvite = new ConcurrentHashMap<>();

    /** 친구 방으로 친구를 부른다 */
    private String invite(Long from, Long to) {
        if (to == null || from.equals(to)) return "초대할 사람을 다시 골라 주세요.";
        if (!social.areFriends(from, to)) return "친구에게만 초대를 보낼 수 있습니다.";
        Map<String, Object> lobby = match.friendLobbyOf(from);
        if (lobby == null) return "친구 방에서 기다리는 동안 초대할 수 있습니다.";
        long now = System.currentTimeMillis();
        Long last = lastInvite.get(from + ":" + to);
        if (last != null && now - last < 5000) return "조금 뒤에 다시 초대해 주세요.";
        var u = users.find(from).orElse(null);
        if (u == null) return "로그인이 필요합니다.";
        Map<String, Object> m = new java.util.LinkedHashMap<>(lobby);
        m.put("t", "invite");
        m.put("from", Map.of("id", u.id, "nickname", u.nickname, "avatar", u.avatar));
        if (!sendTo(to, m)) return "친구가 지금 접속해 있지 않습니다.";
        lastInvite.put(from + ":" + to, now);
        return null;
    }

    /** 접속한 모든 사람에게 공지. 보낸 사람 수를 돌려준다 */
    public int broadcastNotice(String text) {
        int n = 0;
        for (Conn c : byUser.values()) {
            if (!c.isOpen()) continue;
            c.send(Map.of("t", "notice", "text", text));
            n++;
        }
        return n;
    }

    /** 정지된 사람: 이유를 알리고 연결을 끊는다 (브라우저는 다시 연결하지 않고 로그인 화면으로) */
    public void kickBanned(Long userId) {
        Conn c = byUser.remove(userId);
        if (c == null) return;
        if (c.isOpen()) c.send(Map.of("t", "error", "text", "관리자가 이 계정을 정지했습니다.", "fatal", true, "banned", true));
        c.close();
    }

    public void closeUser(Long userId) {
        Conn c = byUser.remove(userId);
        if (c != null) c.close();
    }

    private static Long uid(WebSocketSession s) {
        return s.getAttributes().get(AuthController.UID) instanceof Long id ? id : null;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long uid = uid(session);
        var user = users.find(uid).orElse(null);
        if (user == null || user.banned) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("login required"));
            return;
        }
        Conn conn = new Conn(session, om, uid);
        session.getAttributes().put(CONN, conn);
        Conn old = byUser.put(uid, conn);
        if (old != null && old.isOpen()) {
            old.send(Map.of("t", "error", "text", "다른 창에서 접속해서 이 창의 연결을 끊었습니다.", "fatal", true));
            old.close();
        }
        Room r = match.roomOf(uid);
        conn.send(Map.of("t", "hello", "me", AuthController.dto(user), "inRoom", r != null));
        if (r != null) r.onReconnect(uid, conn);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Long uid = uid(session);
        Conn conn = (Conn) session.getAttributes().get(CONN);
        if (uid == null || conn == null) return;
        JsonNode m = om.readTree(message.getPayload());
        switch (m.path("t").asText()) {
            case "queue" -> {
                String err = match.join(uid, conn, m.path("game").asText(), m.path("stake").asLong(), m.path("size").asInt(2),
                        m.path("ai").asText(null));
                if (err != null) conn.send(Map.of("t", "error", "text", err, "queue", true));
            }
            case "cancel" -> match.cancel(uid);
            case "friendCreate" -> {
                String err = match.createFriend(uid, conn, m.path("game").asText(), m.path("stake").asLong(), m.path("size").asInt(2),
                        m.hasNonNull("win") ? m.path("win").asInt() : null,
                        m.hasNonNull("bak") ? m.path("bak").asBoolean() : null,
                        m.hasNonNull("gobak") ? m.path("gobak").asBoolean() : null,
                        m.path("ai").asText(null));
                if (err != null) conn.send(Map.of("t", "error", "text", err, "queue", true));
            }
            case "friendJoin" -> {
                String err = match.joinFriend(uid, conn, m.path("code").asText());
                if (err != null) conn.send(Map.of("t", "error", "text", err, "queue", true));
            }
            case "friendStart" -> {
                String err = match.startFriend(uid);
                if (err != null) conn.send(Map.of("t", "error", "text", err));
            }
            case "invite" -> {
                String err = invite(uid, m.path("to").asLong());
                conn.send(err != null ? Map.of("t", "error", "text", err) : Map.of("t", "info", "text", "초대를 보냈습니다."));
            }
            case "watch" -> {
                String err = match.watch(uid, conn, m.path("code").asText());
                if (err != null) conn.send(Map.of("t", "error", "text", err));
            }
            case "chat" -> {
                Room r = match.roomOf(uid);
                String err = r == null ? null : r.onChat(uid, m.path("text").asText(""));
                if (err != null) conn.send(Map.of("t", "error", "text", err));
            }
            case "act" -> {
                Room r = match.roomOf(uid);
                if (r != null) r.onAction(uid, m);
            }
            case "leave" -> {
                Room r = match.roomOf(uid);
                if (r != null) r.onLeave(uid);
                else match.unwatch(uid);
                users.find(uid).ifPresent(u -> conn.send(Map.of("t", "money", "money", u.money)));
            }
            case "ping" -> conn.send(Map.of("t", "pong"));
            default -> { }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long uid = uid(session);
        Conn conn = (Conn) session.getAttributes().get(CONN);
        if (uid == null || conn == null) return;
        byUser.remove(uid, conn);
        match.onDisconnect(uid, conn);
    }
}
