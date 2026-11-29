package com.hwatubang.game;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class Deck {
    public static final Random RND = new SecureRandom();
    public static final List<Card> CARDS;
    public static final List<Card> SEOTDA;

    private static int seq = 0;

    private static Card c(int m, char t, String... flags) {
        boolean ssang = false, godori = false, gukjin = false, bi = false;
        String tti = null;
        for (String f : flags) {
            switch (f) {
                case "ssang" -> ssang = true;
                case "godori" -> godori = true;
                case "gukjin" -> gukjin = true;
                case "bi" -> bi = true;
                default -> tti = f;
            }
        }
        return new Card(seq++, m, t, ssang, godori, gukjin, bi, tti);
    }

    static {
        CARDS = List.of(
                c(1, 'G'), c(1, 'T', "hong"), c(1, 'P'), c(1, 'P'),
                c(2, 'Y', "godori"), c(2, 'T', "hong"), c(2, 'P'), c(2, 'P'),
                c(3, 'G'), c(3, 'T', "hong"), c(3, 'P'), c(3, 'P'),
                c(4, 'Y', "godori"), c(4, 'T', "cho"), c(4, 'P'), c(4, 'P'),
                c(5, 'Y'), c(5, 'T', "cho"), c(5, 'P'), c(5, 'P'),
                c(6, 'Y'), c(6, 'T', "cheong"), c(6, 'P'), c(6, 'P'),
                c(7, 'Y'), c(7, 'T', "cho"), c(7, 'P'), c(7, 'P'),
                c(8, 'G'), c(8, 'Y', "godori"), c(8, 'P'), c(8, 'P'),
                c(9, 'Y', "gukjin"), c(9, 'T', "cheong"), c(9, 'P'), c(9, 'P'),
                c(10, 'Y'), c(10, 'T', "cheong"), c(10, 'P'), c(10, 'P'),
                c(11, 'G'), c(11, 'P', "ssang"), c(11, 'P'), c(11, 'P'),
                c(12, 'G', "bi"), c(12, 'Y'), c(12, 'T', "plain"), c(12, 'P', "ssang"));
        List<Card> s = new ArrayList<>();
        for (int m = 1; m <= 10; m++) {
            final int mm = m;
            List<Card> month = CARDS.stream().filter(x -> x.month() == mm).toList();
            s.add(month.stream().filter(x -> x.type() == 'G').findFirst()
                    .orElseGet(() -> month.stream().filter(x -> x.type() == 'Y').findFirst().orElseThrow()));
            // 피는 쓰지 않는다: 나머지 한 장은 띠 (8월은 띠가 없어 열끗)
            s.add(month.stream().filter(x -> x.type() == 'T').findFirst()
                    .orElseGet(() -> month.stream().filter(x -> x.type() == 'Y').findFirst().orElseThrow()));
        }
        SEOTDA = List.copyOf(s);
    }

    private Deck() {}

    public static List<Card> shuffled(List<Card> src) {
        List<Card> d = new ArrayList<>(src);
        Collections.shuffle(d, RND);
        return d;
    }

    public static double rand(double a, double b) {
        return a + RND.nextDouble() * (b - a);
    }
}
