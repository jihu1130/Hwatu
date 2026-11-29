package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 블랙잭: 저마다 딜러와 겨룬다. 6벌, 딜러는 17 이상이면 멈춘다(소프트 17 포함), 블랙잭 1.5배,
 * 첫 두 장에서 더블, 같은 값 두 장은 한 번 스플릿(A는 한 장씩만), 딜러가 A면 보험(2배).
 */
public class BlackjackRoom extends TableRoom {
    private static final long BET_MS = 20_000, PLAY_MS = 20_000, INS_MS = 10_000;
    private static final int DECKS = 6;

    static final class Hand {
        final List<TCard> cards = new ArrayList<>();
        long bet;
        boolean split, done;
        String result;

        int total() {
            return value(cards);
        }

        boolean natural() {
            return !split && cards.size() == 2 && total() == 21;
        }
    }

    private static final class Seat {
        final List<Hand> hands = new ArrayList<>();
        long insurance, before;
        int active = -1;
        boolean decided;
    }

    private List<TCard> shoe = new ArrayList<>();
    private final List<TCard> dealer = new ArrayList<>();
    private final Map<Player, Seat> seats = new ConcurrentHashMap<>();
    private boolean reveal;
    private Player turnP;

    public BlackjackRoom(long stake, List<Player> players, RoomHost host, String aiLevel) {
        super(GameType.BLACKJACK, stake, players, host, aiLevel);
    }

    /* ---------- 규칙 ---------- */

    /** A는 넘치지 않으면 11 */
    static int value(List<TCard> cs) {
        int v = cs.stream().mapToInt(TCard::bj).sum();
        return soft(cs) ? v + 10 : v;
    }

    /** A 하나를 11로 세고 있나 */
    static boolean soft(List<TCard> cs) {
        return cs.stream().anyMatch(c -> c.rank() == 1) && cs.stream().mapToInt(TCard::bj).sum() <= 11;
    }

    /** 돌려줄 돈 (건 돈 포함). 0이면 잃음 */
    static long payout(Hand h, List<TCard> dealer) {
        int d = value(dealer), v = h.total();
        boolean dn = dealer.size() == 2 && d == 21;
        if (v > 21) return 0;
        if (h.natural()) return dn ? h.bet : h.bet + h.bet * 3 / 2;
        if (dn) return 0;
        if (d > 21 || v > d) return h.bet * 2;
        return v == d ? h.bet : 0;
    }

    private TCard draw() {
        return shoe.remove(shoe.size() - 1);
    }

    /* ---------- 진행 ---------- */

    @Override
    protected void round() throws InterruptedException {
        over = false;
        reveal = false;
        turnP = null;
        dealer.clear();
        seats.clear();
        if (shoe.size() < 52 * DECKS / 4) shoe = TCard.shoe(DECKS);
        for (Player p : players) {
            Seat s = new Seat();
            s.before = p.money;
            seats.put(p, s);
        }
        say("베팅하세요");
        for (Player p : players) if (p.ai) placeBet(p, stake * (1 + Deck.RND.nextInt(5)));
        broadcastState();
        askAll(players, "bjbet", p -> Map.of("amounts", amounts(p)), BET_MS, (p, r) -> {
            noted(p, r);
            long bet = r == null ? 0 : validBet(r.path("amount").asLong(0), p.money);
            if (bet > 0) placeBet(p, bet);
            seats.get(p).decided = true;
            broadcastState();
        });
        List<Player> in = players.stream().filter(p -> !seats.get(p).hands.isEmpty()).toList();
        if (in.isEmpty()) {
            over = true;
            say("건 사람이 없어 이번 판은 쉽니다");
            broadcastState();
            return;
        }
        say("카드를 돌립니다");
        for (int k = 0; k < 2; k++) {
            for (Player p : in) {
                seats.get(p).hands.get(0).cards.add(draw());
                broadcastState();
                pause(180);
            }
            dealer.add(draw());
            broadcastState();
            pause(180);
        }
        boolean dealerBj = value(dealer) == 21;
        if (dealer.get(0).rank() == 1) insurance(in);
        if (!dealerBj) for (Player p : in) playSeat(p);
        turnP = null;
        reveal = true;
        say(dealerBj ? "딜러 블랙잭!" : "딜러가 패를 엽니다");
        broadcastState();
        pause(900);
        boolean need = !dealerBj && in.stream().flatMap(p -> seats.get(p).hands.stream())
                .anyMatch(h -> h.total() <= 21 && !h.natural());
        while (need && value(dealer) < 17) {
            dealer.add(draw());
            say("딜러 " + value(dealer));
            broadcastState();
            pause(800);
        }
        finish(in, dealerBj);
    }

    private List<Long> amounts(Player p) {
        return List.of(1L, 2L, 3L, 5L, 10L).stream().map(u -> u * stake).filter(a -> a <= p.money).toList();
    }

    private void placeBet(Player p, long bet) {
        Hand h = new Hand();
        h.bet = bet;
        p.money -= bet;
        Seat s = seats.get(p);
        s.hands.add(h);
        s.decided = true;
    }

    private void insurance(List<Player> in) throws InterruptedException {
        List<Player> can = in.stream().filter(p -> !p.ai && p.money >= seats.get(p).hands.get(0).bet / 2).toList();
        if (can.isEmpty()) return;
        say("딜러가 A입니다 · 보험을 들 수 있습니다");
        broadcastState();
        askAll(can, "insure", p -> Map.of("cost", seats.get(p).hands.get(0).bet / 2), INS_MS, (p, r) -> {
            if (noted(p, r) == null || !r.path("yes").asBoolean(false)) return;
            long cost = seats.get(p).hands.get(0).bet / 2;
            p.money -= cost;
            seats.get(p).insurance = cost;
            broadcastState();
        });
    }

    private void playSeat(Player p) throws InterruptedException {
        Seat s = seats.get(p);
        turnP = p;
        for (int i = 0; i < s.hands.size(); i++) {
            Hand h = s.hands.get(i);
            s.active = i;
            if (h.cards.size() == 1) h.cards.add(draw());
            while (!h.done && h.total() < 21) {
                List<String> opts = options(p, s, h);
                say(p.ai ? p.name + " 님 생각 중…" : p.name + " 님 차례");
                broadcastState();
                switch (decide(p, h, opts)) {
                    case "hit" -> h.cards.add(draw());
                    case "double" -> {
                        p.money -= h.bet;
                        h.bet *= 2;
                        h.cards.add(draw());
                        h.done = true;
                    }
                    case "split" -> split(p, s, h);
                    default -> h.done = true;
                }
                broadcastState();
                pause(350);
            }
            h.done = true;
            boolean bust = h.total() > 21;
            if (bust) say(p.name + " 님 버스트!");
            broadcastState();
            pause(bust ? 900 : 250);
        }
        s.active = -1;
    }

    private void split(Player p, Seat s, Hand h) {
        Hand b = new Hand();
        b.bet = h.bet;
        p.money -= h.bet;
        b.cards.add(h.cards.remove(1));
        h.split = b.split = true;
        h.cards.add(draw());
        s.hands.add(b);
        // A를 나누면 한 장씩만 받는다
        if (b.cards.get(0).rank() == 1) {
            b.cards.add(draw());
            h.done = b.done = true;
        }
    }

    private static List<String> options(Player p, Seat s, Hand h) {
        List<String> o = new ArrayList<>(List.of("hit", "stand"));
        if (h.cards.size() == 2 && p.money >= h.bet) {
            o.add("double");
            if (s.hands.size() == 1 && h.cards.get(0).bj() == h.cards.get(1).bj()) o.add("split");
        }
        return o;
    }

    private String decide(Player p, Hand h, List<String> opts) throws InterruptedException {
        if (p.ai) {
            pause((long) Deck.rand(450, 850));
            return aiMove(p, h, opts);
        }
        JsonNode r = noted(p, ask(p, "bj", Map.of("opts", opts, "bet", h.bet, "total", h.total()), PLAY_MS));
        String a = r == null ? "" : r.path("act").asText();
        return opts.contains(a) ? a : "stand";
    }

    /** 기본 전략을 간단히 줄인 것. 실력이 낮으면 가끔 아무렇게나 둔다. 딜러의 보이는 한 장만 본다 */
    private String aiMove(Player p, Hand h, List<String> opts) {
        double miss = "초보".equals(p.level) ? 0.25 : "고수".equals(p.level) ? 0 : 0.08;
        if (Deck.RND.nextDouble() < miss) return h.total() < 17 && Deck.RND.nextBoolean() ? "hit" : "stand";
        int up = dealer.get(0).rank() == 1 ? 11 : dealer.get(0).bj();
        int v = h.total();
        if (opts.contains("split")) {
            int c = h.cards.get(0).bj();
            if (c == 1 || c == 8 || ((c == 2 || c == 3 || c == 7) && up <= 7) || (c == 6 && up <= 6) || (c == 9 && up <= 9 && up != 7))
                return "split";
        }
        if (soft(h.cards)) {
            if (opts.contains("double") && v >= 15 && v <= 18 && up >= 4 && up <= 6) return "double";
            return v >= 19 || (v == 18 && up <= 8) ? "stand" : "hit";
        }
        if (opts.contains("double") && ((v == 11 && up <= 10) || (v == 10 && up <= 9) || (v == 9 && up >= 3 && up <= 6))) return "double";
        if (v >= 17) return "stand";
        if (v >= 13) return up <= 6 ? "stand" : "hit";
        return v == 12 && up >= 4 && up <= 6 ? "stand" : "hit";
    }

    private void finish(List<Player> in, boolean dealerBj) {
        over = true;
        int d = value(dealer);
        String dn = dealerBj ? "블랙잭" : d > 21 ? "버스트" : String.valueOf(d);
        for (Player p : in) {
            Seat s = seats.get(p);
            Set<String> feats = new HashSet<>();
            List<String> notes = new ArrayList<>();
            for (Hand h : s.hands) {
                long back = payout(h, dealer);
                p.money += back;
                h.result = h.total() > 21 ? "버스트" : back > h.bet ? (h.natural() ? "블랙잭" : "승") : back == h.bet ? "무승부" : "패";
                if (h.natural() && back > h.bet) feats.add("blackjack");
                notes.add(h.natural() ? "블랙잭" : h.total() > 21 ? "버스트" : String.valueOf(h.total()));
            }
            if (s.insurance > 0 && dealerBj) p.money += s.insurance * 3;
            settle(p, s.before, String.join(" · ", notes) + " 대 딜러 " + dn
                    + (s.insurance > 0 ? dealerBj ? " · 보험 적중" : " · 보험 실패" : ""), feats);
        }
        say("딜러 " + dn + " · 5초 뒤 다음 판");
        broadcastState();
    }

    /* ---------- 보이는 상태 ---------- */

    @Override
    protected Map<String, Object> view(Player me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("game", type.code);
        v.put("stake", stake);
        v.put("over", over);
        v.put("turn", turnP == null ? -1 : turnP.seat);
        v.put("msg", msg);
        v.put("mySeat", me == null ? 0 : me.seat);
        v.put("spectator", me == null);
        v.put("watchers", watchers());
        // 딜러의 두 번째 장은 열기 전까지 아무에게도 보내지 않는다
        List<TCard> d = List.copyOf(dealer);
        List<TCard> open = reveal ? d : d.subList(0, Math.min(1, d.size()));
        List<Integer> ids = new ArrayList<>(TCard.ids(open));
        while (ids.size() < d.size()) ids.add(-1);
        v.put("dealer", ids);
        v.put("dealerBust", value(open) > 21);
        v.put("dealerTotal", open.isEmpty() ? null : value(open));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            Map<String, Object> m = p.brief();
            Seat s = seats.get(p);
            List<Map<String, Object>> hs = new ArrayList<>();
            if (s != null) for (Hand h : List.copyOf(s.hands)) {
                Map<String, Object> x = new LinkedHashMap<>();
                List<TCard> cs = List.copyOf(h.cards);
                x.put("cards", TCard.ids(cs));
                x.put("total", cs.isEmpty() ? null : value(cs));
                x.put("natural", !h.split && cs.size() == 2 && value(cs) == 21);
                x.put("bust", !cs.isEmpty() && value(cs) > 21);
                x.put("bet", h.bet);
                x.put("result", h.result);
                x.put("active", p == turnP && hs.size() == s.active);
                hs.add(x);
            }
            m.put("hands", hs);
            m.put("decided", s != null && s.decided);
            m.put("insurance", s == null ? 0 : s.insurance);
            m.put("delta", over && s != null && !hs.isEmpty() ? p.money - s.before : null);
            out.add(m);
        }
        v.put("seats", out);
        return v;
    }
}
