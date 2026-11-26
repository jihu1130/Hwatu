package com.hwatubang.game;

public enum GameType {
    MATGO("matgo", "맞고"),
    GOSTOP("gostop", "고스톱"),
    SEOTDA("seotda", "섯다");

    public final String code;
    public final String title;

    GameType(String code, String title) {
        this.code = code;
        this.title = title;
    }

    public static GameType of(String code) {
        for (GameType t : values()) if (t.code.equals(code)) return t;
        return null;
    }

    /** 한 판에 필요한 최소 머니 */
    public long need(long stake) {
        return this == SEOTDA ? stake * 3 : stake * 10;
    }
}
