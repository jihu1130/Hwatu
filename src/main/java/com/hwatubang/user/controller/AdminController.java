package com.hwatubang.user.controller;

import com.hwatubang.match.service.MatchService;
import com.hwatubang.ops.service.BackupService;
import com.hwatubang.record.service.RecordService;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.service.UserService;
import com.hwatubang.ws.handler.GameSocketHandler;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** 관리자 전용 API: 현황, 방·대기열, 사용자 관리, 공지 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final UserService users;
    private final MatchService match;
    private final GameSocketHandler sockets;
    private final RecordService records;
    private final BackupService backups;
    private final Instant startedAt = Instant.now();

    public AdminController(UserService users, MatchService match, GameSocketHandler sockets, RecordService records,
                           BackupService backups) {
        this.users = users;
        this.match = match;
        this.sockets = sockets;
        this.records = records;
        this.backups = backups;
    }

    /* ── DB 백업 ── */

    @GetMapping("/backups")
    public Map<String, Object> backups(HttpSession session) throws java.io.IOException {
        admin(session);
        return Map.of("items", backups.list(), "keep", backups.keep());
    }

    @PostMapping("/backups")
    public Map<String, Object> backupNow(HttpSession session) throws java.io.IOException {
        admin(session);
        return backups.backupNow();
    }

    private User admin(HttpSession session) {
        User u = AuthController.current(users, session);
        if (!u.admin) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "관리자만 쓸 수 있습니다.");
        return u;
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    /* ── 현황 ── */

    @GetMapping("/status")
    public Map<String, Object> status(HttpSession session) {
        admin(session);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("online", sockets.onlineCount());
        m.put("rooms", match.roomCount());
        m.put("playing", match.playingCount());
        m.put("waiting", match.waitingCount());
        m.put("members", users.memberCount());
        m.put("accounts", users.totalCount());
        m.put("banned", users.bannedCount());
        m.put("joinedToday", users.joinedSince(Instant.now().minus(Duration.ofDays(1))));
        m.put("totalMoney", users.totalMoney());
        m.put("uptimeSec", Duration.between(startedAt, Instant.now()).toSeconds());
        Runtime rt = Runtime.getRuntime();
        m.put("memUsedMb", (rt.totalMemory() - rt.freeMemory()) / 1_048_576);
        m.put("memMaxMb", rt.maxMemory() / 1_048_576);
        return m;
    }

    @GetMapping("/rooms")
    public Map<String, Object> rooms(HttpSession session) {
        admin(session);
        return Map.of("rooms", match.roomsInfo(), "queues", match.queuesInfo(), "deals", match.dealLog(),
                "now", System.currentTimeMillis());
    }

    /* ── 사용자 ── */

    @GetMapping("/users")
    public Map<String, Object> list(@RequestParam(defaultValue = "") String q,
                                    @RequestParam(defaultValue = "all") String filter,
                                    @RequestParam(defaultValue = "new") String sort,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    HttpSession session) {
        admin(session);
        var p = users.search(q, filter, sort, page, size);
        return Map.of("items", p.getContent().stream().map(this::row).toList(),
                "page", p.getNumber(), "pages", p.getTotalPages(), "total", p.getTotalElements());
    }

    @GetMapping("/users/{id}")
    public Map<String, Object> one(@PathVariable Long id, HttpSession session) {
        admin(session);
        return row(users.find(id).orElseThrow(() -> bad("없는 사용자입니다.")));
    }

    /** 이 사람의 최근 판 기록 */
    @GetMapping("/users/{id}/history")
    public Map<String, Object> history(@PathVariable Long id, HttpSession session) {
        admin(session);
        users.find(id).orElseThrow(() -> bad("없는 사용자입니다."));
        return records.history(id);
    }

    public record MoneyReq(Long money, Long delta) {}
    public record FlagReq(Boolean value) {}
    public record NickReq(String nickname) {}
    public record NoticeReq(String text) {}

    @PutMapping("/users/{id}/money")
    public Map<String, Object> money(@PathVariable Long id, @RequestBody MoneyReq r, HttpSession session) {
        admin(session);
        if (r.money() == null && r.delta() == null) throw bad("머니를 입력해 주세요.");
        if (match.isBusy(id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중이거나 매칭 중인 사람의 머니는 바꿀 수 없습니다.");
        User u = r.money() != null ? users.setMoney(id, r.money()) : users.adjustMoney(id, r.delta());
        sockets.pushMoney(id, u.money);
        return row(u);
    }

    @PutMapping("/users/{id}/nickname")
    public Map<String, Object> nickname(@PathVariable Long id, @RequestBody NickReq r, HttpSession session) {
        admin(session);
        if (match.isBusy(id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임 중이거나 매칭 중인 사람의 닉네임은 바꿀 수 없습니다.");
        return row(users.adminRename(id, r.nickname()));
    }

    @PostMapping("/users/{id}/reset-stats")
    public Map<String, Object> resetStats(@PathVariable Long id, HttpSession session) {
        admin(session);
        return row(users.resetStats(id));
    }

    @PostMapping("/users/{id}/reset-password")
    public Map<String, Object> resetPassword(@PathVariable Long id, HttpSession session) {
        User me = admin(session);
        if (me.id.equals(id)) throw bad("자기 비밀번호는 로비의 '비밀번호 변경'으로 바꿔 주세요.");
        return Map.of("password", users.resetPassword(id));
    }

    @PutMapping("/users/{id}/banned")
    public Map<String, Object> banned(@PathVariable Long id, @RequestBody FlagReq r, HttpSession session) {
        User me = admin(session);
        if (me.id.equals(id)) throw bad("자기 계정은 정지할 수 없습니다.");
        boolean on = Boolean.TRUE.equals(r.value());
        User u = users.setBanned(id, on);
        if (on) {
            // 대기열에서 빼고 연결을 끊는다. 하던 판은 AI가 이어서 둔다
            match.cancel(id);
            sockets.kickBanned(id);
        }
        return row(u);
    }

    @PutMapping("/users/{id}/dealer")
    public Map<String, Object> dealer(@PathVariable Long id, @RequestBody FlagReq r, HttpSession session) {
        admin(session);
        return row(users.setDealer(id, Boolean.TRUE.equals(r.value())));
    }

    @PutMapping("/users/{id}/admin")
    public Map<String, Object> makeAdmin(@PathVariable Long id, @RequestBody FlagReq r, HttpSession session) {
        User me = admin(session);
        if (me.id.equals(id)) throw bad("자기 관리자 권한은 여기서 바꿀 수 없습니다.");
        return row(users.setAdmin(id, Boolean.TRUE.equals(r.value())));
    }

    /* ── 공지 ── */

    @PostMapping("/notice")
    public Map<String, Object> notice(@RequestBody NoticeReq r, HttpSession session) {
        admin(session);
        String t = r.text() == null ? "" : r.text().strip();
        if (t.isEmpty() || t.length() > 300) throw bad("공지는 1~300자로 써 주세요.");
        return Map.of("sent", sockets.broadcastNotice(t));
    }

    private Map<String, Object> row(User u) {
        Map<String, Object> m = AuthController.dto(u);
        m.put("banned", u.banned);
        m.put("dealer", u.dealer);
        m.put("online", sockets.isOnline(u.id));
        m.put("busy", match.isBusy(u.id));
        m.put("createdAt", u.createdAt == null ? null : u.createdAt.toString());
        return m;
    }
}
