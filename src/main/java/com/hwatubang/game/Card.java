package com.hwatubang.game;

/**
 * 화투 한 장. id 0~47은 브라우저(js/cards.js)의 카드 순서와 같다. id 100 이상은 폭탄패.
 * type: G 광, Y 열끗, T 띠, P 피, B 폭탄패
 */
public record Card(int id, int month, char type, boolean ssang, boolean godori, boolean gukjin, boolean bi, String tti) {

    public boolean bomb() {
        return type == 'B';
    }

    public int pv() {
        return type == 'P' ? (ssang ? 2 : 1) : 0;
    }

    public static Card bombCard(int id) {
        return new Card(id, 0, 'B', false, false, false, false, null);
    }

    private static final String[] NAMES = {"", "송학", "매조", "벚꽃", "흑싸리", "난초", "모란", "홍싸리", "공산", "국화", "단풍", "오동", "비"};

    public String label() {
        if (bomb()) return "폭탄패";
        String t = ssang ? "쌍피" : switch (type) {
            case 'G' -> "광";
            case 'Y' -> "열끗";
            case 'T' -> "띠";
            default -> "피";
        };
        return month + "월 " + NAMES[month] + " " + t;
    }
}
