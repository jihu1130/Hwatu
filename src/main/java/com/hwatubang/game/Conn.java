package com.hwatubang.game;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

/** 사용자 한 명의 WebSocket 연결. 여러 스레드에서 보내도 안전하다. */
public class Conn {
    public final Long userId;
    private final WebSocketSession session;
    private final ObjectMapper om;

    public Conn(WebSocketSession raw, ObjectMapper om, Long userId) {
        this.session = new ConcurrentWebSocketSessionDecorator(raw, 5000, 1024 * 1024);
        this.om = om;
        this.userId = userId;
    }

    public boolean isOpen() {
        return session.isOpen();
    }

    public void send(Object msg) {
        if (!session.isOpen()) return;
        try {
            session.sendMessage(new TextMessage(om.writeValueAsString(msg)));
        } catch (Exception ignored) {
            // 연결이 끊기면 afterConnectionClosed에서 정리된다
        }
    }

    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
