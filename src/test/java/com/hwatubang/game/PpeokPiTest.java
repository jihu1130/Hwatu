package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 처음 바닥에 깔린 3장 먹기와 피 뺏기 */
class PpeokPiTest {
    private static final RoomHost HOST = new RoomHost() {
        public void persist(Player p, Room r, boolean w, String n, java.util.Set<String> f) {}
        public void detach(Player p, Room r) {}
        public void roomClosed(Room r) {}
    };

    private static Player ai(String name) {
        return new Player(null, name, "🙂", "중수", true, 50, 100_000);
    }

    private static List<Card> month(int m) {
        return Deck.CARDS.stream().filter(c -> c.month() == m).toList();
    }

    private static Card card(int m, char t) {
        return month(m).stream().filter(c -> c.type() == t).findFirst().orElseThrow();
    }

    private static Card plainPi(int m) {
        return month(m).stream().filter(c -> c.pv() == 1).findFirst().orElseThrow();
    }

    private static Card ssang(int m) {
        return month(m).stream().filter(Card::ssang).findFirst().orElseThrow();
    }

    private static Field field(String n) throws Exception {
        Field f = GoStopRoom.class.getDeclaredField(n);
        f.setAccessible(true);
        return f;
    }

    /** 바닥에 1월 3장이 깔린 판에서 me가 1월 네 번째 장을 낸다 */
    private static GoStopRoom eat(Player me, Player op, List<Card> opCaptured) throws Exception {
        GoStopRoom r = new GoStopRoom(GameType.MATGO, 1000, List.of(me, op), HOST, null);
        me.hand = new ArrayList<>(List.of(month(1).get(0), card(2, 'T')));
        op.hand = new ArrayList<>(List.of(card(4, 'T')));
        op.captured = new ArrayList<>(opCaptured);
        field("floor").set(r, new ArrayList<>(List.of(month(1).get(1), month(1).get(2), month(1).get(3), card(5, 'T'))));
        field("deck").set(r, new ArrayList<>(List.of(card(7, 'T'), card(8, 'Y'))));
        Method mark = GoStopRoom.class.getDeclaredMethod("markFloorPpeok");
        mark.setAccessible(true);
        mark.invoke(r);
        assertEquals(Map.of(1, GoStopRoom.FLOOR_PPEOK), field("ppeokOwner").get(r));

        Class<?> act = Class.forName("com.hwatubang.game.GoStopRoom$Act");
        Constructor<?> k = act.getDeclaredConstructor(Card.class, boolean.class, boolean.class);
        k.setAccessible(true);
        Method play = GoStopRoom.class.getDeclaredMethod("playTurn", Player.class, act);
        play.setAccessible(true);
        play.invoke(r, me, k.newInstance(me.hand.get(0), false, false));
        return r;
    }

    @Test
    void 처음_깔린_3장을_먹으면_상대_피를_한_장_가져온다() throws Exception {
        Player me = ai("나"), op = ai("상대");
        Card pi = plainPi(10);
        eat(me, op, List.of(pi, ssang(11), card(6, 'Y')));
        assertTrue(me.captured.containsAll(month(1)));
        assertTrue(me.captured.contains(pi), "쌍피보다 일반 피를 먼저");
        assertEquals(2, op.captured.size());
    }

    @Test
    void 상대가_쌍피밖에_없으면_쌍피를_가져온다() throws Exception {
        Player me = ai("나"), op = ai("상대");
        eat(me, op, List.of(ssang(11), card(6, 'Y')));
        assertTrue(me.captured.contains(ssang(11)));
        assertFalse(op.captured.contains(ssang(11)));
    }

    @Test
    void 상대에게_피가_없으면_아무것도_가져오지_않는다() throws Exception {
        Player me = ai("나"), op = ai("상대");
        eat(me, op, List.of(card(6, 'Y')));
        assertEquals(4, me.captured.size());
        assertEquals(1, op.captured.size());
    }

    @Test
    void 쌍피로_쓰는_국진은_마지막에_가져온다() {
        Card guk = card(9, 'Y');
        assertEquals(ssang(12), GoStopRoom.pickPi(List.of(guk, ssang(12)), true));
        assertEquals(guk, GoStopRoom.pickPi(List.of(card(6, 'Y'), guk), true));
        assertNull(GoStopRoom.pickPi(List.of(card(6, 'Y'), guk), false), "열끗으로 쓰는 국진은 못 가져온다");
    }
}
