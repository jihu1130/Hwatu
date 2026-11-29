package com.hwatubang.social.service;

import com.hwatubang.achv.service.AchievementService;
import com.hwatubang.social.entity.Friendship;
import com.hwatubang.social.repository.FriendshipRepository;
import com.hwatubang.user.entity.User;
import com.hwatubang.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 프로필 꾸미기(아바타 · 테두리 · 소개)와 친구 */
@Service
public class SocialService {
    /** 누구나 고를 수 있는 아바타 */
    public static final List<String> FREE_AVATARS = List.of(
            "😎", "🙂", "😀", "😄", "🤠", "🤓", "😇", "🐳", "🤖", "👻",
            "😺", "🐯", "🦊", "🐻", "🐼", "🐸", "🐵", "🐰", "🐨", "🦉",
            "🐶", "🦁", "🐮", "🐷", "🐔", "🐧", "🐙", "🦄", "🐝", "🌸", "🍀", "⭐");

    /** 업적을 얻으면 열리는 아바타 (업적 코드 → 아바타) */
    public static final Map<String, String> SPECIAL_AVATARS = new LinkedHashMap<>();

    static {
        SPECIAL_AVATARS.put("first_win", "🎉");
        SPECIAL_AVATARS.put("go3", "🔥");
        SPECIAL_AVATARS.put("ogwang", "🌕");
        SPECIAL_AVATARS.put("samppeok", "💥");
        SPECIAL_AVATARS.put("chongtong", "🎴");
        SPECIAL_AVATARS.put("gwang38", "👑");
        SPECIAL_AVATARS.put("ttaengjabi", "🗡️");
        SPECIAL_AVATARS.put("amhaeng", "🕵️");
        SPECIAL_AVATARS.put("jackpot", "💰");
        SPECIAL_AVATARS.put("rich", "💎");
        SPECIAL_AVATARS.put("win100", "🐉");
        SPECIAL_AVATARS.put("friend", "🤝");
    }

    /** 아바타 테두리: 코드 → [이름, 여는 업적(null이면 누구나)] */
    public static final Map<String, String[]> FRAMES = new LinkedHashMap<>();

    static {
        FRAMES.put("none", new String[]{"없음", null});
        FRAMES.put("jade", new String[]{"옥색", null});
        FRAMES.put("rose", new String[]{"분홍", null});
        FRAMES.put("sky", new String[]{"하늘", null});
        FRAMES.put("gold", new String[]{"금테", "win10"});
        FRAMES.put("fire", new String[]{"불꽃", "go3"});
        FRAMES.put("royal", new String[]{"보라", "win100"});
        FRAMES.put("rainbow", new String[]{"무지개", "rich"});
    }

    public static final int BIO_MAX = 30;
    public static final int MAX_FRIENDS = 100;

    private final UserRepository users;
    private final FriendshipRepository friends;
    private final AchievementService achv;

    public SocialService(UserRepository users, FriendshipRepository friends, AchievementService achv) {
        this.users = users;
        this.friends = friends;
        this.achv = achv;
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    /* ── 프로필 꾸미기 ── */

    /** 꾸미기 창: 고를 수 있는 아바타 · 테두리 (잠긴 것은 어떤 업적이 필요한지) */
    public Map<String, Object> options(User u) {
        Set<String> got = achv.earned(u.id);
        List<Map<String, Object>> avatars = new ArrayList<>();
        for (String a : FREE_AVATARS) avatars.add(Map.of("v", a, "open", true));
        SPECIAL_AVATARS.forEach((code, a) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("v", a);
            m.put("open", got.contains(code));
            m.put("need", AchievementService.def(code).name());
            avatars.add(m);
        });
        List<Map<String, Object>> frames = new ArrayList<>();
        FRAMES.forEach((code, f) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("v", code);
            m.put("name", f[0]);
            m.put("open", f[1] == null || got.contains(f[1]));
            m.put("need", f[1] == null ? null : AchievementService.def(f[1]).name());
            frames.add(m);
        });
        return Map.of("avatars", avatars, "frames", frames, "bioMax", BIO_MAX);
    }

    @Transactional
    public User updateProfile(Long id, String avatar, String frame, String bio) {
        User u = users.findById(id).orElseThrow();
        Set<String> got = achv.earned(id);
        if (avatar != null) {
            boolean ok = FREE_AVATARS.contains(avatar) || SPECIAL_AVATARS.entrySet().stream()
                    .anyMatch(e -> e.getValue().equals(avatar) && got.contains(e.getKey()));
            if (!ok) throw bad("고를 수 없는 아바타입니다.");
            u.avatar = avatar;
        }
        if (frame != null) {
            String[] f = FRAMES.get(frame);
            if (f == null || (f[1] != null && !got.contains(f[1]))) throw bad("아직 열리지 않은 테두리입니다.");
            u.frame = "none".equals(frame) ? null : frame;
        }
        if (bio != null) {
            String b = bio.replaceAll("[\\p{Cc}\\p{Cf}&&[^\\u200D]]", " ").replaceAll("\\s+", " ").strip();
            if (b.codePointCount(0, b.length()) > BIO_MAX) throw bad("소개는 " + BIO_MAX + "자까지 쓸 수 있습니다.");
            u.bio = b.isEmpty() ? null : b;
        }
        return u;
    }

    /* ── 친구 ── */

    public boolean areFriends(Long a, Long b) {
        return a != null && b != null && friends.between(a, b).map(f -> f.accepted).orElse(false);
    }

    /** 친구 사이 상태: friend · sent(내가 보냄) · received(받음) · none */
    public String relation(Long me, Long other) {
        return friends.between(me, other).map(f -> f.accepted ? "friend" : me.equals(f.requesterId) ? "sent" : "received").orElse("none");
    }

    public record Lists(List<Long> friends, List<Long> incoming, List<Long> outgoing) {}

    public Lists lists(Long me) {
        List<Long> fr = new ArrayList<>(), in = new ArrayList<>(), out = new ArrayList<>();
        for (Friendship f : friends.involving(me)) {
            if (f.accepted) fr.add(f.other(me));
            else if (me.equals(f.addresseeId)) in.add(f.requesterId);
            else out.add(f.addresseeId);
        }
        return new Lists(fr, in, out);
    }

    /**
     * 친구 요청. 상대가 이미 나에게 요청했으면 바로 친구가 된다.
     * @return true: 바로 친구가 됨, false: 요청만 보냄
     */
    @Transactional
    public boolean request(Long me, Long other) {
        if (other == null || me.equals(other)) throw bad("자기 자신에게는 친구 요청을 보낼 수 없습니다.");
        User o = users.findById(other).orElseThrow(() -> bad("없는 사용자입니다."));
        if (o.banned) throw bad("친구 요청을 보낼 수 없는 계정입니다.");
        var cur = friends.between(me, other);
        if (cur.isPresent()) {
            Friendship f = cur.get();
            if (f.accepted) throw bad("이미 친구입니다.");
            if (me.equals(f.requesterId)) throw bad("이미 친구 요청을 보냈습니다.");
            f.accepted = true;
            return true;
        }
        if (lists(me).friends().size() >= MAX_FRIENDS) throw bad("친구는 " + MAX_FRIENDS + "명까지 둘 수 있습니다.");
        Friendship f = new Friendship();
        f.requesterId = me;
        f.addresseeId = other;
        f.createdAt = Instant.now();
        try {
            friends.saveAndFlush(f);
        } catch (DataIntegrityViolationException e) {
            throw bad("이미 친구 요청을 보냈습니다.");
        }
        return false;
    }

    @Transactional
    public void accept(Long me, Long other) {
        Friendship f = friends.between(me, other).orElseThrow(() -> bad("받은 친구 요청이 없습니다."));
        if (f.accepted) return;
        if (!me.equals(f.addresseeId)) throw bad("받은 친구 요청이 없습니다.");
        f.accepted = true;
    }

    /** 친구 끊기 · 요청 거절 · 보낸 요청 취소 */
    @Transactional
    public void remove(Long me, Long other) {
        friends.between(me, other).ifPresent(friends::delete);
    }

    public List<User> search(Long me, String q) {
        String s = q == null ? "" : q.strip();
        if (s.isEmpty()) return List.of();
        return users.searchByNickname(s, org.springframework.data.domain.PageRequest.of(0, 10)).stream()
                .filter(u -> !u.id.equals(me) && !u.banned).toList();
    }

    public Map<Long, User> usersById(List<Long> ids) {
        Map<Long, User> m = new HashMap<>();
        users.findAllById(ids).forEach(u -> m.put(u.id, u));
        return m;
    }
}
