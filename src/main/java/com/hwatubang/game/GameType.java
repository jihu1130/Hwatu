package com.hwatubang.game;

public enum GameType {
    MATGO("matgo", "맞고"),
    GOSTOP("gostop", "고스톱"),
    SEOTDA("seotda", "섯다"),
    BLACKJACK("blackjack", "블랙잭"),
    BACCARAT("baccarat", "바카라"),
    HOLDEM("holdem", "홀덤");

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
        return stake * switch (this) {
            case SEOTDA -> 3;
            case BLACKJACK, BACCARAT -> 5;
            case HOLDEM -> 20;
            default -> 10;
        };
    }

    /** 맞고·고스톱 규칙(나는 점수, 박)을 쓰는 게임인가 */
    public boolean goStop() {
        return this == MATGO || this == GOSTOP;
    }

    /** 이 게임에서 고를 수 있는 인원으로 맞춘다 */
    public int size(int want) {
        return switch (this) {
            case MATGO -> 2;
            case GOSTOP -> 3;
            case BACCARAT -> 1;   // 겨루는 상대가 없으므로 저마다 자기 테이블에서
            case SEOTDA -> Math.clamp(want, 2, 5);
            case BLACKJACK -> Math.clamp(want, 1, 5);
            case HOLDEM -> Math.clamp(want, 2, 6);
        };
    }
}
