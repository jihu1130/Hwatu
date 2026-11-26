package com.hwatubang.user;

import com.hwatubang.game.GameType;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class UserService {
    public static final long START_MONEY = 1_000_000;
    public static final long REFILL_BELOW = 300_000;
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,20}");
    private static final List<String> AVATARS = List.of("😎", "🙂", "😺", "🐯", "🦊", "🐻", "🐼", "🐸", "🐵", "🐰", "🐨", "🦉");
    private static final SecureRandom RND = new SecureRandom();

    private final UserRepository repo;
    private final PasswordEncoder encoder;

    public UserService(UserRepository repo, PasswordEncoder encoder) {
        this.repo = repo;
        this.encoder = encoder;
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    private static String cleanNick(String nick) {
        String n = nick == null ? "" : nick.strip();
        if (n.isEmpty() || n.length() > 10) throw bad("닉네임은 1~10자로 정해 주세요.");
        return n;
    }

    @Transactional
    public User signup(String username, String password, String nickname) {
        if (username == null || !USERNAME.matcher(username).matches())
            throw bad("아이디는 영문, 숫자, 밑줄(_)로 3~20자입니다.");
        if (password == null || password.length() < 4 || password.length() > 64)
            throw bad("비밀번호는 4~64자입니다.");
        if (repo.existsByUsername(username)) throw bad("이미 쓰고 있는 아이디입니다.");
        return create(username, encoder.encode(password), cleanNick(nickname), false);
    }

    @Transactional
    public User guest() {
        String name;
        do {
            name = "guest_" + Integer.toString(RND.nextInt(36 * 36 * 36 * 36 * 36), 36);
        } while (repo.existsByUsername(name));
        byte[] pw = new byte[24];
        RND.nextBytes(pw);
        return create(name, encoder.encode(java.util.HexFormat.of().formatHex(pw)), "손님" + (1000 + RND.nextInt(9000)), true);
    }

    private User create(String username, String hash, String nick, boolean guest) {
        User u = new User();
        u.username = username;
        u.passwordHash = hash;
        u.nickname = nick;
        u.avatar = AVATARS.get(RND.nextInt(AVATARS.size()));
        u.money = START_MONEY;
        u.guest = guest;
        u.createdAt = Instant.now();
        return repo.save(u);
    }

    public User login(String username, String password) {
        User u = repo.findByUsername(username == null ? "" : username)
                .filter(x -> !x.guest && encoder.matches(password == null ? "" : password, x.passwordHash))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 맞지 않습니다."));
        if (u.banned) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "정지된 계정입니다.");
        return u;
    }

    @Transactional
    public void changePassword(Long id, String current, String next) {
        User u = repo.findById(id).orElseThrow();
        if (u.guest) throw bad("손님 계정은 비밀번호가 없습니다. 회원가입을 해 주세요.");
        if (!encoder.matches(current == null ? "" : current, u.passwordHash)) throw bad("지금 비밀번호가 맞지 않습니다.");
        if (next == null || next.length() < 4 || next.length() > 64) throw bad("비밀번호는 4~64자입니다.");
        u.passwordHash = encoder.encode(next);
    }

    /* ── 관리자 ── */

    private static final java.util.Set<String> FILTERS = java.util.Set.of("all", "member", "guest", "banned", "admin");
    private static final java.util.Map<String, String> SORTS = java.util.Map.of(
            "new", "id", "money", "money", "name", "nickname");

    /** 관리자 검색: 한 쪽에 size명씩 */
    public org.springframework.data.domain.Page<User> search(String q, String filter, String sort, int page, int size) {
        String f = FILTERS.contains(filter) ? filter : "all";
        String key = SORTS.getOrDefault(sort, "id");
        var dir = "name".equals(sort) ? org.springframework.data.domain.Sort.Direction.ASC : org.springframework.data.domain.Sort.Direction.DESC;
        var pr = org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(Math.max(size, 1), 100),
                org.springframework.data.domain.Sort.by(dir, key).and(org.springframework.data.domain.Sort.by("id").descending()));
        return repo.search(q == null ? "" : q.strip(), f, pr);
    }

    public long totalMoney() {
        return repo.totalMoney();
    }

    public long bannedCount() {
        return repo.countByBannedTrue();
    }

    public long joinedSince(Instant t) {
        return repo.countByCreatedAtAfter(t);
    }

    /** 머니를 더하거나 뺀다 (0 아래로는 내려가지 않음) */
    @Transactional
    public User adjustMoney(Long id, long delta) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        return setMoney(id, Math.max(0, u.money + delta));
    }

    @Transactional
    public User adminRename(Long id, String nickname) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        u.nickname = cleanNick(nickname);
        return u;
    }

    @Transactional
    public User resetStats(Long id) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        u.matgoW = u.matgoL = u.gostopW = u.gostopL = u.seotdaW = u.seotdaL = 0;
        return u;
    }

    /** 비밀번호를 임의로 새로 정해 돌려준다 (관리자가 잊어버린 회원에게 알려 줄 때) */
    @Transactional
    public String resetPassword(Long id) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        if (u.guest) throw bad("손님 계정은 비밀번호가 없습니다.");
        String pw = randomPassword();
        u.passwordHash = encoder.encode(pw);
        return pw;
    }

    public long memberCount() {
        return repo.countByGuestFalse();
    }

    public long totalCount() {
        return repo.count();
    }

    @Transactional
    public User setMoney(Long id, long money) {
        if (money < 0 || money > 1_000_000_000_000L) throw bad("머니는 0 ~ 1조 냥 사이로 정해 주세요.");
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        u.money = money;
        return u;
    }

    @Transactional
    public User setBanned(Long id, boolean banned) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        if (u.admin && banned) throw bad("관리자 계정은 정지할 수 없습니다.");
        u.banned = banned;
        return u;
    }

    @Transactional
    public User setDealer(Long id, boolean dealer) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        u.dealer = dealer;
        return u;
    }

    public boolean canDeal(Long id) {
        return id != null && repo.findById(id).map(u -> u.dealer && !u.banned).orElse(false);
    }

    @Transactional
    public User setAdmin(Long id, boolean admin) {
        User u = repo.findById(id).orElseThrow(() -> bad("없는 사용자입니다."));
        if (u.guest && admin) throw bad("손님 계정은 관리자로 만들 수 없습니다.");
        u.admin = admin;
        if (admin) u.banned = false;
        return u;
    }

    /**
     * 서버가 켜질 때 관리자 계정을 준비한다.
     * 없으면 만든다. password가 주어지면 그 비밀번호로 맞추고, 없으면 새로 만든 계정에만 임의 비밀번호를 정해 돌려준다.
     * @return 새로 정한 임의 비밀번호 (로그에 한 번 보여 주기 위함). 정하지 않았으면 null
     */
    @Transactional
    public String ensureAdmin(String username, String password) {
        if (username == null || !USERNAME.matcher(username).matches())
            throw new IllegalArgumentException("hwatu.admin.username 은 영문, 숫자, 밑줄(_)로 3~20자여야 합니다: " + username);
        boolean given = password != null && !password.isBlank();
        if (given && (password.length() < 4 || password.length() > 64))
            throw new IllegalArgumentException("hwatu.admin.password 는 4~64자여야 합니다.");
        User u = repo.findByUsername(username).orElse(null);
        String generated = null;
        if (u == null) {
            String pw = given ? password : (generated = randomPassword());
            u = create(username, encoder.encode(pw), "관리자", false);
        } else if (given && !encoder.matches(password, u.passwordHash)) {
            u.passwordHash = encoder.encode(password);
        }
        u.admin = true;
        u.banned = false;
        u.guest = false;
        return generated;
    }

    private static String randomPassword() {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 16; i++) b.append(abc.charAt(RND.nextInt(abc.length())));
        return b.toString();
    }

    public Optional<User> find(Long id) {
        return id == null ? Optional.empty() : repo.findById(id);
    }

    @Transactional
    public void addMoney(Long id, long delta) {
        if (delta != 0) repo.addMoney(id, delta);
    }

    @Transactional
    public void record(Long id, GameType type, boolean win) {
        int w = win ? 1 : 0, l = win ? 0 : 1;
        switch (type) {
            case MATGO -> repo.recordMatgo(id, w, l);
            case GOSTOP -> repo.recordGostop(id, w, l);
            case SEOTDA -> repo.recordSeotda(id, w, l);
        }
    }

    @Transactional
    public User refill(Long id) {
        User u = repo.findById(id).orElseThrow();
        if (u.money >= REFILL_BELOW) throw bad("머니가 30만 냥 미만일 때만 충전할 수 있습니다.");
        u.money = START_MONEY;
        return u;
    }

    @Transactional
    public User rename(Long id, String nickname) {
        User u = repo.findById(id).orElseThrow();
        u.nickname = cleanNick(nickname);
        return u;
    }

    public List<User> ranking() {
        return repo.findTop10ByAdminFalseAndBannedFalseOrderByMoneyDesc();
    }
}
