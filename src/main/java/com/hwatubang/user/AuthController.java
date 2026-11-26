package com.hwatubang.user;

import com.hwatubang.match.MatchService;
import com.hwatubang.ws.GameSocketHandler;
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

    public AuthController(UserService users, MatchService match, GameSocketHandler sockets) {
        this.users = users;
        this.match = match;
        this.sockets = sockets;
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

    @GetMapping("/lobby")
    public Map<String, Object> lobby() {
        List<Map<String, Object>> rank = users.ranking().stream()
                .map(u -> Map.<String, Object>of("nickname", u.nickname, "avatar", u.avatar, "money", u.money))
                .toList();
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
        m.put("stats", Map.of(
                "matgo", Map.of("w", u.matgoW, "l", u.matgoL),
                "gostop", Map.of("w", u.gostopW, "l", u.gostopL),
                "seotda", Map.of("w", u.seotdaW, "l", u.seotdaL)));
        return m;
    }
}
