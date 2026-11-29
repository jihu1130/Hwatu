package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 텍사스 홀덤(노리밋). 판돈 = 빅 블라인드, 스몰 블라인드는 절반.
 * 한 판에 걸 수 있는 돈은 빅 블라인드의 100배까지이고, 올인은 사이드팟으로 나눈다.
 */
public class HoldemRoom extends TableRoom {
    private static final long ACT_MS = 25_000;
    static final int BUY_IN = 100;
    private static final int SIM_RUNS = 200;

    static final class Seat {
        final List<TCard> cards = new ArrayList<>();
        /** 이번 판에 더 걸 수 있는 돈, 이번 라운드에 건 돈, 이번 판에 건 돈 */
        long stack, bet, total, before;
        boolean folded, allin, acted, won;
        String lastAct = "", hand;
    }

    private final Map<Player, Seat> seats = new ConcurrentHashMap<>();
    private final List<TCard> board = new ArrayList<>();
    private List<TCard> deck = new ArrayList<>();
    private int button, sbSeat, bbSeat, raises;
    private long cur, minRaise, potView;
    private boolean reveal;
    private String phase = "";
    private Player turnP;

    public HoldemRoom(long stake, List<Player> players, RoomHost host, String aiLevel) {
        super(GameType.HOLDEM, stake, players, host, aiLevel);
        button = Deck.RND.nextInt(players.size());
    }

    private Seat st(Player p) {
        return seats.get(p);
    }

    /** from번 자리부터 시계 방향으로, 아직 폴드하지 않은 사람 */
    private List<Player> live(int from) {
        List<Player> r = new ArrayList<>();
        for (int k = 0; k < players.size(); k++) {
            Player p = players.get((from + k) % players.size());
            if (!st(p).folded) r.add(p);
        }
        return r;
    }

    private long pot() {
        return seats.values().stream().mapToLong(s -> s.total).sum();
    }

    @Override
    protected void round() throws InterruptedException {
        int n = players.size();
        over = reveal = false;
        turnP = null;
        board.clear();
        seats.clear();
        for (Player p : players) {
            Seat s = new Seat();
            s.before = p.money;
            s.stack = Math.min(p.money, stake * BUY_IN);
            seats.put(p, s);
        }
        button = (button + 1) % n;
        // 둘이서 하면 버튼이 스몰 블라인드
        sbSeat = n == 2 ? button : (button + 1) % n;
        bbSeat = (sbSeat + 1) % n;
        put(players.get(sbSeat), stake / 2);
        put(players.get(bbSeat), stake);
        st(players.get(sbSeat)).lastAct = "SB";
        st(players.get(bbSeat)).lastAct = "BB";
        deck = TCard.shoe(1);
        phase = "프리플랍";
        say("블라인드를 걸고 패를 돌립니다");
        for (int k = 0; k < 2; k++)
            for (int i = 0; i < n; i++) st(players.get((sbSeat + i) % n)).cards.add(deck.remove(0));
        broadcastState();
        pause(900);
        cur = stake;
        minRaise = stake;
        betting((bbSeat + 1) % n);
        for (int street = 0; street < 3 && live(0).size() > 1; street++) {
            deck.remove(0);   // 버리는 카드
            for (int k = street == 0 ? 3 : 1; k > 0; k--) board.add(deck.remove(0));
            phase = List.of("플랍", "턴", "리버").get(street);
            say(phase);
            for (Seat s : seats.values()) {
                s.bet = 0;
                s.acted = false;
                if (!s.folded && !s.allin) s.lastAct = "";
            }
            cur = 0;
            minRaise = stake;
            // 더 걸 사람이 없으면 패를 열고 끝까지 깐다
            if (canBet() < 2) reveal = true;
            broadcastState();
            pause(reveal ? 1300 : 800);
            betting((button + 1) % n);
        }
        showdown();
    }

    /** 아직 더 걸 수 있는 사람 수 */
    private long canBet() {
        return seats.values().stream().filter(s -> !s.folded && !s.allin).count();
    }

    private void put(Player p, long amt) {
        Seat s = st(p);
        long v = Math.min(amt, s.stack);
        s.stack -= v;
        s.bet += v;
        s.total += v;
        p.money -= v;
        if (s.stack == 0) s.allin = true;
        potView = pot();
    }

    private void betting(int first) throws InterruptedException {
        int n = players.size(), i = first;
        raises = 0;
        while (live(0).size() > 1) {
            Player p = null;
            for (int k = 0; k < n && p == null; k++) {
                Player x = players.get((i + k) % n);
                Seat s = st(x);
                if (!s.folded && !s.allin && (!s.acted || s.bet < cur)) p = x;
            }
            if (p == null || (canBet() == 1 && st(p).bet >= maxOther(p))) break;
            act(p);
            i = (p.seat + 1) % n;
        }
        turnP = null;
    }

    /** 나 말고 아직 폴드하지 않은 사람이 이번 라운드에 건 가장 큰 돈 */
    private long maxOther(Player me) {
        return live(0).stream().filter(p -> p != me).mapToLong(p -> st(p).bet).max().orElse(0);
    }

    private void act(Player p) throws InterruptedException {
        Seat s = st(p);
        long call = Math.min(Math.max(0, cur - s.bet), s.stack);
        long max = s.bet + s.stack;
        // 이미 움직인 뒤 모자란 올인 레이즈만 나왔으면 다시 올릴 수 없다
        boolean canRaise = !s.acted && max > cur && canBet() > 1;
        long min = Math.min(cur + minRaise, max);
        turnP = p;
        say(p.ai ? p.name + " 님 생각 중…" : p.name + " 님 차례");
        broadcastState();
        long to = -1;       // 올릴 금액 (이번 라운드 합계). -1이면 올리지 않음
        boolean fold = false;
        if (p.ai) {
            pause((long) Deck.rand(700, 1300));
            long d = aiDecide(p, call, canRaise, min, max);
            fold = d == -2;
            to = Math.max(-1, d);
        } else {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("call", call);
            d.put("canRaise", canRaise);
            d.put("min", min);
            d.put("max", max);
            d.put("pot", pot());
            d.put("cur", cur);
            d.put("stake", stake);
            JsonNode r = noted(p, ask(p, "holdem", d, ACT_MS));
            String a = r == null ? "" : r.path("act").asText();
            long want = r == null ? 0 : r.path("to").asLong(0);
            if (a.equals("raise") && canRaise && want >= min && want <= max) to = want;
            else if (!a.equals("call") && call > 0) fold = true;
        }
        s.acted = true;
        if (fold) {
            s.folded = true;
            s.lastAct = "폴드";
        } else if (to > cur) {
            long up = to - cur;
            boolean bet = cur == 0;
            put(p, to - s.bet);
            cur = to;
            raises++;
            if (up >= minRaise) {
                minRaise = up;
                for (Player x : players) if (x != p) st(x).acted = false;
            }
            s.lastAct = s.allin ? "올인" : bet ? "벳" : "레이즈";
        } else {
            put(p, call);
            s.lastAct = call == 0 ? "체크" : s.allin ? "올인" : "콜";
        }
        say(p.name + ": " + s.lastAct + (fold || call == 0 && to <= 0 ? "" : " " + fmt(s.bet) + "냥"));
        broadcastState();
        pause(350);
    }

    /* ---------- AI ---------- */

    /** 자기 패와 바닥만 보고 남은 카드를 섞어 이길 확률을 어림한다 (상대 패는 보지 않는다) */
    static double equity(List<TCard> mine, List<TCard> board, int opps, int runs) {
        List<TCard> rest = new ArrayList<>();
        for (int i = 0; i < 52; i++) {
            TCard c = new TCard(i);
            if (!mine.contains(c) && !board.contains(c)) rest.add(c);
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double win = 0;
        int need = 5 - board.size() + 2 * opps;
        for (int run = 0; run < runs; run++) {
            for (int i = 0; i < need; i++) Collections.swap(rest, i, r.nextInt(i, rest.size()));
            List<TCard> b = new ArrayList<>(board);
            int k = 0;
            while (b.size() < 5) b.add(rest.get(k++));
            int me = with(b, mine.get(0), mine.get(1)), same = 1;
            boolean lose = false;
            for (int o = 0; o < opps && !lose; o++) {
                int x = with(b, rest.get(k++), rest.get(k++));
                if (x > me) lose = true;
                else if (x == me) same++;
            }
            if (!lose) win += 1.0 / same;
        }
        return win / runs;
    }

    private static int with(List<TCard> b, TCard x, TCard y) {
        List<TCard> all = new ArrayList<>(b);
        all.add(x);
        all.add(y);
        return HoldemHand.score(all);
    }

    /** -2 폴드, -1 체크·콜, 그 밖은 올릴 금액 */
    private long aiDecide(Player p, long call, boolean canRaise, long min, long max) {
        Seat s = st(p);
        // 프리플랍에서는 뒷사람 대부분이 폴드할 것으로 보고 두 명까지만 상대로 센다
        int opps = Math.min(live(0).size() - 1, board.isEmpty() ? 2 : 9);
        double noise = "초보".equals(p.level) ? 0.12 : "고수".equals(p.level) ? 0.03 : 0.06;
        double eq = equity(s.cards, board, opps, SIM_RUNS) + Deck.rand(-noise, noise);
        double fair = 1.0 / (opps + 1);
        boolean mayRaise = canRaise && raises < 3;
        long target = Math.max(min, Math.min(max, cur + (long) ((pot() + call) * Deck.rand(0.45, 0.85)) / 10 * 10));
        if (call == 0) {
            boolean value = eq > fair * 1.35 && Deck.RND.nextDouble() < 0.75;
            boolean bluff = Deck.RND.nextDouble() < ("초보".equals(p.level) ? 0.03 : 0.08);
            return mayRaise && (value || bluff) ? target : -1;
        }
        if (mayRaise && eq > Math.max(0.5, fair * 1.7) && Deck.RND.nextDouble() < 0.6) return target;
        double odds = call / (double) (pot() + call);
        // 큰돈을 콜할수록 더 좋은 패가 있어야 한다 (많이 거는 상대는 패가 좋을 때가 많다)
        double margin = ("초보".equals(p.level) ? -0.03 : 0.02) + 0.14 * Math.min(1, call / (double) (s.stack + s.total));
        if (board.isEmpty() && call <= stake) margin -= 0.05;
        return eq > odds + margin ? -1 : -2;
    }

    /* ---------- 끝 ---------- */

    /**
     * 건 돈을 층으로 나눠 준다(사이드팟). 상대가 없는 층은 건 사람에게 돌아간다.
     * @param live 버튼 왼쪽부터 순서대로 (나누고 남은 우수리는 앞사람이 갖는다)
     */
    static Map<Player, Long> split(Map<Player, Long> paid, List<Player> live, Map<Player, Integer> score) {
        Map<Player, Long> get = new HashMap<>();
        List<Player> last = best(live, score);
        long prev = 0;
        for (long lv : paid.values().stream().filter(v -> v > 0).distinct().sorted().toList()) {
            long amt = 0;
            for (long v : paid.values()) amt += Math.min(v, lv) - Math.min(v, prev);
            List<Player> elig = live.stream().filter(p -> paid.getOrDefault(p, 0L) >= lv).toList();
            if (!elig.isEmpty()) last = best(elig, score);
            long share = amt / last.size();
            for (Player w : last) get.merge(w, share, Long::sum);
            get.merge(last.get(0), amt - share * last.size(), Long::sum);
            prev = lv;
        }
        return get;
    }

    private static List<Player> best(List<Player> ps, Map<Player, Integer> score) {
        int top = ps.stream().mapToInt(p -> score.getOrDefault(p, 0)).max().orElse(0);
        return ps.stream().filter(p -> score.getOrDefault(p, 0) == top).toList();
    }

    private void showdown() throws InterruptedException {
        List<Player> live = live((button + 1) % players.size());
        Map<Player, Integer> score = new HashMap<>();
        boolean show = live.size() > 1;
        if (show) {
            reveal = true;
            phase = "쇼다운";
            for (Player p : live) {
                score.put(p, with(board, st(p).cards.get(0), st(p).cards.get(1)));
                st(p).hand = HoldemHand.name(score.get(p));
            }
            say("패를 공개합니다");
            broadcastState();
            pause(1300);
        }
        Map<Player, Long> paid = new HashMap<>();
        for (Player p : players) paid.put(p, st(p).total);
        split(paid, live, score).forEach((p, v) -> p.money += v);
        List<Player> winners = best(live, score);
        for (Player w : winners) st(w).won = true;
        Player w0 = winners.get(0);
        String reason = show ? st(w0).hand : "나머지가 모두 폴드";
        if (show && HoldemHand.category(score.get(w0)) >= 4) fx(st(w0).hand + "!");
        over = true;
        for (Player p : players) {
            Seat s = st(p);
            Set<String> feats = new HashSet<>();
            if (show && s.won) {
                if (HoldemHand.category(score.get(p)) >= 7) feats.add("quads");
                if (HoldemHand.category(score.get(p)) == 8) feats.add("sflush");
            }
            String mine = s.folded ? "폴드" : s.hand == null ? "" : s.hand;
            settle(p, s.before, s.won ? reason : mine + (mine.isEmpty() ? "" : " · ") + "승자 " + w0.name + " (" + reason + ")", feats);
        }
        say(String.join(", ", winners.stream().map(p -> p.name).toList()) + " 님 승리 (" + reason + ") · 5초 뒤 다음 판");
        broadcastState();
    }

    /* ---------- 보이는 상태 ---------- */

    @Override
    protected Map<String, Object> view(Player me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("game", type.code);
        v.put("stake", stake);
        v.put("over", over);
        v.put("phase", phase);
        v.put("turn", turnP == null ? -1 : turnP.seat);
        v.put("msg", msg);
        // me == null: 관전 (공개 전에는 누구의 패도 보이지 않는다)
        v.put("mySeat", me == null ? 0 : me.seat);
        v.put("spectator", me == null);
        v.put("watchers", watchers());
        List<TCard> b = List.copyOf(board);
        v.put("board", TCard.ids(b));
        v.put("pot", potView);
        v.put("button", button);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            Map<String, Object> m = p.brief();
            Seat s = seats.getOrDefault(p, new Seat());
            boolean face = p == me || (reveal && !s.folded);
            List<TCard> cs = List.copyOf(s.cards);
            m.put("cards", cs.stream().map(c -> face ? c.id() : -1).toList());
            m.put("stack", s.stack);
            m.put("bet", s.bet);
            m.put("folded", s.folded);
            m.put("allin", s.allin);
            m.put("won", s.won);
            m.put("delta", over ? p.money - s.before : null);
            m.put("lastAct", s.lastAct);
            m.put("hand", face && cs.size() == 2 && b.size() >= 3 ? HoldemHand.name(with(b, cs.get(0), cs.get(1))) : null);
            out.add(m);
        }
        v.put("seats", out);
        return v;
    }
}
