package com.juhan.wearcast.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherPoint;
import com.juhan.wearcast.domain.WeatherWarning;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 시연 모드 날씨 직접 입력 테스트.
 * 입력값으로 만든 현재 날씨 + 예보가 실제 API 응답처럼 WeatherAnalyzer에서 동작하는지 본다.
 */
public class DemoWeatherTest {

    /** 시연 날짜의 아침 8시 */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 8, 0);
    private static final LocalTime START = LocalTime.of(9, 0);
    private static final LocalTime END = LocalTime.of(18, 0);

    private static WeatherData build(double temp, double feels, int pop, double wind,
                                     int humidity) {
        return DemoWeather.build(new DemoWeather.Input(temp, feels, pop, wind, humidity),
                NOW, 37.5665, 126.978, 0L);
    }

    private static boolean has(List<WeatherWarning> list, WeatherWarning.Type type) {
        for (WeatherWarning w : list) {
            if (w.type == type) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void 입력값이_현재_날씨와_예보에_들어간다() {
        WeatherData data = build(20, 18, 30, 3, 55);
        assertTrue(data.demo);
        assertNull(data.air); // 시연 모드는 미세먼지 없음
        assertEquals(20, data.current.main.temp, 0.001);
        assertEquals(18, data.current.main.feelsLike, 0.001);
        assertEquals(55, data.current.main.humidity);
        // 현재 시각이 시연 날짜(Clock 기준)로 들어간다
        assertEquals(NOW, WeatherAnalyzer.toSeoulTime(data.current.dt));
        // 예보는 내일 밤까지 이어져서 "내일 코디"도 계산할 수 있다
        WeatherAnalyzer.Summary tomorrow = WeatherAnalyzer.analyzeActivity(data.hourlyPoints(),
                NOW.toLocalDate().plusDays(1), START, END, NOW);
        assertNotNull(tomorrow);
        assertEquals(0.3, tomorrow.maxPop, 0.001);
        assertEquals(3, tomorrow.maxWind, 0.001);
    }

    @Test
    public void 체감_35도면_폭염_경고() {
        WeatherData data = build(34, 35, 0, 1, 60);
        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(data.hourlyPoints(),
                NOW.toLocalDate(), START, END, NOW);
        assertNotNull(s);
        assertEquals(35, s.maxFeels, 0.001);
        assertTrue(has(WeatherAnalyzer.activityWarnings(s), WeatherWarning.Type.HEAT));
        assertFalse(has(WeatherAnalyzer.activityWarnings(s), WeatherWarning.Type.COLD));
        // 홈 경고(오늘 남은 시간)에도 나온다
        WeatherAnalyzer.Summary rest = WeatherAnalyzer.analyzeRestOfToday(data.hourlyPoints(), NOW);
        assertTrue(has(WeatherAnalyzer.homeWarnings(rest, 34, 34, null), WeatherWarning.Type.HEAT));
    }

    @Test
    public void 체감_영하12도면_한파_경고() {
        WeatherData data = build(-8, -12, 0, 4, 40);
        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(data.hourlyPoints(),
                NOW.toLocalDate(), START, END, NOW);
        assertNotNull(s);
        assertEquals(-12, s.minFeels, 0.001);
        assertTrue(has(WeatherAnalyzer.activityWarnings(s), WeatherWarning.Type.COLD));
        WeatherAnalyzer.Summary rest = WeatherAnalyzer.analyzeRestOfToday(data.hourlyPoints(), NOW);
        assertTrue(has(WeatherAnalyzer.homeWarnings(rest, -8, -8, null), WeatherWarning.Type.COLD));
    }

    @Test
    public void 강수확률_50퍼센트_이상이면_비_날씨() {
        WeatherData rain = build(12, 10, 80, 2, 90);
        assertTrue(rain.isRainingNow());
        List<WeatherPoint> hourly = rain.hourlyPoints();
        assertTrue(hourly.size() > 24);
        WeatherAnalyzer.Summary s = WeatherAnalyzer.analyzeActivity(hourly,
                NOW.toLocalDate(), START, END, NOW);
        assertNotNull(s.rainStart);
        // 오늘 날짜의 하루 날씨(빨래 날 추천)도 만들어진다
        assertEquals(NOW.toLocalDate(), rain.dayWeathers().get(0).date);
        assertFalse(build(12, 10, 20, 2, 50).isRainingNow());
        assertEquals(LocalDate.of(2026, 12, 3), NOW.toLocalDate());
    }

    // ───── 11단계: 시연 날씨 입력 범위 검사 ─────

    @Test
    public void 범위_밖의_입력은_거른다() {
        // 습도 150, 강수확률 −10은 0~100 밖
        assertFalse(DemoWeather.inRange(150, DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX));
        assertFalse(DemoWeather.inRange(-10, DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX));
        // 경계값은 들어간다
        assertTrue(DemoWeather.inRange(0, DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX));
        assertTrue(DemoWeather.inRange(100, DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX));
        // 풍속은 음수 불가
        assertFalse(DemoWeather.inRange(-1, DemoWeather.WIND_MIN, DemoWeather.WIND_MAX));
    }

    @Test
    public void 폭염_한파_시연값은_범위_안이고_NaN_무한대는_거른다() {
        assertTrue(DemoWeather.inRange(35, DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX));
        assertTrue(DemoWeather.inRange(-12, DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX));
        assertFalse(DemoWeather.inRange(Double.NaN, DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX));
        assertFalse(DemoWeather.inRange(Double.POSITIVE_INFINITY,
                DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX));
    }
}
