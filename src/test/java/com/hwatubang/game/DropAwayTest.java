package com.hwatubang.game;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 한 판 내내 연결이 끊긴 사람은 방에서 빠지고, 남은 사람이 없으면 방이 닫힌다 */
class DropAwayTest {
    static final class Host implements RoomHost {
        final List<Long> detached = new ArrayList<>();

        @Override
        public void persist(Player p, Room room, boolean win, String note, java.util.Set<String> feats) {}

        @Override
        public void detach(Player p, Room room) {
            detached.add(p.userId);
        }

        @Override
        public void roomClosed(Room room) {}
    }

    static final class TestRoom extends Room {
        TestRoom(List<Player> ps, RoomHost h) {
            super(GameType.MATGO, 1000, ps, h);
        }

        @Override
        protected void play() {}

        @Override
        protected Map<String, Object> view(Player viewer) {
            return Map.of();
        }
    }

    private static Player human(long id) {
        return new Player(id, "사람" + id, "🙂", null, false, 0, 100_000);
    }

    private static Conn openConn() {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.isOpen()).thenReturn(true);
        return new Conn(s, new ObjectMapper(), 0L);
    }

    @Test
    void 한_판_내내_끊긴_사람은_빠지고_방이_닫힌다() {
        Host host = new Host();
        Player a = human(1);   // 처음부터 끊김
        Player ai = new Player(null, "AI", "🐯", "중수", true, 50, 100_000);
        TestRoom r = new TestRoom(List.of(a, ai), host);
        r.markRoundStart();
        assertThat(r.dropAway()).isFalse();
        assertThat(a.left).isTrue();
        assertThat(host.detached).containsExactly(1L);
    }

    @Test
    void 판_도중에_다시_접속하면_남는다() {
        Host host = new Host();
        Player a = human(1);
        TestRoom r = new TestRoom(List.of(a), host);
        r.markRoundStart();
        a.conn = openConn();   // 판 도중에 다시 접속
        assertThat(r.dropAway()).isTrue();
        assertThat(a.left).isFalse();
        assertThat(host.detached).isEmpty();
    }

    @Test
    void 판_도중에_끊기면_그_판은_봐주고_다음_판까지_끊겨_있으면_빠진다() {
        Host host = new Host();
        Player a = human(1), b = human(2);
        a.conn = openConn();
        b.conn = openConn();
        TestRoom r = new TestRoom(List.of(a, b), host);

        r.markRoundStart();
        a.conn = null;          // 첫 판 도중에 끊김
        assertThat(r.dropAway()).isTrue();
        assertThat(a.left).isFalse();

        r.markRoundStart();     // 둘째 판: 시작부터 끝까지 끊겨 있음
        assertThat(r.dropAway()).isTrue();   // b가 남아 있으니 방은 그대로
        assertThat(a.left).isTrue();
        assertThat(b.left).isFalse();
        assertThat(host.detached).containsExactly(1L);
    }
}
