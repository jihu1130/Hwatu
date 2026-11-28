package com.hwatubang.game;

import java.util.List;
import java.util.Set;

public final class AiFactory {
    private static final List<String> NAMES = List.of("동네고수", "화투신동", "송학선생", "비광아재", "홍단언니", "청단총각", "쌍피수집가", "뻑쟁이",
            "쪽의달인", "오동나무", "단풍놀이", "국진이", "공산명월", "매조새", "흑싸리", "난초향기", "모란꽃", "멧돼지사냥꾼", "피박조심", "광팔이", "삼팔광땡", "땡잡이");
    private static final List<String> AVATARS = List.of("🐯", "🦊", "🐻", "🐼", "🐸", "🐵", "🐰", "🐨", "🦉", "🐲", "🐱", "🐶", "🦁", "🐮", "🐷", "🐔");

    private AiFactory() {}

    public static final List<String> LEVELS = List.of("초보", "중수", "고수");

    public static Player make(long stake, Set<String> used) {
        return make(stake, used, null);
    }

    /** @param want 원하는 실력 (초보·중수·고수). null이면 섞어서 */
    public static Player make(long stake, Set<String> used, String want) {
        String name;
        do {
            name = NAMES.get(Deck.RND.nextInt(NAMES.size()));
        } while (used.contains(name));
        used.add(name);
        double r = Deck.RND.nextDouble();
        String level = want != null && LEVELS.contains(want) ? want : r < 0.3 ? "초보" : r < 0.75 ? "중수" : "고수";
        long money = Math.round(stake * Deck.rand(250, 1200) / 100) * 100;
        int winRate = (int) Math.round(switch (level) {
            case "초보" -> Deck.rand(35, 47);
            case "중수" -> Deck.rand(46, 55);
            default -> Deck.rand(54, 66);
        });
        return new Player(null, name, AVATARS.get(Deck.RND.nextInt(AVATARS.size())), level, true, winRate, money);
    }
}
