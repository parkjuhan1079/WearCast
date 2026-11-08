package com.juhan.wearcast.domain;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

/** "어제보다 N°" 계산과 24시간 칸 저장 형식 테스트 */
public class WeatherComparisonTest {

    private static final LocalTime NINE = LocalTime.of(9, 0);
    private static final LocalTime SIX_PM = LocalTime.of(18, 0);

    /** from~to시에 같은 값 value를 채운 24칸 */
    private static Double[] filled(int from, int to, double value) {
        Double[] values = HourlyValues.empty();
        for (int h = from; h <= to; h++) {
            values[h] = value;
        }
        return values;
    }

    @Test
    public void 어제보다_4도_추우면_음수_4() {
        Integer diff = WeatherComparison.diffFromYesterday(
                filled(9, 18, 6), filled(9, 18, 10), NINE, SIX_PM);
        assertEquals(Integer.valueOf(-4), diff);
    }

    @Test
    public void 어제보다_더우면_양수() {
        Integer diff = WeatherComparison.diffFromYesterday(
                filled(9, 18, 25), filled(9, 18, 22), NINE, SIX_PM);
        assertEquals(Integer.valueOf(3), diff);
    }

    @Test
    public void 차이가_2도_미만이면_숨김() {
        assertNull(WeatherComparison.diffFromYesterday(
                filled(9, 18, 11.5), filled(9, 18, 10), NINE, SIX_PM));
    }

    @Test
    public void 딱_2도면_표시() {
        assertEquals(Integer.valueOf(2), WeatherComparison.diffFromYesterday(
                filled(9, 18, 12), filled(9, 18, 10), NINE, SIX_PM));
    }

    @Test
    public void 어제_기록이_없으면_숨김() {
        assertNull(WeatherComparison.diffFromYesterday(filled(9, 18, 5), null, NINE, SIX_PM));
    }

    @Test
    public void 겹치는_시간이_없으면_숨김() {
        // 어제는 밤 21~23시에만 앱을 열었다 → 활동 시간(9~18시)과 겹치는 칸이 없다
        assertNull(WeatherComparison.diffFromYesterday(
                filled(9, 18, 5), filled(21, 23, 15), NINE, SIX_PM));
    }

    @Test
    public void 둘_다_있는_시간만_평균낸다() {
        // 오늘: 9~18시 모두 10° / 어제: 15~18시만 있고 6° → 15~18시만 비교 → +4
        Double[] today = filled(9, 18, 10);
        today[9] = -20.0; // 겹치지 않는 시간은 계산에 안 들어가야 한다
        assertEquals(Integer.valueOf(4), WeatherComparison.diffFromYesterday(
                today, filled(15, 18, 6), NINE, SIX_PM));
    }

    @Test
    public void 자정을_넘기는_시간대() {
        LocalTime ten = LocalTime.of(22, 0);
        LocalTime two = LocalTime.of(2, 0);
        assertTrue(WeatherComparison.inRange(23, ten, two));
        assertTrue(WeatherComparison.inRange(1, ten, two));
        assertFalse(WeatherComparison.inRange(12, ten, two));
    }

    @Test
    public void 하루_24칸을_글자로_저장하고_다시_읽기() {
        Double[] values = HourlyValues.empty();
        values[0] = -3.27;
        values[7] = 4.5;
        values[23] = 10.0;
        String text = HourlyValues.format(values);

        Double[] back = HourlyValues.parse(text);
        assertEquals(-3.3, back[0], 0.001); // 소수 첫째 자리까지 저장
        assertEquals(4.5, back[7], 0.001);
        assertEquals(10.0, back[23], 0.001);
        assertNull(back[1]);
    }

    @Test
    public void 망가진_글자는_빈_칸() {
        assertArrayEquals(HourlyValues.empty(), HourlyValues.parse(null));
        Double[] back = HourlyValues.parse("abc,5.0");
        assertNull(back[0]);
        assertEquals(5.0, back[1], 0.001);
    }

    @Test
    public void 오늘_칸만_채우고_지난_시간은_남긴다() {
        LocalDate today = LocalDate.of(2026, 11, 8);
        Double[] temps = HourlyValues.empty();
        Double[] feels = HourlyValues.empty();
        temps[8] = 3.0; // 아침에 저장해 둔 값
        feels[8] = 1.0;

        List<WeatherPoint> points = Arrays.asList(
                new WeatherPoint(today.atTime(14, 30), 15, 14, 0, 1, null), // 현재 날씨
                new WeatherPoint(today.atTime(15, 0), 16, 15, 0, 1, null),
                new WeatherPoint(today.plusDays(1).atTime(0, 0), 5, 3, 0, 1, null)); // 내일
        HourlyValues.fill(temps, feels, points, today);

        assertEquals(3.0, temps[8], 0.001);   // 지난 시간은 그대로
        assertEquals(15.0, temps[14], 0.001); // 14:30 → 14시 칸
        assertEquals(15.0, feels[15], 0.001);
        assertNull(temps[0]);                 // 내일 0시는 넣지 않는다
        assertEquals(3, HourlyValues.toRecords(temps, today).size());
    }
}
