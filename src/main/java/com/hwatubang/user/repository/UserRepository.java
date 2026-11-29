package com.hwatubang.user.repository;

import com.hwatubang.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    List<User> findTop10ByAdminFalseAndBannedFalseOrderByMoneyDesc();

    /** 친구 찾기: 닉네임 일부로 */
    @Query("select u from User u where lower(u.nickname) like lower(concat('%', :q, '%')) order by u.nickname")
    List<User> searchByNickname(@Param("q") String q, Pageable page);

    /** 승률 순위 후보: 화투(맞고·고스톱·섯다) 합쳐 n판 이상. 트럼프는 승률 성격이 달라 섞지 않는다 */
    @Query("select u from User u where u.admin = false and u.banned = false and "
            + "(u.matgoW + u.matgoL + u.gostopW + u.gostopL + u.seotdaW + u.seotdaL) >= :n")
    List<User> withGamesAtLeast(@Param("n") int n);

    /** 관리자 검색. f: all · member · guest · banned · admin */
    @Query("select u from User u where "
            + "(lower(u.username) like lower(concat('%', :q, '%')) or lower(u.nickname) like lower(concat('%', :q, '%'))) "
            + "and (:f = 'all' or (:f = 'member' and u.guest = false) or (:f = 'guest' and u.guest = true) "
            + "or (:f = 'banned' and u.banned = true) or (:f = 'admin' and u.admin = true))")
    Page<User> search(@Param("q") String q, @Param("f") String f, Pageable page);

    @Query("select coalesce(sum(u.money), 0) from User u where u.admin = false")
    long totalMoney();

    long countByBannedTrue();

    long countByCreatedAtAfter(java.time.Instant t);

    long countByGuestFalse();

    @Modifying
    @Query("update User u set u.money = case when u.money + :d < 0 then 0 else u.money + :d end where u.id = :id")
    int addMoney(@Param("id") Long id, @Param("d") long delta);

    /** 출석 보상: 오늘 아직 받지 않았을 때만 한 번에 바꾼다 (두 번 눌러도 한 번만 지급) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.dailyDate = :today, u.dailyStreak = :streak, u.money = u.money + :reward "
            + "where u.id = :id and (u.dailyDate is null or u.dailyDate <> :today)")
    int claimDaily(@Param("id") Long id, @Param("today") java.time.LocalDate today,
                   @Param("streak") int streak, @Param("reward") long reward);

    @Modifying
    @Query("update User u set u.matgoW = u.matgoW + :w, u.matgoL = u.matgoL + :l where u.id = :id")
    int recordMatgo(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.gostopW = u.gostopW + :w, u.gostopL = u.gostopL + :l where u.id = :id")
    int recordGostop(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.seotdaW = u.seotdaW + :w, u.seotdaL = u.seotdaL + :l where u.id = :id")
    int recordSeotda(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.blackjackW = u.blackjackW + :w, u.blackjackL = u.blackjackL + :l where u.id = :id")
    int recordBlackjack(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.baccaratW = u.baccaratW + :w, u.baccaratL = u.baccaratL + :l where u.id = :id")
    int recordBaccarat(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.holdemW = u.holdemW + :w, u.holdemL = u.holdemL + :l where u.id = :id")
    int recordHoldem(@Param("id") Long id, @Param("w") int w, @Param("l") int l);
}
