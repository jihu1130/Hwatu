package com.hwatubang.game;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** 바카라: 8벌. 플레이어 1배 · 뱅커 0.95배 · 타이 8배 · 페어 11배. 타이면 플레이어·뱅커에 건 돈은 돌려준다 */
public class BaccaratRoom extends TableRoom {
    private static final long BET_MS = 20_000;
    private static final int DECKS = 8, HISTORY = 60;
    /** 베팅 칸: 플레이어, 뱅커, 타이, 플레이어 페어, 뱅커 페어 */
    static final List<String> SPOTS = List.of("p", "b", "t", "pp", "bp");
    private static final Map<String, String> NAME = Map.of("p", "플레이어", "b", "뱅커", "t", "타이", "pp", "플레이어 페어", "bp", "뱅커 페어");

    private static final class Seat {
        Map<String, Long> bets = Map.of();
        long before;
        boolean decided;
    }

    private List<TCard> shoe = new ArrayList<>();
    private final List<TCard> player = new ArrayList<>(), banker = new ArrayList<>();
    private final Map<Player, Seat> seats = new ConcurrentHashMap<>();
    /** 지난 결과: {w: p·b·t, pp, bp} */
    private final List<Map<String, Object>> history = new CopyOnWriteArrayList<>();
    private String winner;

    public BaccaratRoom(long stake, List<Player> players, RoomHost host, String aiLevel) {
        super(GameType.BACCARAT, stake, players, host, aiLevel);
    }

    /* ---------- 규칙 ---------- */

    static int total(List<TCard> cs) {
        return cs.stream().mapToInt(TCard::bac).sum() % 10;
    }

    /**
     * 뱅커가 세 번째 장을 받는가.
     * @param third 플레이어의 세 번째 장 값(0~9). 받지 않았으면 -1
     */
    static boolean bankerDraws(int bank, int third) {
        if (third < 0) return bank <= 5;
        return switch (bank) {
            case 0, 1, 2 -> true;
            case 3 -> third != 8;
            case 4 -> third >= 2 && third <= 7;
            case 5 -> third >= 4 && third <= 7;
            case 6 -> third == 6 || third == 7;
            default -> false;
        };
    }

    /** 돌려줄 돈 (건 돈 포함) */
    static long payout(Map<String, Long> bets, String winner, boolean pp, boolean bp) {
        long v = 0;
        for (var e : bets.entrySet()) {
            long b = e.getValue();
            v += switch (e.getKey()) {
                case "p" -> winner.equals("p") ? b * 2 : winner.equals("t") ? b : 0;
                case "b" -> winner.equals("b") ? b + b * 95 / 100 : winner.equals("t") ? b : 0;
                case "t" -> winner.equals("t") ? b * 9 : 0;
                case "pp" -> pp ? b * 12 : 0;
                case "bp" -> bp ? b * 12 : 0;
                default -> 0;
            };
        }
        return v;
    }

    /** 브라우저가 보낸 베팅을 확인한다. 하나라도 이상하면 빈 것 (이번 판 쉼) */
    Map<String, Long> cleanBets(JsonNode r, long money) {
        Map<String, Long> out = new LinkedHashMap<>();
        long sum = 0;
        for (String k : SPOTS) {
            long raw = r == null ? 0 : r.path("bets").path(k).asLong(0);
            if (raw == 0) continue;
            long b = validBet(raw, money);
            if (b == 0) return Map.of();
            out.put(k, b);
            sum += b;
        }
        if (sum > money || (out.containsKey("p") && out.containsKey("b"))) return Map.of();
        return out;
    }

    private static boolean pair(List<TCard> cs) {
        return cs.get(0).rank() == cs.get(1).rank();
    }

    private TCard draw() {
        return shoe.remove(shoe.size() - 1);
    }

    /* ---------- 진행 ---------- */

    @Override
    protected void round() throws InterruptedException {
        over = false;
        winner = null;
        player.clear();
        banker.clear();
        seats.clear();
        if (shoe.size() < 52) {
            shoe = TCard.shoe(DECKS);
            history.clear();
        }
        for (Player p : players) {
            Seat s = new Seat();
            s.before = p.money;
            seats.put(p, s);
            if (p.ai) aiBet(p);
        }
        say("베팅하세요");
        broadcastState();
        askAll(players, "bac", p -> Map.of("stake", stake, "max", stake * MAX_UNITS, "money", p.money), BET_MS, (p, r) -> {
            place(p, cleanBets(noted(p, r), p.money));
            broadcastState();
        });
        if (seats.values().stream().allMatch(s -> s.bets.isEmpty())) {
            over = true;
            say("건 사람이 없어 이번 판은 쉽니다");
            broadcastState();
            return;
        }
        say("카드를 엽니다");
        for (int k = 0; k < 2; k++) {
            deal(player);
            deal(banker);
        }
        int pt = total(player), bt = total(banker);
        if (pt < 8 && bt < 8) {
            int third = -1;
            if (pt <= 5) {
                say("플레이어가 한 장 더 받습니다");
                deal(player);
                third = player.get(2).bac();
            }
            if (bankerDraws(bt, third)) {
                say("뱅커가 한 장 더 받습니다");
                deal(banker);
            }
        }
        finish();
    }

    private void place(Player p, Map<String, Long> bets) {
        Seat s = seats.get(p);
        s.bets = bets;
        s.decided = true;
        p.money -= bets.values().stream().mapToLong(x -> x).sum();
    }

    private void aiBet(Player p) {
        Map<String, Long> b = new LinkedHashMap<>();
        b.put(Deck.RND.nextBoolean() ? "b" : "p", stake * (1 + Deck.RND.nextInt(3)));
        if (Deck.RND.nextDouble() < ("초보".equals(p.level) ? 0.25 : 0.06)) b.put("t", stake);
        place(p, b);
    }

    private void deal(List<TCard> to) throws InterruptedException {
        broadcastState();
        pause(450);
        to.add(draw());
        broadcastState();
        pause(650);
    }

    private void finish() throws InterruptedException {
        int pt = total(player), bt = total(banker);
        String w = pt > bt ? "p" : pt < bt ? "b" : "t";
        boolean pp = pair(player), bp = pair(banker);
        winner = w;
        history.add(Map.of("w", w, "pp", pp, "bp", bp));
        while (history.size() > HISTORY) history.remove(0);
        String head = (w.equals("t") ? "타이" : NAME.get(w) + " 승") + " (" + pt + " 대 " + bt + ")";
        say(head);
        broadcastState();
        fx(w.equals("t") ? "타이!" : NAME.get(w) + " 승!");
        over = true;
        for (Player p : players) {
            Seat s = seats.get(p);
            if (s.bets.isEmpty()) continue;
            p.money += payout(s.bets, w, pp, bp);
            String mine = String.join(" · ", s.bets.keySet().stream().map(NAME::get).toList());
            settle(p, s.before, head + " · " + mine + "에 베팅",
                    w.equals("t") && s.bets.containsKey("t") ? Set.of("bactie") : Set.of());
        }
        say(head + (pp ? " · 플레이어 페어" : "") + (bp ? " · 뱅커 페어" : "") + " · 5초 뒤 다음 판");
        broadcastState();
    }

    /* ---------- 보이는 상태 ---------- */

    @Override
    protected Map<String, Object> view(Player me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("game", type.code);
        v.put("stake", stake);
        v.put("over", over);
        v.put("turn", -1);
        v.put("msg", msg);
        v.put("mySeat", me == null ? 0 : me.seat);
        v.put("spectator", me == null);
        v.put("watchers", watchers());
        List<TCard> pc = List.copyOf(player), bc = List.copyOf(banker);
        v.put("player", TCard.ids(pc));
        v.put("banker", TCard.ids(bc));
        v.put("playerTotal", pc.isEmpty() ? null : total(pc));
        v.put("bankerTotal", bc.isEmpty() ? null : total(bc));
        v.put("winner", winner);
        v.put("history", List.copyOf(history));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Player p : List.copyOf(players)) {
            Map<String, Object> m = p.brief();
            Seat s = seats.get(p);
            m.put("bets", s == null ? Map.of() : s.bets);
            m.put("decided", s != null && s.decided);
            m.put("delta", over && s != null && !s.bets.isEmpty() ? p.money - s.before : null);
            out.add(m);
        }
        v.put("seats", out);
        return v;
    }
}
