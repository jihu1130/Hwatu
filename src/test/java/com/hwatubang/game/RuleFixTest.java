package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 피박 장수, 마지막 패, 고박, 섯다 패 구성·무승부·올인 */
class RuleFixTest {
    private static final class Host implements RoomHost {
        final List<String> saved = new ArrayList<>();

        public void persist(Player p, Room r, boolean w, String n, java.util.Set<String> f) {
            saved.add(p.name + (w ? " 승" : " 패"));
        }

        public void detach(Player p, Room r) {}

        public void roomClosed(Room r) {}
    }

    private static Player ai(String name) {
        return new Player(null, name, "🙂", "중수", true, 50, 100_000);
    }

    private static Card c(int id) {
        return Deck.CARDS.get(id);
    }

    private static void set(Object o, Class<?> k, String f, Object v) throws Exception {
        Field x = k.getDeclaredField(f);
        x.setAccessible(true);
        x.set(o, v);
    }

    private static void call(GoStopRoom r, Player p, Card card) throws Exception {
        Class<?> act = Class.forName("com.hwatubang.game.GoStopRoom$Act");
        Constructor<?> k = act.getDeclaredConstructor(Card.class, boolean.class, boolean.class);
        k.setAccessible(true);
        Method play = GoStopRoom.class.getDeclaredMethod("playTurn", Player.class, act);
        play.setAccessible(true);
        play.invoke(r, p, k.newInstance(card, false, false));
    }

    @Test
    void 피박은_맞고_7장_고스톱_5장_이하이고_0장은_아니다() {
        assertThat(GoStopRoom.isPibak(7, 2)).isTrue();
        assertThat(GoStopRoom.isPibak(8, 2)).isFalse();
        assertThat(GoStopRoom.isPibak(5, 3)).isTrue();
        assertThat(GoStopRoom.isPibak(6, 3)).isFalse();
        assertThat(GoStopRoom.isPibak(0, 2)).isFalse();
        assertThat(GoStopRoom.isPibak(0, 3)).isFalse();
    }

    /** 1월을 내고 1월이 뒤집힌다(쪽). 마지막 패면 피를 가져오지 않는다 */
    private static int jjok(boolean last) throws Exception {
        Player me = ai("나"), op = ai("상대");
        GoStopRoom r = new GoStopRoom(GameType.MATGO, 1000, List.of(me, op), new Host(), null);
        me.hand = new ArrayList<>(last ? List.of(c(0)) : List.of(c(0), c(5)));
        op.hand = new ArrayList<>(List.of(c(13)));
        op.captured = new ArrayList<>(List.of(c(38), c(39)));
        set(r, GoStopRoom.class, "floor", new ArrayList<>(List.of(c(17))));
        set(r, GoStopRoom.class, "deck", new ArrayList<>(List.of(c(1), c(25))));
        call(r, me, c(0));
        return op.captured.size();
    }

    @Test
    void 마지막_패로_한_쪽은_피를_가져오지_않는다() throws Exception {
        assertThat(jjok(false)).isEqualTo(1);
        assertThat(jjok(true)).isEqualTo(2);
    }

    @Test
    void 고박은_맨_처음_고를_한_사람이_혼자_낸다() throws Exception {
        Player a = ai("가"), b = ai("나"), w = ai("다");
        GoStopRoom r = new GoStopRoom(GameType.GOSTOP, 100, List.of(a, b, w), new Host(), null);
        a.goCount = 1;
        b.goCount = 1;
        w.captured = new ArrayList<>(List.of(c(1), c(5), c(9)));
        set(r, GoStopRoom.class, "firstGo", b);
        set(r, GoStopRoom.class, "startMoney", new long[]{100_000, 100_000, 100_000});
        Method f = GoStopRoom.class.getDeclaredMethod("finish", Player.class, String.class);
        f.setAccessible(true);
        f.invoke(r, w, null);
        assertThat(a.money).isEqualTo(100_000);
        assertThat(b.money).isEqualTo(100_000 - 600);
        assertThat(w.money).isEqualTo(100_600);
    }

    @Test
    void 섯다_패에는_피가_없고_달마다_두_장이다() {
        assertThat(Deck.SEOTDA).hasSize(20).doesNotHaveDuplicates().noneMatch(x -> x.type() == 'P');
        for (int m = 1; m <= 10; m++) {
            int mm = m;
            assertThat(Deck.SEOTDA.stream().filter(x -> x.month() == mm)).hasSize(2);
        }
    }

    private static Player hand(String name, int x, int y) {
        Player p = ai(name);
        p.ev = SeotdaHand.eval(c(x), c(y));
        return p;
    }

    @Test
    void 올인한_사람은_건_만큼만_가져간다() {
        Player a = hand("올인", 36, 37), b = hand("둘째", 32, 33), d = hand("셋째", 5, 25);
        Map<Player, Long> paid = Map.of(a, 100L, b, 300L, d, 300L);
        Map<Player, Long> get = SeotdaRoom.split(paid, List.of(a, b, d));
        assertThat(get).containsEntry(a, 300L).containsEntry(b, 400L).doesNotContainKey(d);
    }

    @Test
    void 겨룰_상대가_없는_돈은_돌려받고_다이한_돈은_이긴_사람이_갖는다() {
        Player a = hand("올인", 36, 37), b = hand("진사람", 5, 25), dead = ai("다이");
        Map<Player, Long> get = SeotdaRoom.split(Map.of(a, 100L, b, 300L, dead, 50L), List.of(a, b));
        assertThat(get).containsEntry(a, 250L).containsEntry(b, 200L);
        Map<Player, Long> solo = SeotdaRoom.split(Map.of(a, 100L, dead, 200L), List.of(a));
        assertThat(solo).containsEntry(a, 300L);
    }

    @Test
    void 비긴_사람이_모두_올인이면_더_건_돈은_먼저_나눈다() {
        Player a = hand("가", 5, 25), b = hand("나", 13, 21), d = hand("다", 1, 37);
        a.ev = b.ev = SeotdaHand.eval(c(36), c(5));
        d.ev = SeotdaHand.eval(c(5), c(29));
        Map<Player, Long> paid = new HashMap<>(Map.of(a, 100L, b, 100L, d, 300L));
        assertThat(SeotdaRoom.best(List.of(a, b, d))).containsExactly(a, b);
        assertThat(SeotdaRoom.settleAbove(paid, List.of(a, b), List.of(a, b, d))).containsEntry(d, 200L).hasSize(1);
        assertThat(paid.values().stream().mapToLong(x -> x).sum()).isEqualTo(300);
    }

    /** AI끼리 여러 판: 재경기가 있어도 머니 합이 그대로이고 먼저 빠진 사람도 저장된다 */
    @Test
    void 섯다는_재경기가_있어도_머니_합이_그대로다() throws Exception {
        for (int k = 0; k < 12; k++) {
            List<Player> ps = new ArrayList<>();
            Host h = new Host();
            // 나간 사람(left)은 물으면 곧바로 기본값(체크·다이)이 된다
            Player gone = new Player(1L, "사람", "🙂", null, false, 0, 5_000);
            gone.left = true;
            ps.add(gone);
            for (int i = 0; i < 4; i++) {
                Player p = ai("AI" + i);
                p.money = 1_000L * (i + 1);
                ps.add(p);
            }
            SeotdaRoom r = new SeotdaRoom(1000, ps, h, null) {
                @Override
                protected void pause(long ms) {}
            };
            Method m = SeotdaRoom.class.getDeclaredMethod("round", List.class);
            m.setAccessible(true);
            m.invoke(r, (Object) null);
            assertThat(ps.stream().mapToLong(p -> p.money).sum()).isEqualTo(15_000);
            assertThat(ps).allMatch(p -> p.money >= 0);
            assertThat(h.saved).hasSize(1);
        }
    }
}
