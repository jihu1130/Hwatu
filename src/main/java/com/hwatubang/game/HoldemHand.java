package com.hwatubang.game;

import java.util.List;

/** 홀덤 족보: 5~7장에서 가장 높은 다섯 장. 값이 클수록 높고, 같으면 무승부 */
public final class HoldemHand {
    private static final String[] NAMES = {"하이 카드", "원 페어", "투 페어", "트리플", "스트레이트", "플러시", "풀하우스", "포카드", "스트레이트 플러시"};

    private HoldemHand() {}

    /** 0 하이 카드 ~ 8 스트레이트 플러시 */
    public static int category(int score) {
        return score >> 20;
    }

    public static String name(int score) {
        int cat = category(score), top = score >> 16 & 15;
        if (cat == 8 && top == 14) return "로열 플러시";
        return TCard.rankName(top) + " " + NAMES[cat];
    }

    private static int make(int cat, int... ks) {
        int v = cat;
        for (int i = 0; i < 5; i++) v = v << 4 | (i < ks.length ? ks[i] : 0);
        return v;
    }

    /** 스트레이트의 가장 높은 숫자. 없으면 0 (A-2-3-4-5는 5) */
    private static int straight(int mask) {
        if ((mask >> 14 & 1) == 1) mask |= 2;
        for (int h = 14; h >= 5; h--) if ((mask >> (h - 4) & 31) == 31) return h;
        return 0;
    }

    public static int score(List<TCard> cs) {
        int[] cnt = new int[15];
        int[] suitN = new int[4], suitMask = new int[4];
        int mask = 0;
        for (TCard c : cs) {
            cnt[c.high()]++;
            suitN[c.suit()]++;
            suitMask[c.suit()] |= 1 << c.high();
            mask |= 1 << c.high();
        }
        int flush = -1;
        for (int s = 0; s < 4; s++) if (suitN[s] >= 5) flush = s;
        if (flush >= 0) {
            int h = straight(suitMask[flush]);
            if (h > 0) return make(8, h);
        }
        int four = 0, t1 = 0, t2 = 0, p1 = 0, p2 = 0;
        for (int r = 14; r >= 2; r--) {
            if (cnt[r] == 4) four = r;
            else if (cnt[r] == 3) {
                if (t1 == 0) t1 = r;
                else t2 = r;
            } else if (cnt[r] == 2) {
                if (p1 == 0) p1 = r;
                else if (p2 == 0) p2 = r;
            }
        }
        if (four > 0) return make(7, four, kick(mask, 1, four, 0)[0]);
        if (t1 > 0 && (t2 > 0 || p1 > 0)) return make(6, t1, Math.max(t2, p1));
        if (flush >= 0) return make(5, kick(suitMask[flush], 5, 0, 0));
        int st = straight(mask);
        if (st > 0) return make(4, st);
        if (t1 > 0) {
            int[] k = kick(mask, 2, t1, 0);
            return make(3, t1, k[0], k[1]);
        }
        if (p2 > 0) return make(2, p1, p2, kick(mask, 1, p1, p2)[0]);
        if (p1 > 0) {
            int[] k = kick(mask, 3, p1, 0);
            return make(1, p1, k[0], k[1], k[2]);
        }
        return make(0, kick(mask, 5, 0, 0));
    }

    /** a, b를 뺀 높은 숫자 n개 */
    private static int[] kick(int mask, int n, int a, int b) {
        int[] o = new int[n];
        int k = 0;
        for (int r = 14; r >= 2 && k < n; r--) if ((mask >> r & 1) == 1 && r != a && r != b) o[k++] = r;
        return o;
    }
}
