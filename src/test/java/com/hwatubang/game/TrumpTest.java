package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 트럼프 존: 블랙잭 · 바카라 · 홀덤 */
class TrumpTest {
    private static final ObjectMapper OM = new ObjectMapper();

    private static final class Host implements RoomHost {
        int saved;

        public void persist(Player p, Room r, boolean w, String n, Set<String> f) {
            assertThat(p.money != p.savedMoney).as("본전이면 저장하지 않는다").isTrue();
            assertThat(w).isEqualTo(p.money > p.savedMoney);
            p.savedMoney = p.money;
            saved++;
        }

        public void detach(Player p, Room r) {}

        public void roomClosed(Room r) {}
    }

    /** "A♠ 10h" 대신 "As Th" 꼴. 무늬 s h d c */
    private static List<TCard> cards(String s) {
        List<TCard> out = new ArrayList<>();
        for (String x : s.trim().split(" ")) out.add(new TCard("shdc".indexOf(x.charAt(1)) * 13 + "A23456789TJQK".indexOf(x.charAt(0))));
        return out;
    }

    private static Player ai(String name, long money) {
        return new Player(null, name, "🙂", "중수", true, 50, money);
    }

    /* ---------- 블랙잭 ---------- */

    private static BlackjackRoom.Hand hand(String s, long bet, boolean split) {
        BlackjackRoom.Hand h = new BlackjackRoom.Hand();
        h.cards.addAll(cards(s));
        h.bet = bet;
        h.split = split;
        return h;
    }

    @Test
    void 블랙잭_값과_배당() {
        assertThat(BlackjackRoom.value(cards("As Kh"))).isEqualTo(21);
        assertThat(BlackjackRoom.value(cards("As Ah 9d"))).isEqualTo(21);
        assertThat(BlackjackRoom.value(cards("As 6h Td"))).isEqualTo(17);
        assertThat(BlackjackRoom.soft(cards("As 6h"))).isTrue();
        assertThat(BlackjackRoom.payout(hand("As Kh", 100, false), cards("9s Td"))).isEqualTo(250);
        assertThat(BlackjackRoom.payout(hand("As Kh", 100, false), cards("Ad Td"))).isEqualTo(100);
        assertThat(BlackjackRoom.payout(hand("As Kh", 100, true), cards("9s Td"))).as("나눈 패의 21은 1배").isEqualTo(200);
        assertThat(BlackjackRoom.payout(hand("7s 7h 7d", 100, false), cards("Ad Td"))).as("딜러 블랙잭은 21을 이긴다").isZero();
        assertThat(BlackjackRoom.payout(hand("Ts 9h", 100, false), cards("9d Td"))).isEqualTo(100);
        assertThat(BlackjackRoom.payout(hand("Ts 5h 9d", 100, false), cards("9d Td 5s"))).as("둘 다 버스트면 손님이 진다").isZero();
    }

    /* ---------- 바카라 ---------- */

    @Test
    void 바카라_세_번째_장() {
        for (int b = 0; b <= 7; b++) assertThat(BaccaratRoom.bankerDraws(b, -1)).isEqualTo(b <= 5);
        for (int t = 0; t <= 9; t++) {
            assertThat(BaccaratRoom.bankerDraws(2, t)).isTrue();
            assertThat(BaccaratRoom.bankerDraws(3, t)).isEqualTo(t != 8);
            assertThat(BaccaratRoom.bankerDraws(4, t)).isEqualTo(t >= 2 && t <= 7);
            assertThat(BaccaratRoom.bankerDraws(5, t)).isEqualTo(t >= 4 && t <= 7);
            assertThat(BaccaratRoom.bankerDraws(6, t)).isEqualTo(t == 6 || t == 7);
            assertThat(BaccaratRoom.bankerDraws(7, t)).isFalse();
        }
        assertThat(BaccaratRoom.total(cards("9s Kd 7h"))).isEqualTo(6);
    }

    @Test
    void 바카라_배당과_베팅_확인() throws Exception {
        assertThat(BaccaratRoom.payout(Map.of("p", 100L), "p", false, false)).isEqualTo(200);
        assertThat(BaccaratRoom.payout(Map.of("b", 100L), "b", false, false)).isEqualTo(195);
        assertThat(BaccaratRoom.payout(Map.of("b", 100L, "t", 100L), "t", false, false)).isEqualTo(1000);
        assertThat(BaccaratRoom.payout(Map.of("pp", 100L, "p", 100L), "b", true, false)).isEqualTo(1200);
        BaccaratRoom r = new BaccaratRoom(100, List.of(ai("가", 10_000)), new Host(), null);
        assertThat(r.cleanBets(OM.readTree("{\"bets\":{\"p\":300,\"t\":100}}"), 10_000)).containsEntry("p", 300L).containsEntry("t", 100L);
        for (String bad : List.of("{\"p\":100,\"b\":100}", "{\"p\":-100}", "{\"p\":150}", "{\"p\":1100}", "{\"p\":300,\"t\":300}"))
            assertThat(r.cleanBets(OM.readTree("{\"bets\":" + bad + "}"), 500)).as(bad).isEmpty();
    }

    /* ---------- 홀덤 ---------- */

    private static int score(String s) {
        return HoldemHand.score(cards(s));
    }

    @Test
    void 홀덤_족보_순서() {
        List<String> low2high = List.of("As Kh 9d 7c 5s 3h 2d", "As Ah Kd Qc Js 3h 2d", "As Ah Kd Kc Js 3h 2d", "As Ah Ad Kc Js 3h 2d",
                "As 2h 3d 4c 5s 9h Kd", "9s Th Jd Qc Ks 2h 3d", "Ts Jh Qd Kc As 2h 3d", "As 9s 7s 5s 2s Kh Kd",
                "As Ah Ad Kc Ks 3h 2d", "As Ah Ad Ac Js 3h 2d", "5h 6h 7h 8h 9h As Ad", "Ts Js Qs Ks As 2h 3d");
        for (int i = 1; i < low2high.size(); i++) assertThat(score(low2high.get(i))).as(low2high.get(i)).isGreaterThan(score(low2high.get(i - 1)));
        assertThat(HoldemHand.name(score("Ts Js Qs Ks As 2h 3d"))).isEqualTo("로열 플러시");
        assertThat(HoldemHand.name(score("Ks Kh Kd 4c 4s 4h 2d"))).isEqualTo("K 풀하우스");
        assertThat(HoldemHand.category(score("As 2s 3s 4s 5s Kd Kh"))).isEqualTo(8);
        assertThat(score("As Ah Kd Kc 5s 5h 2d")).as("세 번째 페어는 키커로만").isEqualTo(score("Ad Ac Ks Kh 5d 3h 2c"));
        assertThat(score("As Ah Kd Qc Js 3h 2d")).isEqualTo(score("Ad Ac Ks Qh Jd 5h 4c"));
    }

    @Test
    void 홀덤_사이드팟() {
        Player a = ai("가", 0), b = ai("나", 0), c = ai("다", 0), dead = ai("라", 0);
        Map<Player, Long> paid = Map.of(a, 100L, b, 300L, c, 500L, dead, 50L);
        Map<Player, Long> get = HoldemRoom.split(paid, List.of(a, b, c), Map.of(a, 30, b, 20, c, 10));
        assertThat(get).containsEntry(a, 350L).containsEntry(b, 400L).containsEntry(c, 200L);
        Map<Player, Long> tie = HoldemRoom.split(Map.of(a, 101L, b, 101L, dead, 1L), List.of(b, a), Map.of(a, 5, b, 5));
        assertThat(tie).as("우수리는 앞사람").containsEntry(b, 102L).containsEntry(a, 101L);
    }

    @Test
    void 홀덤_승률_어림() {
        assertThat(HoldemRoom.equity(cards("As Ah"), List.of(), 1, 2000)).isBetween(0.78, 0.92);
        assertThat(HoldemRoom.equity(cards("2s 7h"), List.of(), 1, 2000)).isBetween(0.27, 0.43);
    }

    /* ---------- 여러 판 돌려 보기 ---------- */

    /** 묻는 것마다 아무 답(엉뚱한 값 포함)이나 하는 사람. 받은 상태에서 남의 패가 보이지 않는지도 본다 */
    private static Player bot(long id, long money, Room[] room, List<String> leaks) throws Exception {
        Player p = new Player(id, "사람" + id, "🙂", null, false, 0, money);
        Random rnd = new Random(id * 7919);
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.isOpen()).thenReturn(true);
        doAnswer(inv -> {
            JsonNode m = OM.readTree(((TextMessage) inv.getArgument(0)).getPayload());
            if (m.path("t").asText().equals("state")) check(m.path("s"), leaks);
            if (!m.path("t").asText().equals("prompt")) return null;
            Map<String, Object> a = new java.util.HashMap<>();
            a.put("pid", m.path("pid").asInt());
            long stake = 1000;
            switch (m.path("kind").asText()) {
                case "bjbet" -> a.put("amount", List.of(0L, stake, stake * 3, stake * 10, -stake, 777L).get(rnd.nextInt(6)));
                case "insure" -> a.put("yes", rnd.nextBoolean());
                case "bj" -> a.put("act", List.of("hit", "stand", "double", "split", "???").get(rnd.nextInt(5)));
                case "bac" -> a.put("bets", Map.of(List.of("p", "b", "t").get(rnd.nextInt(3)), stake * (1 + rnd.nextInt(5)), "pp", stake));
                case "holdem" -> {
                    a.put("act", List.of("fold", "call", "call", "raise", "raise").get(rnd.nextInt(5)));
                    long min = m.path("min").asLong(), max = m.path("max").asLong();
                    a.put("to", List.of(min, max, min + (max - min) / 3, max + 5, -10L).get(rnd.nextInt(5)));
                }
                default -> throw new IllegalStateException(m.toString());
            }
            room[0].onAction(id, OM.valueToTree(a));
            return null;
        }).when(s).sendMessage(any());
        p.conn = new Conn(s, OM, id);
        return p;
    }

    private static void check(JsonNode s, List<String> leaks) {
        if (!s.path("game").asText().equals("holdem")) return;
        int me = s.path("mySeat").asInt();
        boolean shown = s.path("phase").asText().equals("쇼다운");
        for (int i = 0; i < s.path("seats").size(); i++) {
            JsonNode x = s.path("seats").get(i);
            // 올인으로 미리 연 패는 아무도 더 걸 수 없을 때만
            long can = 0;
            for (JsonNode y : s.path("seats")) if (!y.path("folded").asBoolean() && !y.path("allin").asBoolean()) can++;
            if (i == me && !s.path("spectator").asBoolean() || shown || can < 2) continue;
            for (JsonNode c : x.path("cards")) if (c.asInt() >= 0) leaks.add(s.toString());
        }
    }

    private interface Maker {
        TableRoom make(List<Player> ps, Host h);
    }

    private static void run(Maker maker, boolean zeroSum) throws Exception {
        for (int n = 2; n <= 5; n++) {
            for (int k = 0; k < 15; k++) {
                Room[] room = new Room[1];
                Host h = new Host();
                List<String> leaks = new ArrayList<>();
                List<Player> ps = new ArrayList<>(List.of(bot(1, 60_000, room, leaks), bot(2, 5_000 + k * 777L, room, leaks)));
                while (ps.size() < n) ps.add(ai("AI" + ps.size(), 30_000L * ps.size()));
                TableRoom r = maker.make(ps, h);
                room[0] = r;
                long before = ps.stream().mapToLong(p -> p.money).sum();
                for (int g = 0; g < 3 && ps.stream().allMatch(p -> p.money >= 1000); g++) {
                    r.round();
                    assertThat(ps).allMatch(p -> p.money >= 0);
                    assertThat(ps.stream().filter(p -> !p.ai)).allMatch(p -> p.money == p.savedMoney, "머니가 모두 저장됨");
                    OM.writeValueAsString(r.view(null));
                }
                if (zeroSum) assertThat(ps.stream().mapToLong(p -> p.money).sum()).isEqualTo(before);
                assertThat(leaks).isEmpty();
            }
        }
    }

    @Test
    void 머니가_떨어진_AI는_새_AI로_바뀐다() throws Exception {
        List<String> infos = new java.util.concurrent.CopyOnWriteArrayList<>();
        Player me = new Player(9L, "사람", "🙂", null, false, 0, 60_000), poor = ai("거지", 19_999);
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.isOpen()).thenReturn(true);
        doAnswer(inv -> {
            JsonNode m = OM.readTree(((TextMessage) inv.getArgument(0)).getPayload());
            if (m.path("t").asText().equals("info")) infos.add(m.path("text").asText());
            return null;
        }).when(s).sendMessage(any());
        me.conn = new Conn(s, OM, 9L);
        List<Player> seen = new ArrayList<>();
        BlackjackRoom r = new BlackjackRoom(1000, List.of(me, poor), new Host(), null) {
            @Override
            protected void pause(long ms) {}

            @Override
            protected void round() {
                seen.addAll(players);
                me.left = true;
            }
        };
        r.play();
        assertThat(seen).hasSize(2).doesNotContain(poor);
        assertThat(seen.get(1).money).isGreaterThanOrEqualTo(20_000);
        assertThat(infos).singleElement().asString().startsWith("거지 님이 머니가 떨어져");
    }

    @Test
    void 블랙잭_여러_판() throws Exception {
        run((ps, h) -> new BlackjackRoom(1000, ps, h, null) {
            @Override
            protected void pause(long ms) {}
        }, false);
    }

    @Test
    void 바카라_여러_판() throws Exception {
        run((ps, h) -> new BaccaratRoom(1000, ps.subList(0, 1), h, null) {
            @Override
            protected void pause(long ms) {}
        }, false);
    }

    @Test
    void 홀덤_여러_판은_머니_합이_그대로고_남의_패가_새지_않는다() throws Exception {
        run((ps, h) -> new HoldemRoom(1000, ps, h, null) {
            @Override
            protected void pause(long ms) {}
        }, true);
    }
}
