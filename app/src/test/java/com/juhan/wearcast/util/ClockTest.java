package com.juhan.wearcast.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 시연 모드 "날짜 하루 넘기기" (Clock 날짜 오프셋) 테스트 */
public class ClockTest {

    @After
    public void reset() {
        Clock.setOffsetDays(0); // 다른 테스트에 영향이 없게 되돌린다
    }

    @Test
    public void 오프셋_하루면_today가_하루_뒤() {
        LocalDate realToday = LocalDate.now(Clock.SEOUL);
        Clock.setOffsetDays(1);
        assertEquals(1, Clock.getOffsetDays());
        // 자정 직전에 돌려도 틀리지 않게, 실제 오늘 +1 또는 +2(그사이 자정이 지남)를 허용한다
        LocalDate shifted = Clock.today();
        assertTrue(shifted.equals(realToday.plusDays(1)) || shifted.equals(realToday.plusDays(2)));
    }

    @Test
    public void 오프셋은_날짜만_바꾸고_시각은_그대로() {
        LocalDateTime real = LocalDateTime.now(Clock.SEOUL);
        Clock.setOffsetDays(3);
        Duration gap = Duration.between(real.plusDays(3), Clock.now());
        assertTrue(gap.toMinutes() < 1); // 같은 시각, 날짜만 3일 뒤
    }

    @Test
    public void 오프셋_0이면_실제_날짜() {
        Clock.setOffsetDays(0);
        LocalDate before = LocalDate.now(Clock.SEOUL);
        LocalDate today = Clock.today();
        assertTrue(today.equals(before) || today.equals(before.plusDays(1)));
    }
}
