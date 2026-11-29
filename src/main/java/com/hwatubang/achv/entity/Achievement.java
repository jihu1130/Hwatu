package com.hwatubang.achv.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** 한 사람이 얻은 업적 하나 */
@Entity
@Table(name = "user_achievements", uniqueConstraints = @UniqueConstraint(name = "uk_user_achv", columnNames = {"userId", "code"}))
public class Achievement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long userId;

    @Column(nullable = false, length = 20)
    public String code;

    @Column(nullable = false)
    public Instant createdAt;
}
