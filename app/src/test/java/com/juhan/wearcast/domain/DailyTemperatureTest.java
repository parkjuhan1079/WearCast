package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DailyTemperatureTest {

    private static final double DELTA = 0.001;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 7);

    private static LocalDateTime at(int hour) {
        return TODAY.atTime(hour, 0);
    }

    private static WeatherPoint point(LocalDateTime time, double temp) {
        return new WeatherPoint(time, temp, temp, 0, 0, null);
    }

    private static DailyTemperature.Record record(int hour, double temp) {
        return new DailyTemperature.Record(at(hour), temp);
    }

    @Test
    public void 아침에_열면_남은_예보만으로_하루_전체() {
        // 지금 8시: 현재(8시) + 오늘 예보 12·15·18·21시 (+ 내일 0시는 제외)
        List<WeatherPoint> remaining = Arrays.asList(
                point(at(8), 5), point(at(12), 13), point(at(15), 15),
                point(at(18), 10), point(at(21), 7), point(TODAY.plusDays(1).atStartOfDay(), 3));

        DailyTemperature.Result r =
                DailyTemperature.calculate(Collections.emptyList(), remaining, TODAY);

        assertTrue(r.wholeDay);
        assertEquals(5, r.min, DELTA);
        assertEquals(15, r.max, DELTA);
    }

    @Test
    public void 저녁에_열어도_아침과_낮_기록이_있으면_합친다() {
        // 버그 재현: 저녁 6시에 남은 예보만 보면 최저 6° / 최고 9°가 된다.
        List<DailyTemperature.Record> records = Arrays.asList(record(7, 4), record(13, 16));
        List<WeatherPoint> remaining = Arrays.asList(point(at(18), 9), point(at(21), 6));

        DailyTemperature.Result r = DailyTemperature.calculate(records, remaining, TODAY);

        assertTrue(r.wholeDay);
        assertEquals(4, r.min, DELTA);
        assertEquals(16, r.max, DELTA);
    }

    @Test
    public void 저녁에_처음_열면_남은_시간_최저최고() {
        List<WeatherPoint> remaining = Arrays.asList(
                point(at(18), 7), point(at(21), 6), point(TODAY.plusDays(1).atStartOfDay(), 3));

        DailyTemperature.Result r =
                DailyTemperature.calculate(Collections.emptyList(), remaining, TODAY);

        assertFalse(r.wholeDay);
        assertEquals(6, r.min, DELTA);
        assertEquals(7, r.max, DELTA);
    }

    @Test
    public void 낮_기록이_빠졌으면_남은_시간으로_보고_기록은_섞지_않는다() {
        // 아침 8시에만 열고 저녁 6시에 다시 열었다 → 낮 최고를 모르므로 "남은 시간"
        List<DailyTemperature.Record> records = Collections.singletonList(record(8, 3));
        List<WeatherPoint> remaining = Arrays.asList(point(at(18), 9), point(at(21), 6));

        DailyTemperature.Result r = DailyTemperature.calculate(records, remaining, TODAY);

        assertFalse(r.wholeDay);
        assertEquals(6, r.min, DELTA);
        assertEquals(9, r.max, DELTA);
    }

    @Test
    public void 다른_날짜_기록은_무시한다() {
        List<DailyTemperature.Record> records = Arrays.asList(
                new DailyTemperature.Record(TODAY.minusDays(1).atTime(14, 0), 30),
                record(7, 4), record(13, 12));
        List<WeatherPoint> remaining = Collections.singletonList(point(at(18), 8));

        DailyTemperature.Result r = DailyTemperature.calculate(records, remaining, TODAY);

        assertEquals(4, r.min, DELTA);
        assertEquals(12, r.max, DELTA);
    }

    @Test
    public void UTC가_아니라_한국_시간으로_바꾼다() {
        // UTC 11/7 18:00 = 한국 11/8 03:00. UTC 그대로 쓰면 9시간 어긋난다.
        long epoch = LocalDateTime.of(2026, 11, 7, 18, 0)
                .toEpochSecond(java.time.ZoneOffset.UTC);

        assertEquals(LocalDateTime.of(2026, 11, 8, 3, 0), WeatherAnalyzer.toSeoulTime(epoch));
    }
}
