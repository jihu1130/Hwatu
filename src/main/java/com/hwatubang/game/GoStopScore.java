package com.hwatubang.game;

import java.util.ArrayList;
import java.util.List;

public record GoStopScore(int total, int gw, int gc, int yc, int tc, int piCount, boolean gukPi,
                          int yeol, int godori, int tti, int hong, int cheong, int cho, int pi) {

    public static GoStopScore of(List<Card> cards) {
        List<Card> g = cards.stream().filter(c -> c.type() == 'G').toList();
        List<Card> y = cards.stream().filter(c -> c.type() == 'Y').toList();
        List<Card> t = cards.stream().filter(c -> c.type() == 'T').toList();
        List<Card> p = cards.stream().filter(c -> c.type() == 'P').toList();
        int gc = g.size();
        int gw = gc == 5 ? 15 : gc == 4 ? 4 : gc == 3 ? (g.stream().anyMatch(Card::bi) ? 2 : 3) : 0;
        boolean hasGuk = y.stream().anyMatch(Card::gukjin);
        int tc = t.size();
        int tti = tc >= 5 ? tc - 4 : 0;
        int hong = count(t, "hong") == 3 ? 3 : 0;
        int cheong = count(t, "cheong") == 3 ? 3 : 0;
        int cho = count(t, "cho") == 3 ? 3 : 0;
        int basePi = p.stream().mapToInt(Card::pv).sum();
        GoStopScore best = null;
        for (boolean gukPi : hasGuk ? new boolean[]{false, true} : new boolean[]{false}) {
            List<Card> ys = gukPi ? y.stream().filter(c -> !c.gukjin()).toList() : y;
            int piCount = basePi + (gukPi ? 2 : 0);
            int yc = ys.size();
            int yeol = yc >= 5 ? yc - 4 : 0;
            int godori = ys.stream().filter(Card::godori).count() == 3 ? 5 : 0;
            int pi = piCount >= 10 ? piCount - 9 : 0;
            int total = gw + yeol + godori + tti + hong + cheong + cho + pi;
            GoStopScore s = new GoStopScore(total, gw, gc, yc, tc, piCount, gukPi, yeol, godori, tti, hong, cheong, cho, pi);
            if (best == null || s.total > best.total || (s.total == best.total && s.piCount > best.piCount)) best = s;
        }
        return best;
    }

    private static long count(List<Card> t, String kind) {
        return t.stream().filter(c -> kind.equals(c.tti())).count();
    }

    public List<List<Object>> lines() {
        List<List<Object>> l = new ArrayList<>();
        if (gw > 0) l.add(List.of("광 " + gc + "장", gw));
        if (godori > 0) l.add(List.of("고도리", 5));
        if (yeol > 0) l.add(List.of("열끗 " + yc + "장", yeol));
        if (hong > 0) l.add(List.of("홍단", 3));
        if (cheong > 0) l.add(List.of("청단", 3));
        if (cho > 0) l.add(List.of("초단", 3));
        if (tti > 0) l.add(List.of("띠 " + tc + "장", tti));
        if (pi > 0) l.add(List.of("피 " + piCount + "장" + (gukPi ? " (국진 쌍피)" : ""), pi));
        return l;
    }
}
