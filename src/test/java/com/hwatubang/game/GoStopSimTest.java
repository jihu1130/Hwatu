package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoStopSimTest {
    private static Player p(int seat) {
        Player x = new Player(null, "p" + seat, "🙂", "중수", true, 50, 100_000);
        x.seat = seat;
        return x;
    }

    /** 맞고 중반: 손패 5장씩, 바닥 6장, 먹은 패 10장·8장, 더미 14장 */
    @Test
    void oddsAddUpAndRunQuickly() {
        for (int trial = 0; trial < 20; trial++) {
            List<Card> d = Deck.shuffled(Deck.CARDS);
            Player me = p(0), op = p(1);
            me.hand = new ArrayList<>(d.subList(0, 5));
            op.hand = new ArrayList<>(d.subList(5, 10));
            List<Card> floor = new ArrayList<>(d.subList(10, 16));
            me.captured = new ArrayList<>(d.subList(16, 26));
            op.captured = new ArrayList<>(d.subList(26, 34));
            int deck = 48 - 34;
            long t = System.nanoTime();
            GoStopSim.Odds o = GoStopSim.ifGo(List.of(me, op), me, floor, deck, new HashMap<>(), 7, 7);
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertNotNull(o);
            assertEquals(100, o.win() + o.lose() + o.nagari());
            assertTrue(o.win() >= 0 && o.lose() >= 0 && o.nagari() >= 0);
            assertTrue(ms < 2000, "too slow: " + ms + "ms");
        }
    }

    /** 카드 수가 맞지 않으면 예측하지 않는다 */
    @Test
    void mismatchReturnsNull() {
        List<Card> d = Deck.shuffled(Deck.CARDS);
        Player me = p(0), op = p(1);
        me.hand = new ArrayList<>(d.subList(0, 5));
        op.hand = new ArrayList<>(d.subList(5, 10));
        assertNull(GoStopSim.ifGo(List.of(me, op), me, List.of(), 3, new HashMap<>(), 7, 7));
    }

    /** 3인 고스톱, 폭탄패를 든 상대가 있어도 동작 */
    @Test
    void threePlayersWithBombCards() {
        List<Card> d = Deck.shuffled(Deck.CARDS);
        Player a = p(0), b = p(1), c = p(2);
        a.hand = new ArrayList<>(d.subList(0, 3));
        b.hand = new ArrayList<>(d.subList(3, 5));
        b.hand.add(Card.bombCard(100));
        c.hand = new ArrayList<>(d.subList(5, 8));
        List<Card> floor = new ArrayList<>(d.subList(8, 12));
        a.captured = new ArrayList<>(d.subList(12, 24));
        b.captured = new ArrayList<>(d.subList(24, 32));
        c.captured = new ArrayList<>(d.subList(32, 38));
        GoStopSim.Odds o = GoStopSim.ifGo(List.of(a, b, c), a, floor, 48 - 38, new HashMap<>(), 3, 3);
        assertNotNull(o);
        assertEquals(100, o.win() + o.lose() + o.nagari());
    }
}
