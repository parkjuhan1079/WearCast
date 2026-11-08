package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class WeatherAnalyzerTest {

    private static final double DELTA = 0.001;
    private static final LocalDate DAY = LocalDate.of(2026, 11, 7);

    /** 11월 7일 h시 m분 */
    private static LocalDateTime at(int hour, int minute) {
        return DAY.atTime(hour, minute);
    }

    /** 기온 = 체감으로 둔 간단한 점 (강수 0, 바람 0, 돌풍 없음) */
    private static WeatherPoint point(LocalDateTime time, double temp) {
        return new WeatherPoint(time, temp, temp, 0, 0, null);
    }

    private static WeatherPoint point(LocalDateTime time, double temp, double pop) {
        return new WeatherPoint(time, temp, temp, pop, 0, null);
    }

    // ───────────── 1시간 단위 보간 ─────────────

    @Test
    public void 보간_PLAN_예시_9시6도_12시15도() {
        // PLAN 4.1절 예: 9시 6°, 12시 15° → 10시 9°, 11시 12°
        WeatherPoint current = point(at(9, 0), 6);
        List<WeatherPoint> forecast = Arrays.asList(point(at(12, 0), 15));

        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, forecast);

        assertEquals(4, hourly.size());
        assertEquals(at(9, 0), hourly.get(0).time);
        assertEquals(6, hourly.get(0).temp, DELTA);
        assertEquals(at(10, 0), hourly.get(1).time);
        assertEquals(9, hourly.get(1).temp, DELTA);
        assertEquals(at(11, 0), hourly.get(2).time);
        assertEquals(12, hourly.get(2).temp, DELTA);
        assertEquals(15, hourly.get(3).temp, DELTA);
    }

    @Test
    public void 보간_현재가_정각이_아니면_분_단위_비율로() {
        // 9:30 6° → 12:00 11° (150분 동안 5° 오름)
        WeatherPoint current = point(at(9, 30), 6);
        List<WeatherPoint> forecast = Arrays.asList(point(at(12, 0), 11));

        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, forecast);

        // 9:30(현재), 10:00, 11:00, 12:00
        assertEquals(4, hourly.size());
        assertEquals(at(9, 30), hourly.get(0).time);
        assertEquals(7, hourly.get(1).temp, DELTA);   // 30/150 지점: 6 + 5×0.2
        assertEquals(9, hourly.get(2).temp, DELTA);   // 90/150 지점: 6 + 5×0.6
        assertEquals(11, hourly.get(3).temp, DELTA);
    }

    @Test
    public void 보간_지난_예보칸은_버린다() {
        WeatherPoint current = point(at(10, 0), 8);
        List<WeatherPoint> forecast = Arrays.asList(
                point(at(9, 0), 100),   // 이미 지난 칸 → 무시
                point(at(12, 0), 12));

        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, forecast);

        assertEquals(3, hourly.size()); // 10, 11, 12
        assertEquals(10, hourly.get(1).temp, DELTA);
    }

    @Test
    public void 보간_돌풍은_둘_다_있으면_보간_하나만_있으면_그_값() {
        WeatherPoint current = new WeatherPoint(at(9, 0), 10, 10, 0, 3, 6.0);
        WeatherPoint f1 = new WeatherPoint(at(12, 0), 10, 10, 0, 6, 9.0);
        WeatherPoint f2 = new WeatherPoint(at(15, 0), 10, 10, 0, 6, null);

        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, Arrays.asList(f1, f2));

        assertEquals(4, hourly.get(1).windSpeed, DELTA); // 10시: 3 → 6 의 1/3
        assertEquals(7.0, hourly.get(1).gust, DELTA);     // 10시: 6 → 9 의 1/3
        assertEquals(9.0, hourly.get(4).gust, DELTA);     // 13시: 한쪽만 있음 → 9
        assertNull(new WeatherPoint(at(0, 0), 0, 0, 0, 0, null).gust);
    }

    // ───────────── 활동 시간 자르기 ─────────────

    /** 11/7 h시부터 11/8 06시까지 1시간 간격, 기온 = 시각 순서대로 startTemp, startTemp-1, ... */
    private static List<WeatherPoint> hourlyFrom(int startHour, double startTemp) {
        List<WeatherPoint> list = new ArrayList<>();
        LocalDateTime t = at(startHour, 0);
        double temp = startTemp;
        while (!t.isAfter(DAY.plusDays(1).atTime(6, 0))) {
            list.add(point(t, temp));
            t = t.plusHours(1);
            temp -= 1;
        }
        return list;
    }

    @Test
    public void 활동시간_지난_시간은_뺀다() {
        // 활동 9~18시, 지금 14시 → 14, 15, 16, 17, 18시만
        List<WeatherPoint> hourly = hourlyFrom(14, 20);

        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(hourly, DAY,
                LocalTime.of(9, 0), LocalTime.of(18, 0), at(14, 0));

        assertNotNull(s);
        assertEquals(5, s.points.size());
        assertEquals(at(14, 0), s.points.get(0).time);
        assertEquals(at(18, 0), s.points.get(4).time);
        assertEquals(16, s.minTemp, DELTA);
        assertEquals(20, s.maxTemp, DELTA);
        assertEquals(4, s.tempRange(), DELTA);
    }

    @Test
    public void 활동시간_자정을_넘기면_다음날까지_이어서() {
        // 활동 22시~02시 (종료가 시작보다 이르면 다음 날로 본다), 지금 21시
        List<WeatherPoint> hourly = hourlyFrom(21, 10); // 21시 10°, 22시 9°, ... 02시 5°

        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(hourly, DAY,
                LocalTime.of(22, 0), LocalTime.of(2, 0), at(21, 0));

        assertNotNull(s);
        assertEquals(5, s.points.size()); // 22, 23, 0, 1, 2
        assertEquals(at(22, 0), s.points.get(0).time);
        assertEquals(DAY.plusDays(1).atTime(2, 0), s.points.get(4).time);
        assertEquals(5, s.minFeels, DELTA);
        assertEquals(9, s.maxFeels, DELTA);
    }

    @Test
    public void 활동시간이_모두_지났으면_null() {
        List<WeatherPoint> hourly = hourlyFrom(20, 10);

        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(hourly, DAY,
                LocalTime.of(9, 0), LocalTime.of(18, 0), at(20, 0));

        assertNull(s);
    }

    @Test
    public void 오늘_남은_시간은_자정_전까지만() {
        List<WeatherPoint> hourly = hourlyFrom(20, 10); // 20, 21, 22, 23시 + 다음 날

        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeRestOfToday(hourly, at(20, 0));

        assertEquals(4, s.points.size());
        assertEquals(at(23, 0), s.points.get(3).time);
    }

    // ───────────── 비 시작 시각, 최대 풍속·돌풍 ─────────────

    @Test
    public void 비_시작_시각은_강수확률이_처음_50퍼센트_이상인_시각() {
        WeatherPoint current = point(at(9, 0), 10, 0.2);
        List<WeatherPoint> forecast = Arrays.asList(
                point(at(12, 0), 10, 0.3),
                point(at(15, 0), 10, 0.6),
                point(at(18, 0), 10, 0.9));
        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, forecast);

        WeatherAnalyzer.Summary s = WeatherAnalyzer.summarize(hourly);

        // 12시 0.3 → 15시 0.6 보간: 13시 0.4, 14시 0.5 → 14시가 처음으로 50%
        assertEquals(at(14, 0), s.rainStart);
        assertEquals(0.9, s.maxPop, DELTA);
    }

    @Test
    public void 비_소식이_없으면_시작_시각은_null() {
        WeatherAnalyzer.Summary s = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(9, 0), 10, 0.1), point(at(10, 0), 10, 0.49)));

        assertNull(s.rainStart);
        assertEquals(0.49, s.maxPop, DELTA);
    }

    @Test
    public void 최대_풍속과_돌풍() {
        WeatherAnalyzer.Summary s = WeatherAnalyzer.summarize(Arrays.asList(
                new WeatherPoint(at(9, 0), 10, 8, 0, 3.0, null),
                new WeatherPoint(at(10, 0), 10, 8, 0, 7.5, 11.0),
                new WeatherPoint(at(11, 0), 10, 8, 0, 5.0, 12.5)));

        assertEquals(7.5, s.maxWind, DELTA);
        assertEquals(12.5, s.maxGust, DELTA);
    }

    @Test
    public void 돌풍이_하나도_없으면_최대_돌풍은_null() {
        WeatherAnalyzer.Summary s = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(9, 0), 10), point(at(10, 0), 10)));

        assertNull(s.maxGust);
    }

    // ───────────── 3시간 안에 5° 하강 ─────────────

    @Test
    public void 급격한_하강_3시간_안에_5도() {
        List<WeatherPoint> points = Arrays.asList(
                point(at(15, 0), 12), point(at(16, 0), 11), point(at(17, 0), 9),
                point(at(18, 0), 7), point(at(19, 0), 6));

        WeatherAnalyzer.Drop drop = WeatherAnalyzer.findSharpDrop(points);

        assertNotNull(drop);
        assertEquals(at(15, 0), drop.from.time); // 15시 12° → 18시 7° (5° 하강)
        assertEquals(5, drop.degrees, DELTA);
    }

    @Test
    public void 급격한_하강_4시간에_걸친_5도는_아님() {
        List<WeatherPoint> points = Arrays.asList(
                point(at(15, 0), 12), point(at(17, 0), 10), point(at(19, 0), 7));

        assertNull(WeatherAnalyzer.findSharpDrop(points));
    }

    // ───────────── 날씨 경고 (4.6절) ─────────────

    private static boolean has(List<WeatherWarning> warnings, WeatherWarning.Type type) {
        for (WeatherWarning w : warnings) {
            if (w.type == type) return true;
        }
        return false;
    }

    private static WeatherAnalyzer.Summary flat(double temp, double pop, double wind, Double gust) {
        return WeatherAnalyzer.summarize(Arrays.asList(
                new WeatherPoint(at(12, 0), temp, temp, pop, wind, gust),
                new WeatherPoint(at(13, 0), temp, temp, pop, wind, gust)));
    }

    @Test
    public void 경고_일교차_10도_이상() {
        WeatherAnalyzer.Summary s = flat(10, 0, 0, null);
        assertTrue(has(WeatherAnalyzer.homeWarnings(s, 5, 15, null), WeatherWarning.Type.DAILY_RANGE));
        assertFalse(has(WeatherAnalyzer.homeWarnings(s, 5, 14, null), WeatherWarning.Type.DAILY_RANGE));
    }

    @Test
    public void 경고_활동중_기온차_8도_이상() {
        WeatherAnalyzer.Summary big = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(9, 0), 4), point(at(14, 0), 12)));
        WeatherAnalyzer.Summary small = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(9, 0), 5), point(at(14, 0), 12)));

        assertTrue(has(WeatherAnalyzer.activityWarnings(big), WeatherWarning.Type.ACTIVITY_RANGE));
        assertFalse(has(WeatherAnalyzer.activityWarnings(small), WeatherWarning.Type.ACTIVITY_RANGE));
    }

    @Test
    public void 경고_급격한_하강() {
        WeatherAnalyzer.Summary s = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(16, 0), 10), point(at(19, 0), 4)));

        assertTrue(has(WeatherAnalyzer.homeWarnings(s, 4, 10, null), WeatherWarning.Type.SHARP_DROP));
        assertTrue(has(WeatherAnalyzer.activityWarnings(s), WeatherWarning.Type.SHARP_DROP));
    }

    @Test
    public void 경고_비_50퍼센트_이상이면_시작_시각과_함께() {
        WeatherAnalyzer.Summary rain = WeatherAnalyzer.summarize(Arrays.asList(
                point(at(14, 0), 10, 0.3), point(at(15, 0), 10, 0.5)));
        WeatherAnalyzer.Summary dry = flat(10, 0.49, 0, null);

        List<WeatherWarning> warnings = WeatherAnalyzer.homeWarnings(rain, 9, 11, null);
        assertTrue(has(warnings, WeatherWarning.Type.RAIN));
        for (WeatherWarning w : warnings) {
            if (w.type == WeatherWarning.Type.RAIN) {
                assertTrue(w.message, w.message.contains("15시"));
            }
        }
        assertFalse(has(WeatherAnalyzer.homeWarnings(dry, 9, 11, null), WeatherWarning.Type.RAIN));
    }

    @Test
    public void 경고_바람_풍속7_또는_돌풍10() {
        assertTrue(has(WeatherAnalyzer.activityWarnings(flat(10, 0, 7.0, null)), WeatherWarning.Type.WIND));
        assertTrue(has(WeatherAnalyzer.activityWarnings(flat(10, 0, 3.0, 10.0)), WeatherWarning.Type.WIND));
        assertFalse(has(WeatherAnalyzer.activityWarnings(flat(10, 0, 6.9, 9.9)), WeatherWarning.Type.WIND));
        assertFalse(has(WeatherAnalyzer.activityWarnings(flat(10, 0, 6.9, null)), WeatherWarning.Type.WIND));
    }

    @Test
    public void 경고_미세먼지_나쁨_이상만_홈에() {
        WeatherAnalyzer.Summary s = flat(10, 0, 0, null);
        assertTrue(has(WeatherAnalyzer.homeWarnings(s, 10, 10, AirQuality.Grade.BAD), WeatherWarning.Type.DUST));
        assertTrue(has(WeatherAnalyzer.homeWarnings(s, 10, 10, AirQuality.Grade.VERY_BAD), WeatherWarning.Type.DUST));
        assertFalse(has(WeatherAnalyzer.homeWarnings(s, 10, 10, AirQuality.Grade.NORMAL), WeatherWarning.Type.DUST));
        assertFalse(has(WeatherAnalyzer.homeWarnings(s, 10, 10, null), WeatherWarning.Type.DUST));
    }

    @Test
    public void 경고_폭염_체감33_한파_체감마이너스10() {
        assertTrue(has(WeatherAnalyzer.activityWarnings(flat(33, 0, 0, null)), WeatherWarning.Type.HEAT));
        assertFalse(has(WeatherAnalyzer.activityWarnings(flat(32.4, 0, 0, null)), WeatherWarning.Type.HEAT));
        assertTrue(has(WeatherAnalyzer.activityWarnings(flat(-10, 0, 0, null)), WeatherWarning.Type.COLD));
        assertFalse(has(WeatherAnalyzer.activityWarnings(flat(-9.4, 0, 0, null)), WeatherWarning.Type.COLD));
    }

    @Test
    public void 경고_요약이_없으면_미세먼지_일교차만_본다() {
        List<WeatherWarning> warnings = WeatherAnalyzer.homeWarnings(null, 0, 12, AirQuality.Grade.BAD);
        assertEquals(2, warnings.size());
        assertTrue(WeatherAnalyzer.activityWarnings(null).isEmpty());
    }
}
