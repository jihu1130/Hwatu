package com.hwatubang.match;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hwatubang.game.Conn;
import com.hwatubang.game.Stakes;
import com.hwatubang.match.service.MatchService;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.socket.WebSocketSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 큰 판돈은 머니가 많아야 열린다 (판을 여는 사람만) */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:stakes;DB_CLOSE_DELAY=-1",
        "hwatu.admin.password=test-only-password",
        "hwatu.match.fill-delay-seconds=3600"
})
class StakeUnlockTest {
    @Autowired
    MatchService match;
    @Autowired
    UserService users;

    private static Conn conn() {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.isOpen()).thenReturn(true);
        return new Conn(s, new ObjectMapper(), 0L);
    }

    @Test
    void 판돈_표() {
        assertThat(Stakes.open(10_000, 0)).isTrue();
        assertThat(Stakes.open(50_000, 4_999_999)).isFalse();
        assertThat(Stakes.open(50_000, 5_000_000)).isTrue();
        assertThat(Stakes.open(10_000_000, 1_000_000_000L)).isTrue();
        assertThat(Stakes.valid(12_345)).isFalse();
        assertThat(Stakes.table()).hasSize(10);
    }

    @Test
    void 머니가_모자라면_큰_판돈을_못_연다() {
        User u = users.guest();   // 시작 머니 100만
        assertThat(match.join(u.id, conn(), "matgo", 50_000, 2, null)).contains("5,000,000냥 이상");
        assertThat(match.createFriend(u.id, conn(), "gostop", 50_000, 3, null, null, null, null)).contains("이상이면 열립니다");

        users.setMoney(u.id, 5_000_000);
        assertThat(match.join(u.id, conn(), "matgo", 50_000, 2, null)).isNull();
        assertThat(match.isBusy(u.id)).isTrue();
        match.cancel(u.id);
        // 목록에 없는 판돈은 거절
        assertThat(match.join(u.id, conn(), "matgo", 12_345, 2, null)).isEqualTo("판돈을 다시 골라 주세요.");
    }

    @Test
    void 친구_방에는_최소_머니만_있으면_들어간다() {
        User host = users.guest(), friend = users.guest();
        users.setMoney(host.id, 10_000_000);       // 판돈 10만이 열림
        users.setMoney(friend.id, 1_000_000);      // 10만 판돈은 못 열지만 맞고 최소 머니(판돈×10 = 100만)는 있음
        assertThat(match.createFriend(host.id, conn(), "matgo", 100_000, 2, null, null, null, null)).isNull();
        String code = (String) match.friendLobbyOf(host.id).get("code");
        assertThat(match.joinFriend(friend.id, conn(), code)).isNull();
        // 두 명이 차면 바로 시작한다
        assertThat(match.roomOf(friend.id)).isNotNull();
    }

    @Test
    void 모든_게임의_전적이_저장된다() {
        User u = users.guest();
        for (com.hwatubang.game.GameType t : com.hwatubang.game.GameType.values()) {
            users.record(u.id, t, true);
            users.record(u.id, t, false);
            users.record(u.id, t, false);
        }
        assertThat(com.hwatubang.user.controller.AuthController.stats(users.find(u.id).orElseThrow()).values())
                .hasSize(com.hwatubang.game.GameType.values().length)
                .allMatch(x -> x.equals(java.util.Map.of("w", 1, "l", 2)));
    }

    @Test
    void 트럼프_게임_방이_열린다() {
        User solo = users.guest(), a = users.guest(), b = users.guest();
        assertThat(match.join(solo.id, conn(), "blackjack", 1000, 1, null)).isNull();
        assertThat(match.roomOf(solo.id).type).isEqualTo(com.hwatubang.game.GameType.BLACKJACK);
        assertThat(match.join(a.id, conn(), "holdem", 1000, 2, null)).isNull();
        assertThat(match.join(b.id, conn(), "holdem", 1000, 2, null)).isNull();
        assertThat(match.roomOf(a.id)).isNotNull().isSameAs(match.roomOf(b.id));
        User host = users.guest();
        // 친구 방은 1인으로 보내도 둘 이상
        assertThat(match.createFriend(host.id, conn(), "baccarat", 1000, 2, null, null, null, null)).as("바카라는 친구 방이 없다").contains("따로");
        // 바카라는 인원을 크게 보내도 저마다 바로 자기 테이블에서 시작한다
        User x = users.guest(), y = users.guest();
        for (User u : java.util.List.of(x, y)) assertThat(match.join(u.id, conn(), "baccarat", 1000, 3, null)).isNull();
        assertThat(match.roomOf(x.id)).isNotNull().isNotSameAs(match.roomOf(y.id));
        for (User u : java.util.List.of(x, y)) match.roomOf(u.id).onLeave(u.id);
        assertThat(match.createFriend(host.id, conn(), "blackjack", 1000, 1, null, null, null, null)).isNull();
        assertThat(match.friendLobbyOf(host.id)).containsEntry("size", 2);
        for (User u : java.util.List.of(solo, a, b)) match.roomOf(u.id).onLeave(u.id);
        match.cancel(host.id);
    }
}
