package com.hwatubang.record.repository;

import com.hwatubang.record.entity.GameRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface GameRecordRepository extends JpaRepository<GameRecord, Long> {
    List<GameRecord> findTop50ByUserIdOrderByIdDesc(Long userId);

    @Query("select coalesce(sum(r.delta), 0) from GameRecord r where r.userId = :uid and r.createdAt >= :since")
    long sumDeltaSince(@Param("uid") Long userId, @Param("since") Instant since);

    @Query("select count(r) from GameRecord r where r.userId = :uid and r.createdAt >= :since")
    long countSince(@Param("uid") Long userId, @Param("since") Instant since);

    @Query("select count(r) from GameRecord r where r.userId = :uid and r.createdAt >= :since and r.win = true")
    long winsSince(@Param("uid") Long userId, @Param("since") Instant since);

    /** [userId, 합계] 기간 안 수익 많은 순 */
    @Query("select r.userId, sum(r.delta) from GameRecord r where r.createdAt >= :since group by r.userId order by sum(r.delta) desc")
    List<Object[]> weekly(@Param("since") Instant since, org.springframework.data.domain.Pageable page);

    /** [userId, 최고] 기간 안 한 판 최고 수익 순 */
    @Query("select r.userId, max(r.delta) from GameRecord r where r.createdAt >= :since group by r.userId order by max(r.delta) desc")
    List<Object[]> best(@Param("since") Instant since, org.springframework.data.domain.Pageable page);

    @Modifying
    @Query("delete from GameRecord r where r.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
