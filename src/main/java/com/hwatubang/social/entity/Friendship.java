package com.hwatubang.social.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** 친구 관계 한 쌍. 요청한 사람 → 받은 사람. 받은 사람이 수락하면 accepted */
@Entity
@Table(name = "friendships",
        uniqueConstraints = @UniqueConstraint(name = "uk_friend_pair", columnNames = {"requesterId", "addresseeId"}),
        indexes = {@Index(name = "idx_friend_req", columnList = "requesterId"), @Index(name = "idx_friend_addr", columnList = "addresseeId")})
public class Friendship {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long requesterId;

    @Column(nullable = false)
    public Long addresseeId;

    public boolean accepted;

    @Column(nullable = false)
    public Instant createdAt;

    public Long other(Long me) {
        return me.equals(requesterId) ? addresseeId : requesterId;
    }
}
