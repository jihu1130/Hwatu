package com.hwatubang.game;

import java.util.Map;

/** 섯다 족보. v가 클수록 높다. sp: 특수패 종류 */
public record SeotdaHand(int v, String name, String sp) {
    private static final Map<Integer, SeotdaHand> MID = Map.of(
            102, new SeotdaHand(700, "알리", null),
            104, new SeotdaHand(690, "독사", null),
            109, new SeotdaHand(680, "구삥", null),
            110, new SeotdaHand(670, "장삥", null),
            410, new SeotdaHand(660, "장사", null),
            406, new SeotdaHand(650, "세륙", null));

    public static SeotdaHand eval(Card a, Card b) {
        Card x = a.month() <= b.month() ? a : b;
        Card y = x == a ? b : a;
        boolean gx = x.type() == 'G', gy = y.type() == 'G';
        boolean yx = x.type() == 'Y', yy = y.type() == 'Y';
        if (gx && gy) {
            if (x.month() == 3 && y.month() == 8) return new SeotdaHand(1000, "38광땡", null);
            if (x.month() == 1 && y.month() == 8) return new SeotdaHand(900, "18광땡", null);
            if (x.month() == 1 && y.month() == 3) return new SeotdaHand(900, "13광땡", null);
        }
        if (x.month() == y.month())
            return x.month() == 10 ? new SeotdaHand(810, "장땡", null) : new SeotdaHand(800 + x.month(), x.month() + "땡", null);
        if (x.month() == 3 && y.month() == 7 && gx && yy) return new SeotdaHand(500, "땡잡이", "ttaengjabi");
        if (x.month() == 4 && y.month() == 7 && yx && yy) return new SeotdaHand(501, "암행어사", "amhaeng");
        if (x.month() == 4 && y.month() == 9)
            return yx && yy ? new SeotdaHand(503, "멍텅구리구사", "mgusa") : new SeotdaHand(503, "구사", "gusa");
        SeotdaHand mid = MID.get(x.month() * 100 + y.month());
        if (mid != null) return mid;
        int k = (x.month() + y.month()) % 10;
        return new SeotdaHand(500 + k, k == 9 ? "갑오" : k == 0 ? "망통" : k + "끗", null);
    }

    public double strength() {
        if (v >= 900) return v == 1000 ? 1 : 0.97;
        if (v >= 801) return 0.82 + (v - 801) * 0.015;
        if (v >= 650) return switch (v) {
            case 700 -> 0.8;
            case 690 -> 0.77;
            case 680 -> 0.74;
            case 670 -> 0.72;
            case 660 -> 0.7;
            default -> 0.68;
        };
        if ("gusa".equals(sp) || "mgusa".equals(sp)) return 0.45;
        if ("ttaengjabi".equals(sp)) return 0.3;
        if ("amhaeng".equals(sp)) return 0.25;
        return 0.1 + (v - 500) * 0.055;
    }

    public static double firstStrength(Card c) {
        return 0.15 + c.month() * 0.035 + (c.type() == 'G' ? 0.2 : 0);
    }
}
