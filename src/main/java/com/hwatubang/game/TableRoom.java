package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 트럼프 존(블랙잭 · 바카라 · 홀덤)의 공통 흐름: 사람이 남아 있는 동안 판을 계속 돌린다 */
public abstract class TableRoom extends Room {
    /** 이만큼 연달아 아무 입력이 없으면 방에서 뺀다 */
    private static final int IDLE_ROUNDS = 3;
    /** 베팅 한 칸 최대: 판돈의 배수 */
    static final int MAX_UNITS = 10;

    private final String aiLevel;
    private final Map<Player, Integer> idle = new HashMap<>();
    private final Set<Player> answered = new HashSet<>(), missed = new HashSet<>();
    protected volatile boolean over;

    protected TableRoom(GameType type, long stake, List<Player> players, RoomHost host, String aiLevel) {
        super(type, stake, players, host);
        this.aiLevel = aiLevel;
    }

    protected abstract void round() throws InterruptedException;

    /** 다음 판까지 쉬는 시간(초) */
    protected int rest() {
        return 5;
    }

    @Override
    protected void play() throws InterruptedException {
        pause(1800);
        while (prepareRound()) {
            markRoundStart();
            answered.clear();
            missed.clear();
            round();
            if (!dropAway()) return;
            kickIdle();
            for (int s = 0; s < rest(); s++) {
                if (!anyHumanPresent()) return;
                pause(1000);
            }
        }
    }

    /** 자리 정리: 나간 사람 · 머니가 모자란 사람을 AI로 바꾼다. 사람이 없으면 false */
    private boolean prepareRound() {
        List<String> swaps = new ArrayList<>();
        Set<String> used = players.stream().map(p -> p.name).collect(Collectors.toCollection(HashSet::new));
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            if (!p.ai && !p.left && p.money < stake) kick(p, "머니가 판돈보다 적어서 로비로 돌아갑니다.");
            if (p.ai ? p.money >= stake * 20 : !p.left) continue;
            Player ai = AiFactory.make(stake, used, aiLevel);
            ai.seat = i;
            players.set(i, ai);
            idle.remove(p);
            swaps.add(swapText(p, ai));
        }
        tellSwaps(swaps);
        return anyHumanPresent();
    }

    private void kick(Player p, String why) {
        send(p, Map.of("t", "kicked", "text", why));
        p.left = true;
        host.detach(p, this);
    }

    private void kickIdle() {
        for (Player p : List.copyOf(players)) {
            if (p.ai || p.left) continue;
            if (answered.contains(p)) idle.remove(p);
            else if (missed.contains(p) && idle.merge(p, 1, Integer::sum) >= IDLE_ROUNDS)
                kick(p, IDLE_ROUNDS + "판 동안 입력이 없어서 로비로 돌아갑니다.");
        }
    }

    /** 사람의 답을 받았는지 적어 둔다 (null은 시간 초과) */
    protected JsonNode noted(Player p, JsonNode r) {
        (r != null ? answered : missed).add(p);
        return r;
    }

    /** 판돈의 배수이고 한 칸 한도와 가진 머니 안이면 그 금액, 아니면 0 */
    protected long validBet(long amount, long money) {
        return amount >= stake && amount <= stake * MAX_UNITS && amount % stake == 0 && amount <= money ? amount : 0;
    }

    /** 판이 끝난 사람의 머니를 저장한다. 본전이면 바뀐 것이 없으므로 승패로 치지 않는다 */
    protected void settle(Player p, long before, String note, Set<String> feats) {
        if (!p.ai && p.money != before) host.persist(p, this, p.money > before, note, feats);
    }

    protected static String fmt(long v) {
        return NumberFormat.getIntegerInstance(Locale.KOREA).format(v);
    }
}
