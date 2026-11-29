package com.hwatubang.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 트럼프 한 장. id 0~51: 무늬(♠ ♥ ♦ ♣) × 13 + (A, 2 ~ 10, J, Q, K). 브라우저 js/view-trump.js 와 순서가 같다 */
public record TCard(int id) {
    private static final String[] RANKS = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};

    /** 1(A) ~ 13(K) */
    public int rank() {
        return id % 13 + 1;
    }

    /** 홀덤 순위: 2 ~ 14(A) */
    public int high() {
        return rank() == 1 ? 14 : rank();
    }

    public int suit() {
        return id / 13;
    }

    /** 블랙잭 값: A는 1, 그림은 10 */
    public int bj() {
        return Math.min(10, rank());
    }

    /** 바카라 값: 10과 그림은 0 */
    public int bac() {
        return rank() >= 10 ? 0 : rank();
    }

    static String rankName(int high) {
        return RANKS[high == 14 ? 0 : high - 1];
    }

    /** 카드 여러 벌을 섞는다 */
    public static List<TCard> shoe(int decks) {
        List<TCard> d = new ArrayList<>(52 * decks);
        for (int k = 0; k < decks; k++) for (int i = 0; i < 52; i++) d.add(new TCard(i));
        Collections.shuffle(d, Deck.RND);
        return d;
    }

    public static List<Integer> ids(List<TCard> cs) {
        return List.copyOf(cs).stream().map(TCard::id).toList();
    }
}
