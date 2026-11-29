package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;
import com.hwatubang.user.entity.User;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/** 자리 하나. 사람(userId 있음) 또는 AI. */
public class Player {
    public final Long userId;
    public final String name;
    public final String avatar;
    public final String level;
    public final boolean ai;
    public final int winRate;

    public long money;
    /** DB에 마지막으로 반영한 머니 */
    public long savedMoney;
    public int seat;
    /** 사람: 이 게임 종류의 지금까지 승·패 (자리에 승률로 보여 준다) */
    public int statW, statL;

    public volatile Conn conn;
    public volatile boolean left;
    public volatile long goneSince;
    /** 이번 판이 시작될 때 연결이 끊겨 있었나 (한 판 내내 비우면 방에서 뺀다) */
    public boolean awayAtStart;
    public final BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
    /** 최근 채팅 시각 (도배 막기) */
    public final java.util.ArrayDeque<Long> chatTimes = new java.util.ArrayDeque<>();

    // 고스톱
    public List<Card> hand = new ArrayList<>();
    public List<Card> captured = new ArrayList<>();
    public int goCount, lastGo, shakes, bombs, ppeok;
    public Set<Integer> shook = new HashSet<>();
    /** 국진을 쌍피로 쓸지 (true 쌍피, false 열끗, null 아직 안 정함 = 유리한 쪽) */
    public Boolean gukPi;

    // 섯다
    public List<Card> cards = new ArrayList<>();
    public boolean folded, sitout, allin, won;
    public String lastAct = "";
    public SeotdaHand ev;
    public double eff;

    public Player(Long userId, String name, String avatar, String level, boolean ai, int winRate, long money) {
        this.userId = userId;
        this.name = name;
        this.avatar = avatar;
        this.level = level;
        this.ai = ai;
        this.winRate = winRate;
        this.money = money;
        this.savedMoney = money;
    }

    /** 칭호 (예: 👑 38광땡). 없으면 null */
    public String title;
    /** 아바타 테두리 */
    public String frame;

    public static Player human(User u, Conn c) {
        Player p = new Player(u.id, u.nickname, u.avatar, null, false, 0, u.money);
        p.conn = c;
        var t = com.hwatubang.achv.service.AchievementService.def(u.title);
        p.title = t == null ? null : t.icon() + " " + t.name();
        p.frame = u.frame;
        return p;
    }

    public boolean online() {
        Conn c = conn;
        return !ai && !left && c != null && c.isOpen();
    }

    public void resetGoStop() {
        hand = new ArrayList<>();
        captured = new ArrayList<>();
        goCount = lastGo = shakes = bombs = ppeok = 0;
        shook = new HashSet<>();
        gukPi = null;
    }

    public Map<String, Object> brief() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("avatar", avatar);
        m.put("ai", ai);
        m.put("level", level);
        m.put("money", money);
        if (ai) m.put("winRate", winRate);
        else {
            int g = statW + statL;
            m.put("games", g);
            m.put("winRate", g == 0 ? null : Math.round(statW * 100f / g));
        }
        m.put("online", ai || online());
        m.put("left", left);
        m.put("title", title);
        m.put("frame", frame);
        if (!ai) m.put("uid", userId);
        return m;
    }
}
