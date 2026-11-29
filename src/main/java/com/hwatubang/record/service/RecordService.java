package com.hwatubang.record.service;

import com.hwatubang.record.entity.GameRecord;
import com.hwatubang.record.repository.GameRecordRepository;
import com.hwatubang.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 최근 판 기록: 판이 끝날 때 사람마다 한 줄씩 남기고, 30일이 지난 기록은 지운다 */
@Service
public class RecordService {
    private static final Logger log = LoggerFactory.getLogger(RecordService.class);
    private static final Duration KEEP = Duration.ofDays(30);

    private final GameRecordRepository repo;

    public RecordService(GameRecordRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public void add(Long userId, String game, long stake, long delta, long moneyAfter, boolean win,
                    boolean friend, String note, String others) {
        GameRecord r = new GameRecord();
        r.userId = userId;
        r.game = game;
        r.stake = stake;
        r.delta = delta;
        r.moneyAfter = moneyAfter;
        r.win = win;
        r.friend = friend;
        r.note = cut(note, 120);
        r.others = cut(others, 200);
        r.createdAt = Instant.now();
        repo.save(r);
    }

    private static String cut(String s, int n) {
        if (s == null) return null;
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }

    /** 최근 50판과 오늘(한국 날짜) 요약 */
    public Map<String, Object> history(Long userId) {
        Instant since = UserService.today().atStartOfDay(UserService.KST).toInstant();
        List<Map<String, Object>> items = repo.findTop50ByUserIdOrderByIdDesc(userId).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", r.game);
            m.put("stake", r.stake);
            m.put("delta", r.delta);
            m.put("money", r.moneyAfter);
            m.put("win", r.win);
            m.put("friend", r.friend);
            m.put("note", r.note);
            m.put("others", r.others);
            m.put("at", r.createdAt.toEpochMilli());
            return m;
        }).toList();
        Map<String, Object> today = new LinkedHashMap<>();
        today.put("games", repo.countSince(userId, since));
        today.put("wins", repo.winsSince(userId, since));
        today.put("delta", repo.sumDeltaSince(userId, since));
        return Map.of("items", items, "today", today, "keepDays", KEEP.toDays());
    }

    /** 하루에 한 번 오래된 기록을 지운다 */
    @Scheduled(initialDelay = 60_000, fixedDelay = 6 * 60 * 60 * 1000)
    @Transactional
    public void prune() {
        int n = repo.deleteOlderThan(Instant.now().minus(KEEP));
        if (n > 0) log.info("pruned {} old game records", n);
    }
}
