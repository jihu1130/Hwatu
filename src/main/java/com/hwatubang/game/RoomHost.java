package com.hwatubang.game;

import java.util.List;

/** 방이 바깥(매칭, DB)에 알리는 일 */
public interface RoomHost {
    /**
     * 판이 끝났을 때: 사람 플레이어의 머니 변화를 DB에 반영하고 전적과 최근 판 기록을 남긴다.
     * @param note 기록에 남길 결과 설명 (예: 38광땡, 피박)
     */
    void persist(Player p, Room room, boolean win, String note, java.util.Set<String> feats);

    default void persist(Player p, Room room, boolean win, String note) {
        persist(p, room, win, note, java.util.Set.of());
    }

    /** 사람이 방에서 빠졌다 (나가기, 머니 부족) */
    void detach(Player p, Room room);

    void roomClosed(Room room);

    /** 섯다 패 지정 권한이 있는 사람인가 (판마다 DB에서 새로 확인) */
    default boolean canDeal(Long userId) {
        return false;
    }

    /** 패를 지정한 판을 관리자 기록에 남긴다 */
    default void logDeal(Room room, Player dealer, List<java.util.Map<String, Object>> seats) {
    }
}
