package com.hwatubang.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 판돈 단계. 기본 네 단계(100 ~ 1만)는 누구나 고를 수 있고,
 * 그보다 큰 판돈은 머니가 많아지면 열린다 (판돈의 100배).
 * 판을 열 때(매칭 · 친구 방 만들기)만 열림 조건을 보고, 친구 방에 들어갈 때는 그 판에 필요한 최소 머니만 본다.
 */
public final class Stakes {
    /** 판돈 → 여는 데 필요한 머니 */
    public static final Map<Long, Long> UNLOCK = new LinkedHashMap<>();

    static {
        UNLOCK.put(100L, 0L);
        UNLOCK.put(1_000L, 0L);
        UNLOCK.put(5_000L, 0L);
        UNLOCK.put(10_000L, 0L);
        UNLOCK.put(50_000L, 5_000_000L);
        UNLOCK.put(100_000L, 10_000_000L);
        UNLOCK.put(500_000L, 50_000_000L);
        UNLOCK.put(1_000_000L, 100_000_000L);
        UNLOCK.put(5_000_000L, 500_000_000L);
        UNLOCK.put(10_000_000L, 1_000_000_000L);
    }

    private Stakes() {}

    public static boolean valid(long stake) {
        return UNLOCK.containsKey(stake);
    }

    public static long unlockAt(long stake) {
        return UNLOCK.getOrDefault(stake, Long.MAX_VALUE);
    }

    public static boolean open(long stake, long money) {
        return money >= unlockAt(stake);
    }

    /** 브라우저로 보낼 판돈 표: [{stake, unlock}] (어느 것을 보여 줄지는 브라우저가 지금 머니로 정한다) */
    public static List<Map<String, Object>> table() {
        List<Map<String, Object>> out = new ArrayList<>();
        UNLOCK.forEach((stake, unlock) -> out.add(Map.of("stake", stake, "unlock", unlock)));
        return out;
    }
}
