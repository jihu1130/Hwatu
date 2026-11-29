package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.text.NumberFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 섯다: 한 장 받고 1차 베팅, 두 번째 장 받고 2차 베팅. 방은 사람이 남아 있는 동안 판을 계속 돌린다. */
public class SeotdaRoom extends Room {
    private static final long BET_MS = 20_000;
    /** 패 지정 권한이 있는 사람이 패를 고르는 시간. 지나면 무작위 */
    private static final long DEAL_MS = 25_000;
    private static final Map<String, String> LABEL = Map.of("die", "다이", "check", "체크", "call", "콜", "bbing", "삥",
            "ddadang", "따당", "quarter", "쿼터", "half", "하프");

    private final long ante;
    private long pot;
    private int dealer;
    private List<Player> inHand = new ArrayList<>();
    private List<Card> deck = new ArrayList<>();
    private boolean reveal, over;
    private Player turnP;
    private final Map<Player, Long> roundStart = new HashMap<>();
    /** 이번 판에 건 돈 (재경기까지 이어서 센다). 합은 늘 pot과 같다 */
    private final Map<Player, Long> paid = new HashMap<>();
    /** 무승부 재경기에 들지 못한 사람의 패 이름 (기록용) */
    private final Map<Player, String> outHand = new HashMap<>();

    /** 나간 사람 자리를 채울 AI 실력 (null이면 섞어서) */
    private final String aiLevel;

    public SeotdaRoom(long stake, List<Player> players, RoomHost host, String aiLevel) {
        super(GameType.SEOTDA, stake, players, host);
        this.aiLevel = aiLevel;
        this.ante = stake;
        this.dealer = Deck.RND.nextInt(players.size());
    }

    private static List<Integer> cardIds(Player p) {
        return p.cards.stream().map(Card::id).toList();
    }

    private static String fmt(long v) {
        return NumberFormat.getIntegerInstance(Locale.KOREA).format(v);
    }

    @Override
    protected void play() throws InterruptedException {
        pause(1500);
        while (prepareRound()) {
            markRoundStart();
            round(null);
            if (!dropAway()) return;
            for (int s = 5; s > 0; s--) {
                if (!anyHumanPresent()) return;
                pause(1000);
            }
        }
    }

    /** 자리 정리: 나간 사람·돈 없는 사람을 AI로 바꾼다. 사람이 없으면 false */
    private boolean prepareRound() {
        Set<String> used = players.stream().map(p -> p.name).collect(Collectors.toCollection(HashSet::new));
        List<String> swaps = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            boolean replace = false;
            if (p.ai && p.money < ante * 20) replace = true;
            if (!p.ai && !p.left && p.money < ante) {
                send(p, Map.of("t", "kicked", "text", "머니가 기본 판돈보다 적어서 로비로 돌아갑니다."));
                p.left = true;
                host.detach(p, this);
            }
            if (!p.ai && p.left) replace = true;
            if (replace) {
                Player ai = AiFactory.make(stake, used, aiLevel);
                ai.seat = i;
                players.set(i, ai);
                swaps.add(swapText(p, ai));
            }
        }
        tellSwaps(swaps);
        return anyHumanPresent();
    }

    private List<Player> order() {
        int n = players.size();
        List<Player> r = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            Player p = players.get((dealer + k) % n);
            if (inHand.contains(p)) r.add(p);
        }
        return r;
    }

    private List<Player> live() {
        return order().stream().filter(p -> !p.folded).toList();
    }

    private void round(List<Player> carry) throws InterruptedException {
        over = false;
        if (carry == null) {
            pot = 0;
            paid.clear();
            outHand.clear();
            inHand = new ArrayList<>(players);
            roundStart.clear();
            for (Player p : inHand) {
                roundStart.put(p, p.money);
                p.money -= ante;
                pot += ante;
                paid.put(p, ante);
            }
        } else {
            inHand = new ArrayList<>(carry);
        }
        for (Player p : players) {
            p.cards = new ArrayList<>();
            p.folded = !inHand.contains(p);
            p.sitout = !inHand.contains(p);
            p.allin = p.money <= 0;
            p.lastAct = "";
            p.ev = null;
            p.won = false;
            p.eff = 0;
        }
        reveal = false;
        turnP = null;
        say(carry != null ? "재경기! 판돈을 그대로 두고 다시 돌립니다" : "기본 판돈 " + fmt(ante) + "냥씩 걸고 패를 돌립니다");
        broadcastState();
        Map<Player, List<Card>> plan = planDeal();
        pause(700);
        for (Player p : order()) {
            p.cards.add(plan.get(p).get(0));
            broadcastState();
            pause(200);
        }
        say("첫 번째 베팅");
        betting(1);
        if (live().size() > 1) {
            for (Player p : live()) {
                p.cards.add(plan.get(p).get(1));
                broadcastState();
                pause(200);
            }
            say("두 번째 베팅");
            betting(2);
        }
        showdown();
    }

    /**
     * 이번 판에 자리마다 줄 두 장을 정한다.
     * 패 지정 권한이 있는 사람이 방에 있으면 그 사람에게 고르게 하고, 고르지 않은 칸은 남은 패에서 무작위로 채운다.
     * DEAL_MS 안에 고르지 않으면 모두 무작위.
     */
    private Map<Player, List<Card>> planDeal() throws InterruptedException {
        deck = Deck.shuffled(Deck.SEOTDA);
        List<Player> seats = order();
        Map<Player, List<Card>> plan = new LinkedHashMap<>();
        seats.forEach(p -> plan.put(p, new ArrayList<>()));

        Player chooser = null;
        for (Player p : seats) {
            if (!p.ai && !p.left && p.online() && host.canDeal(p.userId)) {
                chooser = p;
                break;
            }
        }
        if (chooser != null) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("seats", seats.stream().map(p -> {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("seat", p.seat);
                s.put("name", p.name);
                s.put("avatar", p.avatar);
                s.put("ai", p.ai);
                return s;
            }).toList());
            d.put("cards", Deck.SEOTDA.stream().map(Card::id).toList());
            JsonNode r = ask(chooser, "deal", d, DEAL_MS);
            if (r != null && r.path("assign").isObject()) {
                Set<Integer> valid = Deck.SEOTDA.stream().map(Card::id).collect(Collectors.toSet());
                Set<Integer> used = new HashSet<>();
                List<Map<String, Object>> logSeats = new ArrayList<>();
                for (Player p : seats) {
                    JsonNode arr = r.path("assign").path(String.valueOf(p.seat));
                    List<Integer> picked = new ArrayList<>();
                    if (arr.isArray()) {
                        for (JsonNode x : arr) {
                            int id = x.asInt(-1);
                            if (picked.size() < 2 && valid.contains(id) && used.add(id)) picked.add(id);
                        }
                    }
                    for (int id : picked) {
                        Card c = Deck.CARDS.get(id);
                        plan.get(p).add(c);
                        deck.remove(c);
                    }
                    if (!picked.isEmpty()) logSeats.add(Map.of("name", p.name, "ai", p.ai, "cards", picked));
                }
                if (!logSeats.isEmpty()) host.logDeal(this, chooser, logSeats);
            }
        }
        // 고르지 않은 칸은 남은 패에서 무작위로
        for (Player p : seats) {
            List<Card> cs = plan.get(p);
            while (cs.size() < 2) cs.add(deck.remove(0));
        }
        return plan;
    }

    private List<String> legal(long cur, long callAmt, boolean canRaise) {
        List<String> o = new ArrayList<>();
        o.add("die");
        if (callAmt == 0) {
            o.add("check");
            if (canRaise) {
                if (cur == 0) o.add("bbing");
                o.add("quarter");
                o.add("half");
            }
        } else {
            o.add("call");
            if (canRaise) {
                o.add("ddadang");
                o.add("quarter");
                o.add("half");
            }
        }
        return o;
    }

    private long raiseAmt(String a, long callAmt) {
        double base = pot + callAmt;
        double r = switch (a) {
            case "bbing" -> ante;
            case "quarter" -> base / 4;
            case "half" -> base / 2;
            case "ddadang" -> callAmt;
            default -> 0;
        };
        return Math.max(ante, (long) Math.ceil(r / 10) * 10);
    }

    private void betting(int stage) throws InterruptedException {
        List<Player> ps = live();
        ps.forEach(p -> p.lastAct = "");
        if (ps.stream().filter(p -> !p.allin).count() < 2) return;
        long cur = 0;
        Map<Player, Long> con = new HashMap<>();
        ps.forEach(p -> con.put(p, 0L));
        Set<Player> raised = new HashSet<>();
        Deque<Player> queue = new ArrayDeque<>(ps);
        while (!queue.isEmpty()) {
            Player p = queue.poll();
            if (p.folded || p.allin) continue;
            if (live().size() < 2) break;
            long callAmt = cur - con.get(p);
            boolean canRaise = !raised.contains(p) && p.money > callAmt;
            List<String> opts = legal(cur, callAmt, canRaise);
            turnP = p;
            say(p.ai ? p.name + " 님 생각 중…" : p.name + " 님 차례");
            broadcastState();
            String a = p.ai ? aiDecide(p, opts, callAmt, stage) : humanDecide(p, opts, callAmt);
            long pay = 0;
            if (a.equals("die")) p.folded = true;
            else if (a.equals("call")) pay = callAmt;
            else if (!a.equals("check")) pay = callAmt + raiseAmt(a, callAmt);
            if (pay > 0 && pay >= p.money) {
                pay = p.money;
                p.allin = true;
            }
            p.money -= pay;
            pot += pay;
            con.merge(p, pay, Long::sum);
            paid.merge(p, pay, Long::sum);
            if (con.get(p) > cur) {
                cur = con.get(p);
                raised.add(p);
                List<Player> l = live();
                int i = l.indexOf(p);
                queue = new ArrayDeque<>();
                for (int k = 1; k < l.size(); k++) {
                    Player x = l.get((i + k) % l.size());
                    if (!x.allin) queue.add(x);
                }
            }
            p.lastAct = LABEL.get(a) + (p.allin ? " 올인" : "");
            say(p.name + ": " + p.lastAct + (pay > 0 ? " " + fmt(pay) + "냥" : ""));
            broadcastState();
            pause(p.ai ? 250 : 120);
        }
        turnP = null;
    }

    private String humanDecide(Player p, List<String> opts, long callAmt) throws InterruptedException {
        Map<String, Long> amounts = new LinkedHashMap<>();
        for (String a : opts) {
            if (a.equals("call")) amounts.put(a, Math.min(callAmt, p.money));
            else if (!a.equals("die") && !a.equals("check")) amounts.put(a, Math.min(callAmt + raiseAmt(a, callAmt), p.money));
        }
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("opts", opts);
        d.put("amounts", amounts);
        d.put("callAmt", callAmt);
        JsonNode r = ask(p, "bet", d, BET_MS);
        if (r != null && opts.contains(r.path("bet").asText())) return r.path("bet").asText();
        return opts.contains("check") ? "check" : "die";
    }

    private String aiDecide(Player p, List<String> opts, long callAmt, int stage) throws InterruptedException {
        pause((long) Deck.rand(550, 1050));
        double st = stage == 1 ? SeotdaHand.firstStrength(p.cards.get(0)) : SeotdaHand.eval(p.cards.get(0), p.cards.get(1)).strength();
        double nz = "초보".equals(p.level) ? 0.22 : "고수".equals(p.level) ? 0.06 : 0.12;
        double s = st + Deck.rand(-nz, nz) + (Deck.RND.nextDouble() < 0.07 ? 0.3 : 0);
        double pressure = callAmt / (double) Math.max(1, pot + callAmt);
        if (opts.contains("check")) {
            if (s > 0.8 && opts.contains("half")) return "half";
            if (s > 0.62 && opts.contains("quarter") && Deck.RND.nextDouble() < 0.6)
                return opts.contains("bbing") && Deck.RND.nextDouble() < 0.5 ? "bbing" : "quarter";
            return "check";
        }
        if (stage == 2 && s < 0.2 + pressure * 0.9) return "die";
        if (stage == 1 && s < 0.12 + pressure * 0.5) return "die";
        if (s > 0.85 && opts.contains("ddadang")) return Deck.RND.nextDouble() < 0.5 ? "ddadang" : "half";
        if (s > 0.68 && opts.contains("quarter") && Deck.RND.nextDouble() < 0.45) return "quarter";
        return "call";
    }

    private void showdown() throws InterruptedException {
        List<Player> live = live();
        List<Player> winners;
        String reason;
        if (live.size() == 1) {
            winners = live;
            reason = "나머지가 모두 다이";
        } else {
            reveal = true;
            for (Player p : live) p.ev = SeotdaHand.eval(p.cards.get(0), p.cards.get(1));
            say("패를 공개합니다");
            broadcastState();
            pause(1200);
            for (Player p : live) {
                if (!"gusa".equals(p.ev.sp()) && !"mgusa".equals(p.ev.sp())) continue;
                int om = live.stream().filter(x -> x != p).mapToInt(x -> x.ev.v()).max().orElse(0);
                if (("gusa".equals(p.ev.sp()) && om <= 700) || ("mgusa".equals(p.ev.sp()) && om <= 810)) {
                    fx(p.ev.name() + "! 재경기", cardIds(p));
                    pause(600);
                    round(live);
                    return;
                }
            }
            winners = best(live);
            if (winners.size() > 1) {
                List<Player> tied = List.copyOf(winners);
                fx("무승부! 재경기");
                pause(600);
                for (Player p : live) if (!tied.contains(p)) outHand.put(p, p.ev.name());
                settleAbove(paid, tied, live).forEach((p, v) -> {
                    p.money += v;
                    pot -= v;
                });
                round(tied);
                return;
            }
            Map<Player, Double> eff = effs(live);
            for (Player p : live) p.eff = eff.get(p);
            Player w0 = winners.get(0);
            reason = w0.ev.name();
            if (w0.eff != w0.ev.v()) fx(w0.ev.name() + "!", cardIds(w0));
            else if (w0.ev.v() >= 650) fx(w0.ev.name(), cardIds(w0));
        }
        Player winner = winners.get(0);
        Map<Player, Long> get = split(paid, live);
        get.forEach((p, v) -> p.money += v);
        winner.won = true;
        long won = get.getOrDefault(winner, 0L);
        pot = 0;
        over = true;
        // 이긴 사람이 다음 판 선 (order()는 dealer 다음 자리부터)
        dealer = (winner.seat - 1 + players.size()) % players.size();
        // 재경기에서 빠진 사람도 이번 판에 돈을 걸었으므로 함께 저장한다
        for (Player p : players) {
            if (p.ai || !roundStart.containsKey(p)) continue;
            String mine = outHand.containsKey(p) ? outHand.get(p) : p.folded ? "다이" : p.ev != null ? p.ev.name() : "";
            String note = p.won ? reason : mine + (mine.isEmpty() ? "" : " · ") + "승자 " + winner.name + " (" + reason + ")";
            java.util.Set<String> feats = new HashSet<>();
            if (p.won && p.ev != null) {
                if ("38광땡".equals(p.ev.name())) feats.add("gwang38");
                if ("ttaengjabi".equals(p.ev.sp()) && p.eff != p.ev.v()) feats.add("ttaengjabi");
                if ("amhaeng".equals(p.ev.sp()) && p.eff != p.ev.v()) feats.add("amhaeng");
            }
            host.persist(p, this, p.won, note, feats);
        }
        say(winner.name + " 님 승리 (" + reason + ") · " + fmt(won) + "냥 · 5초 뒤 다음 판");
        broadcastState();
    }

    /** 이 사람들끼리 겨룰 때의 패 세기 (땡잡이·암행어사가 잡으면 올라간다) */
    static Map<Player, Double> effs(List<Player> ps) {
        int top = ps.stream().mapToInt(x -> x.ev.v()).max().orElse(0);
        Map<Player, Double> m = new HashMap<>();
        for (Player p : ps) {
            double e = p.ev.v();
            if ("ttaengjabi".equals(p.ev.sp()) && top >= 801 && top <= 809) e = 809.5;
            if ("amhaeng".equals(p.ev.sp()) && top == 900) e = 950;
            m.put(p, e);
        }
        return m;
    }

    static List<Player> best(List<Player> ps) {
        if (ps.size() == 1) return ps;
        Map<Player, Double> m = effs(ps);
        double b = m.values().stream().mapToDouble(x -> x).max().orElse(0);
        return ps.stream().filter(p -> m.get(p) == b).toList();
    }

    /**
     * 건 돈을 층으로 나눠 준다: 올인한 사람은 상대마다 자기가 건 만큼만 가져가고,
     * 그 위 층은 그만큼 건 사람끼리 겨룬다. 남은 사람이 없는 층은 바로 아래 층을 이긴 사람이 갖는다.
     */
    static Map<Player, Long> split(Map<Player, Long> paid, List<Player> live) {
        Map<Player, Long> get = new HashMap<>();
        List<Player> last = best(live);
        long prev = 0;
        for (long lv : paid.values().stream().filter(v -> v > 0).distinct().sorted().toList()) {
            long amt = 0;
            for (long v : paid.values()) amt += Math.min(v, lv) - Math.min(v, prev);
            List<Player> elig = live.stream().filter(p -> paid.getOrDefault(p, 0L) >= lv).toList();
            if (!elig.isEmpty()) last = best(elig);
            long share = amt / last.size();
            for (Player w : last) get.merge(w, share, Long::sum);
            get.merge(last.get(0), amt - share * last.size(), Long::sum);
            prev = lv;
        }
        return get;
    }

    /**
     * 비긴 사람들이 건 것보다 더 건 돈은 재경기 전에 더 건 사람끼리 먼저 나눈다.
     * paid에서 그만큼 빼고, 나눠 줄 돈을 돌려준다.
     */
    static Map<Player, Long> settleAbove(Map<Player, Long> paid, List<Player> tied, List<Player> live) {
        long max = tied.stream().mapToLong(p -> paid.getOrDefault(p, 0L)).max().orElse(0);
        List<Player> others = live.stream().filter(p -> !tied.contains(p) && paid.getOrDefault(p, 0L) > max).toList();
        if (others.isEmpty()) return Map.of();
        Map<Player, Long> over = new HashMap<>();
        paid.forEach((p, v) -> {
            if (v > max) over.put(p, v - max);
        });
        paid.replaceAll((p, v) -> Math.min(v, max));
        return split(over, others);
    }

    @Override
    protected Map<String, Object> view(Player me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("game", type.code);
        v.put("ante", ante);
        v.put("pot", pot);
        v.put("n", players.size());
        v.put("turn", turnP == null ? -1 : turnP.seat);
        v.put("over", over);
        v.put("reveal", reveal);
        v.put("msg", msg);
        // me == null: 관전 (공개 전에는 누구의 패도 보이지 않는다)
        v.put("mySeat", me == null ? 0 : me.seat);
        v.put("spectator", me == null);
        v.put("watchers", watchers());
        Long start = roundStart.get(me);
        v.put("myDelta", over && start != null ? me.money - start : null);
        List<Map<String, Object>> seats = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            boolean face = p == me || (reveal && !p.folded);
            List<Card> cs = List.copyOf(p.cards);
            Map<String, Object> m = p.brief();
            m.put("cards", cs.stream().map(c -> face ? c.id() : -1).toList());
            m.put("folded", p.folded);
            m.put("sitout", p.sitout);
            m.put("allin", p.allin);
            m.put("won", p.won);
            m.put("lastAct", p.lastAct);
            m.put("hand", face && cs.size() == 2 ? (p.ev != null ? p.ev : SeotdaHand.eval(cs.get(0), cs.get(1))).name() : null);
            seats.add(m);
        }
        v.put("seats", seats);
        return v;
    }
}
