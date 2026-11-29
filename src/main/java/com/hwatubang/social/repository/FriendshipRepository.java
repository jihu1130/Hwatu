package com.hwatubang.social.repository;

import com.hwatubang.social.entity.Friendship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;


public interface FriendshipRepository extends JpaRepository<Friendship, Long> {
    /** 이 사람이 끼어 있는 모든 관계 (친구 · 받은 요청 · 보낸 요청) */
    @Query("select f from Friendship f where f.requesterId = :u or f.addresseeId = :u")
    List<Friendship> involving(@Param("u") Long userId);

    /** 두 사람 사이의 관계 (어느 쪽이 요청했든) */
    @Query("select f from Friendship f where (f.requesterId = :a and f.addresseeId = :b) or (f.requesterId = :b and f.addresseeId = :a)")
    Optional<Friendship> between(@Param("a") Long a, @Param("b") Long b);
}
