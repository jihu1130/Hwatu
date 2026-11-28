package com.hwatubang.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 고/스톱 예측: '지금 고를 하면 이길 확률'을 남은 판을 여러 번 미리 돌려 본다.
 * 고르는 사람이 아는 것(자기 손패, 바닥, 모두가 먹은 패)만 쓰고,
 * 모르는 패(상대 손패와 더미)는 판마다 새로 섞어서 나눈다. 그래서 실제 상대 패를 엿보지 않는다.
 * 미리 돌릴 때는 모두 AI처럼 두고, 고를 한 사람은 다음에 점수가 나면 스톱하며,
 * 상대는 점수가 나면 스톱한다고 본다.
 */
public final class GoStopSim {
    public static final int RUNS = 400;

    /** 퍼센트 (합이 100) */
    public record Odds(int win, int lose, int nagari, int runs) {}

    private static final int WIN = 0, LOSE = 1, NAGARI = 2;

    private GoStopSim() {}

    /**
     * @param players  지금 자리 (손패·먹은 패·고 횟수·뻑 횟수 포함)
     * @param me       고/스톱을 고르는 사람
     * @param myScore  지금 점수 (고를 하면 이 점수가 lastGo가 된다)
     */
    public static Odds ifGo(List<Player> players, Player me, List<Card> floor, int deckSize,
                            Map<Integer, Integer> ppeokOwner, int winScore, int myScore) {
        int n = players.size();
        Set<Integer> known = new HashSet<>();
        for (Card c : me.hand) known.add(c.id());
        for (Card c : floor) known.add(c.id());
        for (Player p : players) for (Card c : p.captured) known.add(c.id());
        List<Card> unknown = new ArrayList<>();
        for (Card c : Deck.CARDS) if (!known.contains(c.id())) unknown.add(c);

        int[] need = new int[n];
        int needTotal = deckSize;
        for (Player p : players) {
            if (p == me) continue;
            need[p.seat] = (int) p.hand.stream().filter(c -> !c.bomb()).count();
            needTotal += need[p.seat];
        }
        // 셈이 맞지 않으면(있어서는 안 되지만) 예측하지 않는다
        if (needTotal != unknown.size()) return null;

        int[] tally = new int[3];
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int run = 0; run < RUNS; run++) {
            List<Card> pool = new ArrayList<>(unknown);
            java.util.Collections.shuffle(pool, r);
            S s = new S(n, winScore, r);
            int k = 0;
            for (Player p : players) {
                List<Card> h = new ArrayList<>();
                if (p == me) h.addAll(p.hand);
                else {
                    for (Card c : p.hand) if (c.bomb()) h.add(c);
                    for (int i = 0; i < need[p.seat]; i++) h.add(pool.get(k++));
                }
                s.hand[p.seat] = h;
                s.cap[p.seat] = new ArrayList<>(p.captured);
                s.lastGo[p.seat] = p == me ? myScore : p.lastGo;
                s.ppeok[p.seat] = p.ppeok;
                s.guk[p.seat] = p.gukPi;
            }
            s.floor = new ArrayList<>(floor);
            s.deck = new ArrayList<>(pool.subList(k, pool.size()));
            s.owner = new HashMap<>(ppeokOwner);
            int res = s.play((me.seat + 1) % n, me.seat);
            tally[res]++;
        }
        int win = Math.round(tally[WIN] * 100f / RUNS);
        int lose = Math.round(tally[LOSE] * 100f / RUNS);
        return new Odds(win, lose, Math.max(0, 100 - win - lose), RUNS);
    }

    /** 미리 돌려 보는 판 하나 */
    private static final class S {
        final int n, winScore;
        final ThreadLocalRandom r;
        final List<Card>[] hand, cap;
        final int[] lastGo, ppeok;
        final Boolean[] guk;
        List<Card> floor, deck;
        Map<Integer, Integer> owner;
        int bombSeq = 1000;

        @SuppressWarnings("unchecked")
        S(int n, int winScore, ThreadLocalRandom r) {
            this.n = n;
            this.winScore = winScore;
            this.r = r;
            hand = new List[n];
            cap = new List[n];
            lastGo = new int[n];
            ppeok = new int[n];
            guk = new Boolean[n];
        }

        int play(int turn, int me) {
            while (true) {
                List<Card> h = hand[turn];
                if (h.isEmpty()) return NAGARI;
                turn(turn);
                if (ppeok[turn] >= 3) return turn == me ? WIN : LOSE;
                int sc = GoStopScore.of(cap[turn], guk[turn]).total();
                if (sc >= winScore && sc > lastGo[turn]) return turn == me ? WIN : LOSE;
                boolean allEmpty = true;
                for (List<Card> x : hand) if (!x.isEmpty()) allEmpty = false;
                if (allEmpty) return NAGARI;
                turn = (turn + 1) % n;
            }
        }

        List<Card> floorOf(int m) {
            List<Card> o = new ArrayList<>(3);
            for (Card c : floor) if (c.month() == m) o.add(c);
            return o;
        }

        int monthCount(List<Card> h, int m) {
            int k = 0;
            for (Card c : h) if (!c.bomb() && c.month() == m) k++;
            return k;
        }

        static int val(Card c) {
            return switch (c.type()) {
                case 'G' -> c.bi() ? 12 : 20;
                case 'Y' -> c.godori() ? 12 : c.gukjin() ? 9 : 8;
                case 'T' -> "plain".equals(c.tti()) ? 5 : 8;
                case 'P' -> c.pv() * 4;
                default -> 0;
            };
        }

        /** 실제 방의 AI와 같은 기준으로 낼 패를 고른다 (흔들기는 승패에 상관없어서 뺀다) */
        void turn(int p) {
            List<Card> h = hand[p];
            for (Card c : h) {
                if (!c.bomb() && monthCount(h, c.month()) == 3 && floorOf(c.month()).size() == 1) {
                    play(p, c, true);
                    return;
                }
            }
            Card best = null;
            double bs = -1e9;
            for (Card c : h) {
                double s;
                if (c.bomb()) s = 1;
                else {
                    List<Card> m = floorOf(c.month());
                    if (m.size() == 3) s = 14 + val(c) + m.stream().mapToInt(S::val).sum();
                    else if (!m.isEmpty()) s = 4 + val(c) + m.stream().mapToInt(S::val).max().orElse(0);
                    else s = -val(c) * 0.5 - (monthCount(h, c.month()) >= 2 ? 4 : 0);
                }
                s += r.nextDouble(-4, 4);
                if (s > bs) {
                    bs = s;
                    best = c;
                }
            }
            play(p, best, false);
        }

        static Card pick(List<Card> two) {
            return val(two.get(0)) >= val(two.get(1)) ? two.get(0) : two.get(1);
        }

        /** GoStopRoom.playTurn 과 같은 규칙 (화면 연출 없이) */
        void play(int p, Card c, boolean bomb) {
            List<Card> take = new ArrayList<>();
            int steal = 0;
            hand[p].remove(c);
            String mode;
            List<Card> pre = List.of();
            if (c.bomb()) mode = "pass";
            else if (bomb) {
                mode = "bomb";
                List<Card> rest = new ArrayList<>();
                for (Card x : hand[p]) if (!x.bomb() && x.month() == c.month()) rest.add(x);
                hand[p].removeAll(rest);
                floor.add(c);
                floor.addAll(rest);
                steal++;
                hand[p].add(Card.bombCard(bombSeq++));
                hand[p].add(Card.bombCard(bombSeq++));
            } else {
                pre = floorOf(c.month());
                floor.add(c);
                mode = switch (pre.size()) {
                    case 0 -> "alone";
                    case 1 -> "one";
                    case 2 -> "two";
                    default -> "three";
                };
            }
            if (mode.equals("bomb") || mode.equals("three")) {
                List<Card> g = floorOf(c.month());
                take.addAll(g);
                floor.removeAll(g);
                if (mode.equals("three")) steal += ppeokEat(p, c.month());
            }
            if (!deck.isEmpty()) {
                Card f = deck.remove(0);
                List<Card> before = floorOf(f.month());
                floor.add(f);
                if (!c.bomb() && f.month() == c.month() && (mode.equals("alone") || mode.equals("one") || mode.equals("two"))) {
                    switch (mode) {
                        case "alone" -> {
                            take.add(c);
                            take.add(f);
                            floor.remove(c);
                            floor.remove(f);
                            steal++;
                        }
                        case "one" -> {
                            owner.put(c.month(), p);
                            ppeok[p]++;
                        }
                        default -> {
                            List<Card> g = floorOf(c.month());
                            take.addAll(g);
                            floor.removeAll(g);
                            steal++;
                        }
                    }
                    mode = "done";
                } else if (before.size() == 1) {
                    take.add(f);
                    take.add(before.get(0));
                    floor.remove(f);
                    floor.remove(before.get(0));
                } else if (before.size() == 2) {
                    Card pk = pick(before);
                    take.add(f);
                    take.add(pk);
                    floor.remove(f);
                    floor.remove(pk);
                } else if (before.size() == 3) {
                    take.add(f);
                    take.addAll(before);
                    floor.remove(f);
                    floor.removeAll(before);
                    steal += ppeokEat(p, f.month());
                }
            }
            if (mode.equals("one")) {
                take.add(c);
                take.add(pre.get(0));
                floor.remove(c);
                floor.remove(pre.get(0));
            } else if (mode.equals("two")) {
                Card pk = pick(pre);
                take.add(c);
                take.add(pk);
                floor.remove(c);
                floor.remove(pk);
            }
            if (floor.isEmpty() && !take.isEmpty()) {
                boolean more = !deck.isEmpty();
                for (List<Card> x : hand) if (!x.isEmpty()) more = true;
                if (more) steal++;
            }
            cap[p].addAll(take);
            for (int o = 0; o < n && steal > 0; o++) {
                if (o == p) continue;
                for (int k = 0; k < steal; k++) {
                    Card pc = takePi(cap[o]);
                    if (pc != null) cap[p].add(pc);
                }
            }
        }

        int ppeokEat(int p, int month) {
            Integer o = owner.remove(month);
            if (o == null) return 0;
            return o == p ? 2 : 1;
        }

        static Card takePi(List<Card> cap) {
            Card pick = null;
            for (Card c : cap) if (c.type() == 'P' && c.pv() == 1) { pick = c; break; }
            if (pick == null) for (Card c : cap) if (c.type() == 'P') { pick = c; break; }
            if (pick != null) cap.remove(pick);
            return pick;
        }
    }
}
