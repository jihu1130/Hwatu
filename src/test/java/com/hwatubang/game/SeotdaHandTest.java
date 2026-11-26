package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SeotdaHandTest {
    private static Card c(int id) {
        return Deck.CARDS.get(id);
    }

    private static SeotdaHand h(int a, int b) {
        return SeotdaHand.eval(c(a), c(b));
    }

    @Test
    void 광땡_순서() {
        assertThat(h(8, 28).name()).isEqualTo("38광땡");
        assertThat(h(0, 28).name()).isEqualTo("18광땡");
        assertThat(h(0, 8).name()).isEqualTo("13광땡");
        assertThat(h(8, 28).v()).isGreaterThan(h(0, 28).v());
    }

    @Test
    void 땡과_중간_족보() {
        assertThat(h(36, 38).name()).isEqualTo("장땡");
        assertThat(h(2, 6).name()).isEqualTo("알리");
        assertThat(h(14, 22).name()).isEqualTo("세륙");
        assertThat(h(36, 38).v()).isGreaterThan(h(32, 34).v());
        assertThat(h(32, 34).v()).isGreaterThan(h(2, 6).v());
    }

    @Test
    void 끗() {
        assertThat(h(6, 26).name()).isEqualTo("갑오");
        assertThat(h(6, 30).name()).isEqualTo("망통");
    }

    @Test
    void 특수패() {
        assertThat(h(8, 24).sp()).isEqualTo("ttaengjabi");
        assertThat(h(12, 24).sp()).isEqualTo("amhaeng");
        assertThat(h(14, 34).sp()).isEqualTo("gusa");
        assertThat(h(12, 32).sp()).isEqualTo("mgusa");
    }

    @Test
    void 섯다_덱은_20장() {
        assertThat(Deck.SEOTDA).hasSize(20);
    }
}
