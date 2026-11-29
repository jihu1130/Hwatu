package com.hwatubang.achv.service;

import com.hwatubang.achv.entity.Achievement;
import com.hwatubang.achv.repository.AchievementRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 업적: 판이 끝날 때나 출석할 때 조건을 채우면 얻고, 얻은 업적 하나를 칭호로 달 수 있다 */
@Service
public class AchievementService {
    private static final Logger log = LoggerFactory.getLogger(AchievementService.class);

    public record Def(String code, String icon, String name, String desc) {
        public Map<String, Object> brief() {
            return Map.of("code", code, "icon", icon, "name", name, "desc", desc);
        }
    }

    /** 업적 목록 (보여 주는 순서) */
    public static final List<Def> DEFS = List.of(
            new Def("first_win", "🎉", "첫 승리", "아무 게임이나 처음으로 이기기"),
            new Def("win10", "🥉", "10승", "모든 게임 합쳐 10번 이기기"),
            new Def("win100", "🥇", "100승", "모든 게임 합쳐 100번 이기기"),
            new Def("go3", "🔥", "쓰리고", "3고 이상 하고 이기기"),
            new Def("ogwang", "🌕", "오광", "광 다섯 장을 모아 이기기"),
            new Def("samppeok", "💥", "삼뻑", "한 판에 뻑 세 번으로 이기기"),
            new Def("chongtong", "🎴", "총통", "처음 받은 패에 같은 월 네 장"),
            new Def("bak", "🔨", "박 장인", "피박·광박을 함께 씌우고 이기기"),
            new Def("gwang38", "👑", "38광땡", "섯다에서 38광땡으로 이기기"),
            new Def("ttaengjabi", "🗡️", "땡잡이", "섯다에서 땡잡이로 땡을 잡기"),
            new Def("amhaeng", "🕵️", "암행어사", "섯다에서 암행어사로 광땡을 잡기"),
            new Def("blackjack", "🃏", "블랙잭", "블랙잭에서 첫 두 장으로 21을 만들어 이기기"),
            new Def("bactie", "🎯", "타이 적중", "바카라에서 타이에 걸어 맞히기"),
            new Def("quads", "🍀", "포카드", "홀덤에서 포카드 이상으로 이기기"),
            new Def("sflush", "🌈", "스트레이트 플러시", "홀덤에서 스트레이트 플러시로 이기기"),
            new Def("jackpot", "💰", "한탕", "한 판에 100만 냥 이상 따기"),
            new Def("rich", "💎", "부자", "머니 1억 냥 모으기"),
            new Def("daily7", "📅", "개근", "7일 연속 출석하기"),
            new Def("friend", "👥", "친구와 한 판", "친구 방에서 한 판 끝까지 하기"));

    private static final Map<String, Def> BY_CODE = DEFS.stream()
            .collect(Collectors.toMap(Def::code, d -> d, (a, b) -> a, LinkedHashMap::new));

    private final AchievementRepository repo;

    public AchievementService(AchievementRepository repo) {
        this.repo = repo;
    }

    public static Def def(String code) {
        return code == null ? null : BY_CODE.get(code);
    }

    /** 조건을 채운 업적 중 처음 얻은 것만 저장하고 돌려준다 */
    public List<Def> grant(Long userId, Collection<String> codes) {
        List<Def> got = new ArrayList<>();
        if (userId == null || codes == null) return got;
        for (String c : codes) {
            Def d = BY_CODE.get(c);
            if (d == null || repo.existsByUserIdAndCode(userId, c)) continue;
            try {
                Achievement a = new Achievement();
                a.userId = userId;
                a.code = c;
                a.createdAt = Instant.now();
                repo.save(a);
                got.add(d);
            } catch (DataIntegrityViolationException e) {
                // 동시에 두 번 얻으려 한 경우: 이미 있음
            } catch (Exception e) {
                log.warn("achievement {} for user {} failed", c, userId, e);
            }
        }
        return got;
    }

    public Set<String> earned(Long userId) {
        return repo.findByUserId(userId).stream().map(a -> a.code).collect(Collectors.toSet());
    }

    /** 업적 창: 전체 목록과 얻은 날 */
    public List<Map<String, Object>> list(Long userId) {
        Map<String, Instant> mine = repo.findByUserId(userId).stream()
                .collect(Collectors.toMap(a -> a.code, a -> a.createdAt, (a, b) -> a));
        return DEFS.stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>(d.brief());
            Instant at = mine.get(d.code());
            m.put("earned", at != null);
            m.put("at", at == null ? null : at.toEpochMilli());
            return m;
        }).toList();
    }
}
