package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GukjinRulesTest {
    private static Card card(int month, char type) {
        return Deck.CARDS.stream().filter(c -> c.month() == month && c.type() == type).findFirst().orElseThrow();
    }

    /** 피 8장 + 국진: 쌍피로 쓰면 피 10장(1점), 열끗으로 쓰면 0점 */
    @Test
    void gukjinChoiceChangesScore() {
        List<Card> pis = Deck.CARDS.stream().filter(c -> c.type() == 'P' && c.pv() == 1).limit(8).toList();
        List<Card> cards = new java.util.ArrayList<>(pis);
        cards.add(card(9, 'Y'));
        assertEquals(1, GoStopScore.of(cards, true).total());
        assertEquals(10, GoStopScore.of(cards, true).piCount());
        assertEquals(0, GoStopScore.of(cards, false).total());
        assertEquals(1, GoStopScore.of(cards, false).yc());
        // 정하지 않으면 유리한 쪽 (쌍피)
        assertTrue(GoStopScore.of(cards).gukPi());
        assertEquals(1, GoStopScore.of(cards, null).total());
    }

    @Test
    void rulesFallBackToStandard() {
        assertEquals(new GoStopRules(7, true, true), GoStopRules.of(2, null, null, null));
        assertEquals(7, GoStopRules.of(2, 4, true, true).winScore());   // 맞고는 5·7점만
        assertEquals(5, GoStopRules.of(2, 5, true, true).winScore());
        assertEquals(3, GoStopRules.of(3, 7, true, true).winScore());   // 고스톱은 3·5점만
        GoStopRules r = GoStopRules.of(3, 5, false, false);
        assertFalse(r.isStandard(3));
        assertEquals("5점 나기 · 박 없음 · 고박 없음", r.summary());
        assertTrue(GoStopRules.standard(3).isStandard(3));
    }
}
