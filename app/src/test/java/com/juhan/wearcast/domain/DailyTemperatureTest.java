package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZonedDateTime;

public class DailyTemperatureTest {

    private static long seoulEpoch(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, DailyTemperature.SEOUL)
                .toEpochSecond();
    }

    @Test
    public void 오늘_칸만_골라서_최저최고() {
        LocalDate today = LocalDate.of(2026, 11, 7);
        long[] times = {
                seoulEpoch(2026, 11, 7, 15),
                seoulEpoch(2026, 11, 7, 18),
                seoulEpoch(2026, 11, 7, 21),
                seoulEpoch(2026, 11, 8, 0),  // 내일 → 제외
                seoulEpoch(2026, 11, 8, 6),  // 내일 → 제외
        };
        double[] temps = {16, 12, 9, 3, -1};

        DailyTemperature.Range range = DailyTemperature.todayRange(14, times, temps, today);

        assertEquals(9, range.min, 0.001);
        assertEquals(16, range.max, 0.001);
    }

    @Test
    public void 현재_기온도_포함() {
        LocalDate today = LocalDate.of(2026, 11, 7);
        long[] times = {seoulEpoch(2026, 11, 7, 21)};
        double[] temps = {10};

        DailyTemperature.Range range = DailyTemperature.todayRange(18, times, temps, today);

        assertEquals(10, range.min, 0.001);
        assertEquals(18, range.max, 0.001);
    }

    @Test
    public void UTC가_아니라_한국_날짜로_나눈다() {
        // 한국 11/8 03시 = UTC 11/7 18시. UTC로 날짜를 보면 오늘(11/7)로 잘못 들어간다.
        LocalDate today = LocalDate.of(2026, 11, 7);
        long[] times = {seoulEpoch(2026, 11, 8, 3)};
        double[] temps = {-5};

        DailyTemperature.Range range = DailyTemperature.todayRange(10, times, temps, today);

        assertEquals(10, range.min, 0.001);
        assertEquals(10, range.max, 0.001);
    }
}
