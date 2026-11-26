package com.hwatubang.game;

/** 방이 바깥(매칭, DB)에 알리는 일 */
public interface RoomHost {
    /** 사람 플레이어의 머니 변화를 DB에 반영하고, win이 null이 아니면 전적도 남긴다 */
    void persist(Player p, GameType type, Boolean win);

    /** 사람이 방에서 빠졌다 (나가기, 머니 부족) */
    void detach(Player p, Room room);

    void roomClosed(Room room);
}
