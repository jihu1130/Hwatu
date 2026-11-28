package com.hwatubang.achv;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AchievementRepository extends JpaRepository<Achievement, Long> {
    List<Achievement> findByUserId(Long userId);

    boolean existsByUserIdAndCode(Long userId, String code);
}
