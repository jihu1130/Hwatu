package com.hwatubang.game;

import java.util.List;

/** 방이 바깥(매칭, DB)에 알리는 일 */
public interface RoomHost {
    /** 사람 플레이어의 머니 변화를 DB에 반영하고, win이 null이 아니면 전적도 남긴다 */
    void persist(Player p, GameType type, Boolean win);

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
