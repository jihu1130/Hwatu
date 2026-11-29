package com.hwatubang.user;

import com.hwatubang.user.entity.User;
import com.hwatubang.user.service.UserService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DailyInfoTest {
    private static User user(java.time.LocalDate last, int streak) {
        User u = new User();
        u.dailyDate = last;
        u.dailyStreak = streak;
        return u;
    }

    @Test
    void firstTime() {
        Map<String, Object> d = UserService.dailyInfo(user(null, 0));
        assertEquals(false, d.get("claimed"));
        assertEquals(0, d.get("streak"));
        assertEquals(1, d.get("day"));
        assertEquals(100_000L, d.get("reward"));
    }

    @Test
    void continuesFromYesterday() {
        Map<String, Object> d = UserService.dailyInfo(user(UserService.today().minusDays(1), 6));
        assertEquals(false, d.get("claimed"));
        assertEquals(7, d.get("day"));
        assertEquals(500_000L, d.get("reward"));
    }

    @Test
    void cycleRestartsAfterSeventhDay() {
        Map<String, Object> d = UserService.dailyInfo(user(UserService.today().minusDays(1), 7));
        assertEquals(1, d.get("day"));
        assertEquals(7, d.get("streak"));
    }

    @Test
    void claimedTodayShowsTodaysDay() {
        Map<String, Object> d = UserService.dailyInfo(user(UserService.today(), 9));
        assertEquals(true, d.get("claimed"));
        assertEquals(2, d.get("day"));
    }

    @Test
    void missedDayResets() {
        Map<String, Object> d = UserService.dailyInfo(user(UserService.today().minusDays(2), 5));
        assertEquals(0, d.get("streak"));
        assertEquals(1, d.get("day"));
    }
}
