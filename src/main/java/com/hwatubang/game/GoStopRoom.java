package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 맞고(2인, 7점) / 고스톱(3인, 3점) */
public class GoStopRoom extends Room {
    private static final long PLAY_MS = 30_000, CHOOSE_MS = 15_000, GO_MS = 20_000;

    private final int n, winScore;
    private final GoStopRules rules;
    private int nagari = 1, starter, turn, bombSeq = 100;
    private List<Card> deck = new ArrayList<>(), floor = new ArrayList<>();
    private final Map<Integer, Integer> ppeokOwner = new HashMap<>();
    private Set<Integer> fresh = new HashSet<>();
    private boolean over;
    /** 이번 판에서 맨 처음 고를 한 사람 (3인 고박은 이 사람이 혼자 낸다) */
    private Player firstGo;
    private long[] startMoney;

    private record Act(Card card, boolean bomb, boolean shake) {}

    public GoStopRoom(GameType type, long stake, List<Player> players, RoomHost host, GoStopRules rules) {
        super(type, stake, players, host);
        n = players.size();
        this.rules = rules != null ? rules : GoStopRules.standard(n);
        winScore = this.rules.winScore();
        starter = Deck.RND.nextInt(n);
    }

    @Override
    protected void play() throws InterruptedException {
        pause(1500);
        while (true) {
            if (playGame()) return;
            if (!dropAway()) return;
            pause(3500);
        }
    }

    /** true: 누군가 났다(방 끝). false: 나가리(같은 자리로 한 판 더) */
    private boolean playGame() throws InterruptedException {
        over = false;
        firstGo = null;
        int hs = n == 2 ? 10 : 7, fs = n == 2 ? 8 : 6;
        while (true) {
            List<Card> d = Deck.shuffled(Deck.CARDS);
            for (Player p : players) {
                p.resetGoStop();
                p.hand = new ArrayList<>(d.subList(0, hs));
                d.subList(0, hs).clear();
            }
            floor = new ArrayList<>(d.subList(0, fs));
            d.subList(0, fs).clear();
            if (monthCounts(floor).containsValue(4)) continue;
            deck = d;
            break;
        }
        ppeokOwner.clear();
        markFloorPpeok();
        fresh = new HashSet<>();
        startMoney = players.stream().mapToLong(p -> p.money).toArray();
        markRoundStart();
        turn = starter;
        say(players.get(turn).name + " 님부터 시작합니다" + (nagari > 1 ? " (나가리 ×" + nagari + ")" : "")
                + (ppeokOwner.isEmpty() ? "" : " · 바닥에 깔린 3장을 먹으면 피를 가져옵니다"));
        broadcastState();
        pause(900);
        // 두 사람이 총통이면 선부터 차례로 따져 먼저인 사람이 이긴다
        for (int k = 0; k < n; k++) {
            Player p = players.get((starter + k) % n);
            Map<Integer, Integer> cnt = monthCounts(p.hand);
            for (var e : cnt.entrySet()) {
                if (e.getValue() == 4) {
                    fx("총통!");
                    finish(p, "총통 (" + e.getKey() + "월 4장)");
                    return true;
                }
            }
        }
        while (true) {
            Player p = players.get(turn);
            if (p.hand.isEmpty()) {
                doNagari();
                return false;
            }
            say(p.name + " 님 차례");
            broadcastState();
            Act act = getAction(p);
            playTurn(p, act);
            if (p.ppeok >= 3) {
                fx("삼뻑!");
                finish(p, "삼뻑");
                return true;
            }
            int s = score(p).total();
            if (s >= winScore && s > p.lastGo) {
                boolean last = p.hand.isEmpty() || deck.isEmpty();
                boolean go = !last && decideGo(p, s);
                if (!go) {
                    fx("스톱!");
                    finish(p, null);
                    return true;
                }
                p.goCount++;
                p.lastGo = s;
                if (firstGo == null) firstGo = p;
                say(p.name + " 님 " + p.goCount + "고!");
                broadcastState();
                fx(p.goCount + "고!");
            }
            if (players.stream().allMatch(x -> x.hand.isEmpty())) {
                doNagari();
                return false;
            }
            turn = (turn + 1) % n;
        }
    }

    /** 이 사람의 점수 (국진을 정했으면 그대로, 아니면 유리한 쪽) */
    private static GoStopScore score(Player p) {
        return GoStopScore.of(p.captured, p.gukPi);
    }

    /** 국진(9월 열끗)을 먹었을 때 열끗으로 쓸지 쌍피로 쓸지 묻는다. 시간이 지나면 지금 유리한 쪽 */
    private void askGukjin(Player p, Card guk) throws InterruptedException {
        GoStopScore y = GoStopScore.of(p.captured, false), pi = GoStopScore.of(p.captured, true);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("card", guk.id());
        d.put("asY", Map.of("total", y.total(), "yc", y.yc(), "pi", y.piCount()));
        d.put("asP", Map.of("total", pi.total(), "yc", pi.yc(), "pi", pi.piCount()));
        broadcastState();
        JsonNode r = ask(p, "gukjin", d, CHOOSE_MS);
        p.gukPi = r != null && r.has("pi") ? r.path("pi").asBoolean() : GoStopScore.of(p.captured).gukPi();
        say(p.name + ": 국진을 " + (p.gukPi ? "쌍피로" : "열끗으로") + " 씁니다");
    }

    /* ---------- 입력 ---------- */

    private Act getAction(Player p) throws InterruptedException {
        if (p.ai) {
            pause((long) Deck.rand(550, 950));
            return aiAction(p);
        }
        JsonNode a = ask(p, "play", Map.of(), PLAY_MS);
        if (a != null) {
            int id = a.path("card").asInt(-1);
            Card c = p.hand.stream().filter(x -> x.id() == id).findFirst().orElse(null);
            if (c != null) {
                if (c.bomb()) return new Act(c, false, false);
                int inHand = (int) p.hand.stream().filter(x -> !x.bomb() && x.month() == c.month()).count();
                int onFloor = floorOf(c.month()).size();
                boolean bomb = a.path("bomb").asBoolean(false) && inHand == 3 && onFloor == 1;
                boolean shake = a.path("shake").asBoolean(false) && inHand == 3 && onFloor == 0 && !p.shook.contains(c.month());
                if (inHand == 3 && onFloor == 0) p.shook.add(c.month());
                return new Act(c, bomb, shake);
            }
        }
        say(p.name + " 님 시간 초과 · 자동으로 냅니다");
        return aiAction(p);
    }

    private boolean decideGo(Player p, int s) throws InterruptedException {
        if (p.ai) {
            pause(600);
            return aiGo(p);
        }
        GoStopScore sc = score(p);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("score", s);
        d.put("goCount", p.goCount);
        d.put("lines", sc.lines());
        d.put("handLeft", p.hand.size());
        d.put("gobak", rules.gobak());
        try {
            GoStopSim.Odds o = GoStopSim.ifGo(players, p, floor, deck.size(), ppeokOwner, winScore, s);
            if (o != null) d.put("odds", Map.of("win", o.win(), "lose", o.lose(), "nagari", o.nagari(), "runs", o.runs()));
        } catch (RuntimeException e) {
            // 예측이 실패해도 고/스톱은 그대로 묻는다
        }
        JsonNode r = ask(p, "go", d, GO_MS);
        return r != null && r.path("go").asBoolean(false);
    }

    private Card choose(Player p, List<Card> opts) throws InterruptedException {
        Card a = opts.get(0), b = opts.get(1);
        if (a.type() == b.type() && a.pv() == b.pv() && Objects.equals(a.tti(), b.tti())) return a;
        Card best = val(a) >= val(b) ? a : b;
        if (p.ai) {
            pause(250);
            return best;
        }
        broadcastState();
        JsonNode r = ask(p, "choose", Map.of("options", List.of(a.id(), b.id())), CHOOSE_MS);
        if (r != null) {
            int id = r.path("card").asInt(-1);
            for (Card c : opts) if (c.id() == id) return c;
        }
        return best;
    }

    /* ---------- AI ---------- */

    private static int val(Card c) {
        return switch (c.type()) {
            case 'G' -> c.bi() ? 12 : 20;
            case 'Y' -> c.godori() ? 12 : c.gukjin() ? 9 : 8;
            case 'T' -> "plain".equals(c.tti()) ? 5 : 8;
            case 'P' -> c.pv() * 4;
            default -> 0;
        };
    }

    private Act aiAction(Player p) {
        Map<Integer, Integer> cnt = monthCounts(p.hand);
        for (Card c : p.hand)
            if (!c.bomb() && cnt.get(c.month()) == 3 && floorOf(c.month()).size() == 1) return new Act(c, true, false);
        double noise = "초보".equals(p.level) ? 14 : "고수".equals(p.level) ? 1.5 : 6;
        Card best = null;
        double bs = -1e9;
        for (Card c : p.hand) {
            double s;
            if (c.bomb()) s = 1;
            else {
                List<Card> m = floorOf(c.month());
                if (m.size() == 3) s = 14 + val(c) + m.stream().mapToInt(GoStopRoom::val).sum();
                else if (!m.isEmpty()) s = 4 + val(c) + m.stream().mapToInt(GoStopRoom::val).max().orElse(0);
                else s = -val(c) * 0.5 - (cnt.get(c.month()) >= 2 ? 4 : 0);
            }
            s += Deck.rand(-noise, noise);
            if (s > bs) {
                bs = s;
                best = c;
            }
        }
        boolean shake = false;
        if (!best.bomb() && cnt.get(best.month()) == 3 && floorOf(best.month()).isEmpty() && !p.shook.contains(best.month())) {
            p.shook.add(best.month());
            shake = !"초보".equals(p.level) || Deck.RND.nextDouble() < 0.5;
        }
        return new Act(best, false, shake);
    }

    private boolean aiGo(Player p) {
        int oppMax = players.stream().filter(x -> x != p).mapToInt(x -> score(x).total()).max().orElse(0);
        int left = p.hand.size();
        if ("초보".equals(p.level)) return Deck.RND.nextDouble() < 0.55;
        boolean go = left >= 2 && oppMax <= winScore - (n == 2 ? 3 : 2);
        if ("고수".equals(p.level) && p.goCount >= 2 && left < 4) go = false;
        if (go && Deck.RND.nextDouble() < 0.15) go = false;
        return go;
    }

    /* ---------- 한 턴 ---------- */

    private void playTurn(Player p, Act act) throws InterruptedException {
        List<Card> take = new ArrayList<>();
        List<String> fxs = new ArrayList<>();
        int steal = 0;
        Card c = act.card();
        p.hand.remove(c);
        String mode;
        List<Card> pre = List.of();
        if (c.bomb()) {
            mode = "pass";
        } else if (act.bomb()) {
            mode = "bomb";
            List<Card> rest = p.hand.stream().filter(x -> !x.bomb() && x.month() == c.month()).toList();
            p.hand.removeAll(rest);
            floor.add(c);
            floor.addAll(rest);
            p.bombs++;
            steal++;
            p.hand.add(Card.bombCard(bombSeq++));
            p.hand.add(Card.bombCard(bombSeq++));
            fxs.add("폭탄!");
        } else {
            pre = floorOf(c.month());
            floor.add(c);
            mode = switch (pre.size()) {
                case 0 -> "alone";
                case 1 -> "one";
                case 2 -> "two";
                default -> "three";
            };
            if (act.shake()) {
                p.shakes++;
                say(p.name + ": " + c.month() + "월 3장 흔들기!");
                broadcastState();
                fx("흔들기!");
            }
        }
        fresh = new HashSet<>();
        if (!c.bomb()) fresh.add(c.id());
        say(c.bomb() ? p.name + ": 폭탄패를 내고 뒤집습니다" : p.name + ": " + c.label());
        broadcastState();
        pause(480);
        if (!fxs.isEmpty()) fx(fxs.remove(0));
        if (mode.equals("bomb") || mode.equals("three")) {
            List<Card> g = floorOf(c.month());
            take.addAll(g);
            floor.removeAll(g);
            if (mode.equals("three")) steal += ppeokEat(p, c.month(), fxs);
        }
        if (!deck.isEmpty()) {
            Card f = deck.remove(0);
            List<Card> before = floorOf(f.month());
            floor.add(f);
            fresh.add(f.id());
            broadcastState();
            pause(540);
            if (!c.bomb() && f.month() == c.month() && (mode.equals("alone") || mode.equals("one") || mode.equals("two"))) {
                switch (mode) {
                    case "alone" -> {
                        take.add(c);
                        take.add(f);
                        floor.remove(c);
                        floor.remove(f);
                        steal++;
                        fxs.add("쪽!");
                    }
                    case "one" -> {
                        ppeokOwner.put(c.month(), p.seat);
                        p.ppeok++;
                        fxs.add(p.ppeok >= 2 ? p.ppeok + "뻑!" : "뻑!");
                    }
                    default -> {
                        List<Card> g = floorOf(c.month());
                        take.addAll(g);
                        floor.removeAll(g);
                        steal++;
                        fxs.add("따닥!");
                    }
                }
                mode = "done";
            } else if (before.size() == 1) {
                take.add(f);
                take.add(before.get(0));
                floor.remove(f);
                floor.remove(before.get(0));
            } else if (before.size() == 2) {
                Card pk = choose(p, before);
                take.add(f);
                take.add(pk);
                floor.remove(f);
                floor.remove(pk);
            } else if (before.size() == 3) {
                take.add(f);
                take.addAll(before);
                floor.remove(f);
                floor.removeAll(before);
                steal += ppeokEat(p, f.month(), fxs);
            }
        }
        if (mode.equals("one")) {
            take.add(c);
            take.add(pre.get(0));
            floor.remove(c);
            floor.remove(pre.get(0));
        } else if (mode.equals("two")) {
            Card pk = choose(p, pre);
            take.add(c);
            take.add(pk);
            floor.remove(c);
            floor.remove(pk);
        }
        boolean lastCard = p.hand.isEmpty();
        if (floor.isEmpty() && !take.isEmpty() && !lastCard) {
            steal++;
            fxs.add("쓸!");
        }
        // 손에 든 마지막 패로 한 쪽·따닥·쓸·뻑 먹기는 피를 가져오지 않는다
        if (lastCard && steal > 0) {
            steal = 0;
            say(p.name + ": 마지막 패라 피를 가져오지 않습니다");
        }
        for (String t : fxs) fx(t);
        GoStopScore was = score(p);
        p.captured.addAll(take);
        fresh = new HashSet<>();
        take.forEach(x -> fresh.add(x.id()));
        if (steal > 0) {
            int got = 0;
            for (Player o : players) {
                if (o == p) continue;
                for (int k = 0; k < steal; k++) {
                    Card pc = takePi(o);
                    if (pc != null) {
                        p.captured.add(pc);
                        fresh.add(pc.id());
                        got++;
                    }
                }
            }
            if (got > 0) say(p.name + ": 피 " + got + "장을 뺏어왔습니다");
        }
        broadcastState();
        Card guk = take.stream().filter(Card::gukjin).findFirst().orElse(null);
        if (guk != null && !p.ai && p.gukPi == null) askGukjin(p, guk);
        announceCombos(p, was, score(p));
        pause(420);
    }

    /** 새로 완성한 족보(광, 고도리, 홍단, 청단, 초단)를 화투패와 함께 보여준다 */
    private void announceCombos(Player p, GoStopScore a, GoStopScore b) throws InterruptedException {
        if (b.gw() > 0 && b.gc() > a.gc()) {
            String name = b.gc() == 5 ? "오광" : b.gc() == 4 ? "사광" : b.gc() == 3 && b.gw() == 2 ? "비삼광" : "삼광";
            fx(name + "!", ids(p, c -> c.type() == 'G'));
        }
        if (b.godori() > 0 && a.godori() == 0) fx("고도리!", ids(p, c -> c.type() == 'Y' && c.godori()));
        if (b.hong() > 0 && a.hong() == 0) fx("홍단!", ids(p, c -> "hong".equals(c.tti())));
        if (b.cheong() > 0 && a.cheong() == 0) fx("청단!", ids(p, c -> "cheong".equals(c.tti())));
        if (b.cho() > 0 && a.cho() == 0) fx("초단!", ids(p, c -> "cho".equals(c.tti())));
    }

    private static List<Integer> ids(Player p, java.util.function.Predicate<Card> f) {
        return p.captured.stream().filter(f).map(Card::id).sorted().toList();
    }

    /** 처음 바닥에 깔린 3장 (주인 없는 뻑) */
    static final int FLOOR_PPEOK = -1;

    /** 처음 깔린 바닥에 같은 월 3장: 뻑처럼 묶어 두고, 먹는 사람이 '뻑 먹기'로 상대마다 피를 1장씩 가져온다 */
    private void markFloorPpeok() {
        monthCounts(floor).forEach((m, c) -> {
            if (c == 3) ppeokOwner.put(m, FLOOR_PPEOK);
        });
    }

    private int ppeokEat(Player p, int month, List<String> fxs) {
        Integer o = ppeokOwner.remove(month);
        if (o == null) return 0;
        if (o == p.seat) {
            fxs.add("자뻑!");
            return 2;
        }
        fxs.add("뻑 먹기!");
        return 1;
    }

    /**
     * 상대 피 1장을 가져온다. 일반 피가 있으면 그것을, 없으면 쌍피를,
     * 그것도 없으면 지금 쌍피로 세고 있는 국진을 가져온다.
     */
    static Card takePi(Player o) {
        Card pick = pickPi(o.captured, score(o).gukPi());
        if (pick != null) o.captured.remove(pick);
        return pick;
    }

    static Card pickPi(List<Card> cap, boolean gukAsPi) {
        for (Card c : cap) if (c.type() == 'P' && c.pv() == 1) return c;
        for (Card c : cap) if (c.type() == 'P') return c;
        if (gukAsPi) for (Card c : cap) if (c.gukjin()) return c;
        return null;
    }

    private List<Card> floorOf(int month) {
        return floor.stream().filter(x -> x.month() == month).toList();
    }

    private static Map<Integer, Integer> monthCounts(List<Card> cs) {
        Map<Integer, Integer> m = new HashMap<>();
        for (Card c : cs) if (!c.bomb()) m.merge(c.month(), 1, Integer::sum);
        return m;
    }

    /* ---------- 끝 ---------- */

    private void doNagari() throws InterruptedException {
        over = true;
        nagari *= 2;
        say("나가리! 다음 판은 " + nagari + "배로 진행됩니다");
        broadcastState();
        fx("나가리");
        broadcast(Map.of("t", "result", "nagari", true, "mult", nagari));
    }

    private static final class Pay {
        final Player l;
        long amt, real;
        final List<String> tags = new ArrayList<>();

        Pay(Player l) {
            this.l = l;
        }
    }

    /** 피박: 맞고는 7장 이하, 고스톱은 5장 이하. 한 장도 없으면 피박이 아니다 */
    static boolean isPibak(int piCount, int players) {
        return piCount > 0 && piCount <= (players == 2 ? 7 : 5);
    }

    private void finish(Player w, String special) {
        over = true;
        GoStopScore sw = score(w);
        List<List<Object>> lines = new ArrayList<>();
        long base;
        if (special != null) {
            base = n == 2 ? 10 : 5;
            lines.add(List.of(special, base));
        } else {
            lines.addAll(sw.lines());
            base = sw.total();
            if (w.goCount > 0) {
                lines.add(List.of(w.goCount + "고", w.goCount));
                base += w.goCount;
            }
        }
        long mult = nagari;
        List<String> mults = new ArrayList<>();
        if (nagari > 1) mults.add("나가리 ×" + nagari);
        if (special == null) {
            if (w.goCount >= 3) {
                long g = 1L << (w.goCount - 2);
                mult *= g;
                mults.add(w.goCount + "고 ×" + g);
            }
            if (w.shakes > 0) {
                mult *= 1L << w.shakes;
                mults.add("흔들기 ×" + (1L << w.shakes));
            }
            if (w.bombs > 0) {
                mult *= 1L << w.bombs;
                mults.add("폭탄 ×" + (1L << w.bombs));
            }
            if (rules.bak() && sw.yc() >= 7) {
                mult *= 2;
                mults.add("멍박 ×2");
            }
        }
        List<Pay> pays = new ArrayList<>();
        for (Player l : players) {
            if (l == w) continue;
            Pay pay = new Pay(l);
            GoStopScore sl = score(l);
            long lm = mult;
            if (special == null) {
                if (rules.bak() && sw.pi() > 0 && isPibak(sl.piCount(), n)) {
                    lm *= 2;
                    pay.tags.add("피박");
                }
                if (rules.bak() && sw.gw() > 0 && sl.gc() == 0) {
                    lm *= 2;
                    pay.tags.add("광박");
                }
                if (rules.gobak() && l.goCount > 0) {
                    pay.tags.add("고박");
                    if (n == 2) lm *= 2;
                }
            }
            pay.amt = base * lm * stake;
            pays.add(pay);
        }
        if (n == 3 && special == null && rules.gobak()) {
            Pay gb = pays.stream().filter(x -> x.l == firstGo).findFirst()
                    .orElseGet(() -> pays.stream().filter(x -> x.l.goCount > 0).findFirst().orElse(null));
            if (gb != null) {
                long total = pays.stream().mapToLong(x -> x.amt).sum();
                for (Pay x : pays) {
                    if (x == gb) x.amt = total;
                    else {
                        x.amt = 0;
                        x.tags.add("고박 면제");
                    }
                }
            }
        }
        long gain = 0;
        for (Pay x : pays) {
            x.real = Math.min(x.amt, Math.max(0, x.l.money));
            x.l.money -= x.real;
            gain += x.real;
        }
        w.money += gain;
        nagari = 1;
        starter = w.seat;
        turn = w.seat;
        String winNote = special != null ? special
                : base + "점" + (mults.isEmpty() ? "" : " · " + String.join(" · ", mults));
        for (Player p : players) {
            if (p.ai) continue;
            if (p == w) {
                java.util.Set<String> feats = new HashSet<>();
                if (special != null && special.startsWith("총통")) feats.add("chongtong");
                if ("삼뻑".equals(special)) feats.add("samppeok");
                if (special == null && sw.gc() == 5) feats.add("ogwang");
                if (special == null && w.goCount >= 3) feats.add("go3");
                if (pays.stream().anyMatch(x -> x.tags.contains("피박") && x.tags.contains("광박"))) feats.add("bak");
                host.persist(p, this, true, winNote, feats);
            }
            else {
                Pay mine = pays.stream().filter(x -> x.l == p).findFirst().orElse(null);
                String tags = mine == null || mine.tags.isEmpty() ? "" : " · " + String.join(" · ", mine.tags);
                host.persist(p, this, false, w.name + " " + winNote + tags);
            }
        }
        say(w.name + " 님 승리!");
        broadcastState();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("t", "result");
        r.put("winner", w.seat);
        r.put("special", special);
        r.put("score", sw.total());
        r.put("lines", lines);
        r.put("base", base);
        r.put("mults", mults);
        r.put("pays", pays.stream().map(x -> Map.of("seat", x.l.seat, "amount", x.real, "tags", x.tags)).toList());
        r.put("gain", gain);
        List<Long> deltas = new ArrayList<>();
        for (int i = 0; i < n; i++) deltas.add(players.get(i).money - startMoney[i]);
        r.put("deltas", deltas);
        broadcast(r);
    }

    /* ---------- 보이는 상태 ---------- */

    @Override
    protected Map<String, Object> view(Player me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("game", type.code);
        v.put("n", n);
        v.put("winScore", winScore);
        v.put("rules", rules.isStandard(n) ? null : rules.summary());
        v.put("stake", stake);
        v.put("nagari", nagari);
        v.put("turn", turn);
        v.put("over", over);
        v.put("deck", deck.size());
        v.put("floor", ids(List.copyOf(floor)));
        v.put("fresh", List.copyOf(fresh));
        v.put("ppeok", List.copyOf(ppeokOwner.keySet()));
        v.put("msg", msg);
        // me == null: 관전 (손패를 보여 주지 않는다)
        v.put("mySeat", me == null ? 0 : me.seat);
        v.put("myHand", me == null ? List.of() : ids(List.copyOf(me.hand)));
        v.put("spectator", me == null);
        v.put("watchers", watchers());
        List<Map<String, Object>> seats = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            List<Card> cap = List.copyOf(p.captured);
            GoStopScore s = GoStopScore.of(cap, p.gukPi);
            Map<String, Object> m = p.brief();
            m.put("hand", p.hand.size());
            m.put("captured", ids(cap));
            m.put("score", s.total());
            m.put("piCount", s.piCount());
            m.put("yc", s.yc());
            m.put("go", p.goCount);
            m.put("shakes", p.shakes);
            m.put("bombs", p.bombs);
            m.put("ppeok", p.ppeok);
            m.put("gukPi", s.gukPi());
            seats.add(m);
        }
        v.put("seats", seats);
        return v;
    }
}
