package com.hwatubang.user;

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

    @Modifying
    @Query("update User u set u.matgoW = u.matgoW + :w, u.matgoL = u.matgoL + :l where u.id = :id")
    int recordMatgo(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.gostopW = u.gostopW + :w, u.gostopL = u.gostopL + :l where u.id = :id")
    int recordGostop(@Param("id") Long id, @Param("w") int w, @Param("l") int l);

    @Modifying
    @Query("update User u set u.seotdaW = u.seotdaW + :w, u.seotdaL = u.seotdaL + :l where u.id = :id")
    int recordSeotda(@Param("id") Long id, @Param("w") int w, @Param("l") int l);
}
