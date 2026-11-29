package com.hwatubang.record.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/** 사람 한 명의 한 판 결과 (최근 판 기록) */
@Entity
@Table(name = "game_records", indexes = {
        @Index(name = "idx_game_records_user", columnList = "userId, id"),
        @Index(name = "idx_game_records_time", columnList = "createdAt")})
public class GameRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long userId;

    /** GameType.code (matgo · gostop · seotda · blackjack · baccarat · holdem) */
    @Column(nullable = false, length = 10)
    public String game;

    public long stake;
    /** 이 판에서 늘거나 준 머니 */
    public long delta;
    /** 판이 끝난 뒤 머니 */
    public long moneyAfter;
    public boolean win;
    /** 친구 방에서 한 판인가 */
    public boolean friend;

    /** 결과 설명 (예: 38광땡, 7점 · 2고, 피박) */
    @Column(length = 120)
    public String note;

    /** 함께한 사람들 (쉼표로 구분) */
    @Column(length = 200)
    public String others;

    @Column(nullable = false)
    public Instant createdAt;
}
