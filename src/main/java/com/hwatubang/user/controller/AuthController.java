package com.hwatubang.user.controller;

import com.hwatubang.achv.service.AchievementService;
import com.hwatubang.match.service.MatchService;
import com.hwatubang.record.service.RankingService;
import com.hwatubang.record.service.RecordService;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.service.UserService;
import com.hwatubang.ws.handler.GameSocketHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {
    public static final String UID = "uid";

    private final UserService users;
    private final MatchService match;
    private final GameSocketHandler sockets;
    private final RecordService records;
    private final AchievementService achv;
    private final RankingService ranks;

    public AuthController(UserService users, MatchService match, GameSocketHandler sockets, RecordService records,
                          AchievementService achv, RankingService ranks) {
        this.users = users;
        this.match = match;
        this.sockets = sockets;
        this.records = records;
        this.achv = achv;
        this.ranks = ranks;
    }

    /** 내 업적 목록과 지금 단 칭호 */
    @GetMapping("/me/achievements")
    public Map<String, Object> achievements(HttpSession session) {
        User u = current(session);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", achv.list(u.id));
        m.put("title", u.title);
        return m;
    }

    public record TitleReq(String code) {}

    /** 칭호 달기 · 떼기 (얻은 업적만) */
    @PutMapping("/me/title")
    public Map<String, Object> title(@RequestBody TitleReq r, HttpSession session) {
        User u = current(session);
        String code = r.code() == null || r.code().isBlank() ? null : r.code();
        if (code != null && (AchievementService.def(code) == null || !achv.earned(u.id).contains(code)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "얻은 업적만 칭호로 달 수 있습니다.");
        if (match.isBusy(u.id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중에는 칭호를 바꿀 수 없습니다.");
        return dto(users.setTitle(u.id, code));
    }

    /** 순위: 이번 주 수익 · 승률 · 한 판 최고 */
    @GetMapping("/rankings")
    public Map<String, Object> rankings() {
        return ranks.all();
    }

    public record SignupReq(String username, String password, String nickname) {}
    public record LoginReq(String username, String password) {}
    public record NickReq(String nickname) {}

    @PostMapping("/auth/signup")
    public Map<String, Object> signup(@RequestBody SignupReq r, HttpServletRequest req) {
        return start(users.signup(r.username(), r.password(), r.nickname()), req);
    }

    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody LoginReq r, HttpServletRequest req) {
        return start(users.login(r.username(), r.password()), req);
    }

    @PostMapping("/auth/guest")
    public Map<String, Object> guest(HttpServletRequest req) {
        return start(users.guest(), req);
    }

    @PostMapping("/auth/logout")
    public Map<String, Object> logout(HttpSession session) {
        Object uid = session.getAttribute(UID);
        if (uid instanceof Long id) sockets.closeUser(id);
        session.invalidate();
        return Map.of("ok", true);
    }

    private Map<String, Object> start(User u, HttpServletRequest req) {
        HttpSession old = req.getSession(false);
        if (old != null) old.invalidate();
        req.getSession(true).setAttribute(UID, u.id);
        return dto(u);
    }

    /** 로그인한 사용자. 없거나 정지된 계정이면 401 */
    public static User current(UserService users, HttpSession session) {
        Object uid = session.getAttribute(UID);
        User u = users.find(uid instanceof Long id ? id : null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."));
        if (u.banned) {
            session.invalidate();
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "정지된 계정입니다.");
        }
        return u;
    }

    private User current(HttpSession session) {
        return current(users, session);
    }

    public record PasswordReq(String current, String next) {}

    @PutMapping("/me/password")
    public Map<String, Object> password(@RequestBody PasswordReq r, HttpSession session) {
        users.changePassword(current(session).id, r.current(), r.next());
        return Map.of("ok", true);
    }

    @GetMapping("/me")
    public Map<String, Object> me(HttpSession session) {
        return dto(current(session));
    }

    @PutMapping("/me")
    public Map<String, Object> rename(@RequestBody NickReq r, HttpSession session) {
        User u = current(session);
        if (match.isBusy(u.id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중에는 닉네임을 바꿀 수 없습니다.");
        return dto(users.rename(u.id, r.nickname()));
    }

    @PostMapping("/me/refill")
    public Map<String, Object> refill(HttpSession session) {
        User u = current(session);
        if (match.isBusy(u.id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중에는 충전할 수 없습니다.");
        return dto(users.refill(u.id));
    }

    /** 내 최근 판 기록 */
    @GetMapping("/me/history")
    public Map<String, Object> history(HttpSession session) {
        return records.history(current(session).id);
    }

    /** 출석 보상 받기. 게임 중에는 판의 머니와 어긋나므로 막는다 */
    @PostMapping("/me/daily")
    public Map<String, Object> daily(HttpSession session) {
        User u = current(session);
        if (match.roomOf(u.id) != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중에는 받을 수 없습니다. 로비에서 받아 주세요.");
        long reward = users.claimDaily(u.id);
        User after = users.find(u.id).orElseThrow();
        Map<String, Object> m = dto(after);
        m.put("reward", reward);
        List<String> feats = new java.util.ArrayList<>();
        if (after.dailyStreak >= 7) feats.add("daily7");
        if (after.money >= 100_000_000L) feats.add("rich");
        m.put("achv", achv.grant(u.id, feats).stream().map(AchievementService.Def::brief).toList());
        return m;
    }

    @GetMapping("/lobby")
    public Map<String, Object> lobby() {
        List<Map<String, Object>> rank = users.ranking().stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id);
            m.put("nickname", u.nickname);
            m.put("avatar", u.avatar);
            m.put("frame", u.frame);
            m.put("money", u.money);
            m.put("title", RankingService.titleText(u.title));
            return m;
        }).toList();
        return Map.of("online", sockets.onlineCount(), "playing", match.playingCount(), "waiting", match.waitingCount(), "ranking", rank);
    }

    public static Map<String, Object> dto(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("username", u.username);
        m.put("nickname", u.nickname);
        m.put("avatar", u.avatar);
        m.put("money", u.money);
        m.put("guest", u.guest);
        m.put("admin", u.admin);
        m.put("daily", UserService.dailyInfo(u));
        m.put("stakes", com.hwatubang.game.Stakes.table());
        AchievementService.Def t = AchievementService.def(u.title);
        m.put("title", t == null ? null : t.brief());
        m.put("bio", u.bio);
        m.put("frame", u.frame);
        m.put("stats", stats(u));
        return m;
    }

    /** 게임마다 승·패 */
    public static Map<String, Object> stats(User u) {
        return Map.of(
                "matgo", Map.of("w", u.matgoW, "l", u.matgoL),
                "gostop", Map.of("w", u.gostopW, "l", u.gostopL),
                "seotda", Map.of("w", u.seotdaW, "l", u.seotdaL),
                "blackjack", Map.of("w", u.blackjackW, "l", u.blackjackL),
                "baccarat", Map.of("w", u.baccaratW, "l", u.baccaratL),
                "holdem", Map.of("w", u.holdemW, "l", u.holdemL));
    }
}
