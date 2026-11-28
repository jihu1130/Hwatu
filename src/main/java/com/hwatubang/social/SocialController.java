package com.hwatubang.social;

import com.hwatubang.achv.AchievementService;
import com.hwatubang.match.MatchService;
import com.hwatubang.record.RankingService;
import com.hwatubang.user.AuthController;
import com.hwatubang.user.User;
import com.hwatubang.user.UserService;
import com.hwatubang.ws.GameSocketHandler;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 프로필 꾸미기 · 프로필 카드 · 친구 */
@RestController
@RequestMapping("/api")
public class SocialController {
    private final UserService users;
    private final SocialService social;
    private final AchievementService achv;
    private final MatchService match;
    private final GameSocketHandler sockets;

    public SocialController(UserService users, SocialService social, AchievementService achv, MatchService match, GameSocketHandler sockets) {
        this.users = users;
        this.social = social;
        this.achv = achv;
        this.match = match;
        this.sockets = sockets;
    }

    private User me(HttpSession s) {
        return AuthController.current(users, s);
    }

    /* ── 꾸미기 ── */

    @GetMapping("/profile/options")
    public Map<String, Object> options(HttpSession s) {
        return social.options(me(s));
    }

    public record ProfileReq(String avatar, String frame, String bio) {}

    @PutMapping("/me/profile")
    public Map<String, Object> profile(@RequestBody ProfileReq r, HttpSession s) {
        User u = me(s);
        return AuthController.dto(social.updateProfile(u.id, r.avatar(), r.frame(), r.bio()));
    }

    /* ── 프로필 카드 ── */

    @GetMapping("/users/{id}/profile")
    public Map<String, Object> card(@PathVariable Long id, HttpSession s) {
        User viewer = me(s);
        User u = users.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "없는 사용자입니다."));
        Map<String, Object> m = person(u);
        m.put("bio", u.bio);
        m.put("guest", u.guest);
        m.put("createdAt", u.createdAt == null ? null : u.createdAt.toEpochMilli());
        m.put("stats", Map.of(
                "matgo", Map.of("w", u.matgoW, "l", u.matgoL),
                "gostop", Map.of("w", u.gostopW, "l", u.gostopL),
                "seotda", Map.of("w", u.seotdaW, "l", u.seotdaL)));
        m.put("achv", achv.earned(u.id).size());
        m.put("achvTotal", AchievementService.DEFS.size());
        m.put("me", viewer.id.equals(u.id));
        m.put("relation", viewer.id.equals(u.id) ? "self" : social.relation(viewer.id, u.id));
        return m;
    }

    /** 이름 · 아바타 · 테두리 · 칭호 · 접속 상태 */
    private Map<String, Object> person(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("nickname", u.nickname);
        m.put("avatar", u.avatar);
        m.put("frame", u.frame);
        m.put("title", RankingService.titleText(u.title));
        boolean online = sockets.isOnline(u.id);
        m.put("online", online);
        m.put("status", !online ? "off" : match.roomOf(u.id) != null ? "game" : match.isBusy(u.id) ? "wait" : "lobby");
        return m;
    }

    /* ── 친구 ── */

    @GetMapping("/friends")
    public Map<String, Object> friends(HttpSession s) {
        User u = me(s);
        SocialService.Lists l = social.lists(u.id);
        List<Long> all = new java.util.ArrayList<>(l.friends());
        all.addAll(l.incoming());
        all.addAll(l.outgoing());
        Map<Long, User> by = social.usersById(all);
        // 접속한 친구 먼저, 그다음 이름순
        Comparator<Map<String, Object>> order = Comparator.<Map<String, Object>, Boolean>comparing(x -> !(Boolean) x.get("online"))
                .thenComparing(x -> (String) x.get("nickname"));
        return Map.of(
                "friends", l.friends().stream().map(by::get).filter(java.util.Objects::nonNull).map(this::person).sorted(order).toList(),
                "incoming", l.incoming().stream().map(by::get).filter(java.util.Objects::nonNull).map(this::person).toList(),
                "outgoing", l.outgoing().stream().map(by::get).filter(java.util.Objects::nonNull).map(this::person).toList(),
                "max", SocialService.MAX_FRIENDS);
    }

    @GetMapping("/friends/search")
    public List<Map<String, Object>> search(@RequestParam(defaultValue = "") String q, HttpSession s) {
        User u = me(s);
        return social.search(u.id, q).stream().map(x -> {
            Map<String, Object> m = person(x);
            m.put("relation", social.relation(u.id, x.id));
            return m;
        }).toList();
    }

    public record FriendReq(Long userId) {}

    @PostMapping("/friends")
    public Map<String, Object> request(@RequestBody FriendReq r, HttpSession s) {
        User u = me(s);
        boolean now = social.request(u.id, r.userId());
        Map<String, Object> from = Map.of("id", u.id, "nickname", u.nickname, "avatar", u.avatar);
        if (now) sockets.sendTo(r.userId(), Map.of("t", "friendOk", "from", from));
        else sockets.sendTo(r.userId(), Map.of("t", "friendReq", "from", from));
        return Map.of("friend", now);
    }

    @PostMapping("/friends/{id}/accept")
    public Map<String, Object> accept(@PathVariable Long id, HttpSession s) {
        User u = me(s);
        social.accept(u.id, id);
        sockets.sendTo(id, Map.of("t", "friendOk", "from", Map.of("id", u.id, "nickname", u.nickname, "avatar", u.avatar)));
        return Map.of("ok", true);
    }

    @DeleteMapping("/friends/{id}")
    public Map<String, Object> remove(@PathVariable Long id, HttpSession s) {
        social.remove(me(s).id, id);
        return Map.of("ok", true);
    }
}
