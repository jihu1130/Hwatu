package com.hwatubang.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 40)
    public String username;

    @Column(nullable = false)
    public String passwordHash;

    @Column(nullable = false, length = 20)
    public String nickname;

    @Column(nullable = false, length = 8)
    public String avatar;

    public long money;
    public boolean guest;
    public int matgoW, matgoL, gostopW, gostopL, seotdaW, seotdaL;

    /* 트럼프 존 전적 (이미 있는 사용자에게는 0). columnDefinition에 default를 적으면 열에 더하는 쿼리의 cast에 그 글자가 섞여 실패한다 */
    @Column(nullable = false)
    @ColumnDefault("0")
    public int blackjackW;
    @Column(nullable = false)
    @ColumnDefault("0")
    public int blackjackL;
    @Column(nullable = false)
    @ColumnDefault("0")
    public int baccaratW;
    @Column(nullable = false)
    @ColumnDefault("0")
    public int baccaratL;
    @Column(nullable = false)
    @ColumnDefault("0")
    public int holdemW;
    @Column(nullable = false)
    @ColumnDefault("0")
    public int holdemL;

    /** 관리자: 관리 화면과 /api/admin 을 쓸 수 있다. 순위에는 나오지 않는다 */
    @Column(nullable = false, columnDefinition = "boolean default false not null")
    public boolean admin;

    /** 섯다 패 지정 권한: 이 사람이 있는 섯다 방에서는 판마다 이 사람이 각 자리의 패를 정할 수 있다 */
    @Column(nullable = false, columnDefinition = "boolean default false not null")
    public boolean dealer;

    /** 정지된 계정: 로그인과 접속이 막힌다 */
    @Column(nullable = false, columnDefinition = "boolean default false not null")
    public boolean banned;
    public Instant createdAt;

    /** 출석 보상을 마지막으로 받은 날 (한국 날짜) */
    public java.time.LocalDate dailyDate;

    /** 출석 연속 일수 (마지막으로 받은 날 기준) */
    @Column(nullable = false, columnDefinition = "integer default 0 not null")
    public int dailyStreak;

    /** 칭호로 단 업적 코드 (없으면 null) */
    @Column(length = 20)
    public String title;

    /** 프로필 소개 한마디 (30자까지) */
    @Column(length = 120)
    public String bio;

    /** 아바타 테두리 코드 (없으면 null) */
    @Column(length = 12)
    public String frame;
}
