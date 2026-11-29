package com.hwatubang.record.service;

import com.hwatubang.achv.service.AchievementService;
import com.hwatubang.record.repository.GameRecordRepository;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.repository.UserRepository;
import com.hwatubang.user.service.UserService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 순위: 이번 주 수익, 승률(화투 10판 이상), 한 판 최고 수익(30일) */
@Service
public class RankingService {
    private static final int TOP = 10;
    private static final int MIN_GAMES = 10;

    private final GameRecordRepository records;
    private final UserRepository users;

    public RankingService(GameRecordRepository records, UserRepository users) {
        this.records = records;
        this.users = users;
    }

    public static String titleText(String code) {
        AchievementService.Def d = AchievementService.def(code);
        return d == null ? null : d.icon() + " " + d.name();
    }

    /** 이번 주 월요일 0시 (한국 시간) */
    static Instant weekStart() {
        return UserService.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(UserService.KST).toInstant();
    }

    public Map<String, Object> all() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("weekly", byUser(records.weekly(weekStart(), PageRequest.of(0, TOP * 3))));
        m.put("best", byUser(records.best(Instant.now().minus(java.time.Duration.ofDays(30)), PageRequest.of(0, TOP * 3))));
        m.put("winrate", winRate());
        m.put("minGames", MIN_GAMES);
        return m;
    }

    /** [userId, 값] 목록을 사람 정보와 묶는다. 관리자·정지 계정은 뺀다 */
    private List<Map<String, Object>> byUser(List<Object[]> rows) {
        List<Long> ids = rows.stream().map(r -> (Long) r[0]).toList();
        Map<Long, User> us = new HashMap<>();
        users.findAllById(ids).forEach(u -> us.put(u.id, u));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] r : rows) {
            User u = us.get((Long) r[0]);
            long v = ((Number) r[1]).longValue();
            if (u == null || u.admin || u.banned || v <= 0) continue;
            Map<String, Object> m = person(u);
            m.put("value", v);
            out.add(m);
            if (out.size() >= TOP) break;
        }
        return out;
    }

    private List<Map<String, Object>> winRate() {
        return users.withGamesAtLeast(MIN_GAMES).stream()
                .sorted(Comparator.comparingDouble(RankingService::rate).reversed()
                        .thenComparing(Comparator.comparingInt(RankingService::games).reversed()))
                .limit(TOP)
                .map(u -> {
                    Map<String, Object> m = person(u);
                    m.put("rate", Math.round(rate(u) * 1000) / 10.0);
                    m.put("games", games(u));
                    return m;
                }).toList();
    }

    private static int games(User u) {
        return u.matgoW + u.matgoL + u.gostopW + u.gostopL + u.seotdaW + u.seotdaL;
    }

    private static double rate(User u) {
        int g = games(u);
        return g == 0 ? 0 : (double) (u.matgoW + u.gostopW + u.seotdaW) / g;
    }

    private static Map<String, Object> person(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("nickname", u.nickname);
        m.put("avatar", u.avatar);
        m.put("frame", u.frame);
        m.put("title", titleText(u.title));
        return m;
    }
}
