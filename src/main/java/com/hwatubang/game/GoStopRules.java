package com.hwatubang.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 맞고·고스톱 규칙 (친구 방에서 방장이 고른다. 일반 매칭은 기본 규칙)
 * @param winScore 나는 점수 (맞고 5·7점, 고스톱 3·5점)
 * @param bak      피박·광박·멍박 적용
 * @param gobak    고박 적용
 */
public record GoStopRules(int winScore, boolean bak, boolean gobak) {

    public static GoStopRules standard(int players) {
        return new GoStopRules(players == 2 ? 7 : 3, true, true);
    }

    /** 브라우저에서 온 값을 정리한다. 이상한 값이면 기본값 */
    public static GoStopRules of(int players, Integer winScore, Boolean bak, Boolean gobak) {
        GoStopRules d = standard(players);
        List<Integer> allowed = players == 2 ? List.of(5, 7) : List.of(3, 5);
        int w = winScore != null && allowed.contains(winScore) ? winScore : d.winScore();
        return new GoStopRules(w, bak == null ? d.bak() : bak, gobak == null ? d.gobak() : gobak);
    }

    public boolean isStandard(int players) {
        return equals(standard(players));
    }

    /** 사람이 읽을 요약 (예: 5점 나기 · 박 없음) */
    public String summary() {
        List<String> s = new ArrayList<>();
        s.add(winScore + "점 나기");
        if (!bak) s.add("박 없음");
        if (!gobak) s.add("고박 없음");
        return String.join(" · ", s);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("winScore", winScore);
        m.put("bak", bak);
        m.put("gobak", gobak);
        m.put("summary", summary());
        return m;
    }
}
