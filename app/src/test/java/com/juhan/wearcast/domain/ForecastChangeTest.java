package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** "예보가 바뀌었어요" (코디 확정 때 예보 체감과 지금 예보 비교, 기능 9번) 테스트 */
public class ForecastChangeTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 16);
    private static final LocalTime START = LocalTime.of(9, 0);
    private static final LocalTime END = LocalTime.of(18, 0);

    /** from시부터 to시까지 1시간 간격, 체감 feels로 같은 예보 */
    private static List<WeatherPoint> flat(LocalDate date, int from, int to, double feels) {
        List<WeatherPoint> list = new ArrayList<>();
        for (int h = from; h <= to; h++) {
            list.add(new WeatherPoint(date.atTime(h, 0), feels + 1, feels, 0, 1, null));
        }
        return list;
    }

    @Test
    public void 활동_시간_평균_체감() {
        List<WeatherPoint> points = flat(DAY, 0, 23, 10);
        assertEquals(10.0, ForecastChange.activityAverage(points, DAY, START, END), 0.001);
        // 활동 시간 밖(새벽 0~8시)이 아무리 추워도 평균에 들어가지 않는다
        List<WeatherPoint> mixed = flat(DAY, 0, 8, -20);
        mixed.addAll(flat(DAY, 9, 23, 10));
        assertEquals(10.0, ForecastChange.activityAverage(mixed, DAY, START, END), 0.001);
        // 예보가 없으면 null
        assertNull(ForecastChange.activityAverage(new ArrayList<>(), DAY, START, END));
    }

    @Test
    public void 체감이_3도_이상_바뀌면_알림() {
        Double atConfirm = ForecastChange.activityAverage(flat(DAY, 0, 23, 10), DAY, START, END);
        Double colder = ForecastChange.activityAverage(flat(DAY, 0, 23, 7), DAY, START, END);
        Double warmer = ForecastChange.activityAverage(flat(DAY, 0, 23, 14), DAY, START, END);
        assertEquals(Integer.valueOf(-3), ForecastChange.changeToShow(atConfirm, colder));
        assertEquals(Integer.valueOf(4), ForecastChange.changeToShow(atConfirm, warmer));
    }

    @Test
    public void 체감이_2도만_바뀌면_알림_없음() {
        assertNull(ForecastChange.changeToShow(10.0, 8.0));
        assertNull(ForecastChange.changeToShow(10.0, 12.0));
        assertNull(ForecastChange.changeToShow(10.0, 12.9));
        // 확정 때 값이 없거나 지금 예보가 없으면 알림 없음
        assertNull(ForecastChange.changeToShow(null, 2.0));
        assertNull(ForecastChange.changeToShow(10.0, null));
    }

    @Test
    public void 지난_시간은_저장해_둔_값으로_채운다() {
        // 지금 13시: 9~12시는 예보에 없으므로 저장된 시간별 체감(12°)을 쓴다. 13시부터는 새 예보 6°.
        Double[] saved = HourlyValues.empty();
        for (int h = 0; h < 24; h++) {
            saved[h] = 12.0;
        }
        List<WeatherPoint> hourly = flat(DAY, 13, 23, 6);
        List<WeatherPoint> points = ForecastChange.withPastHours(saved, DAY, hourly);
        // 9~12시 4칸 × 12° + 13~18시 6칸 × 6° → 평균 8.4°
        assertEquals(8.4, ForecastChange.activityAverage(points, DAY, START, END), 0.001);
        // 첫 예보 칸보다 이른 시간만 채운다 (13시 이후는 저장값을 쓰지 않는다)
        assertEquals(LocalDateTime.of(DAY, LocalTime.of(0, 0)), points.get(0).time);
        assertEquals(13 + 11, points.size());
    }

    @Test
    public void 자정을_넘는_활동_시간() {
        List<WeatherPoint> points = flat(DAY, 20, 23, 4);
        points.addAll(flat(DAY.plusDays(1), 0, 2, 0));
        // 22:00 ~ 다음 날 02:00 = 22·23시 4° + 0·1·2시 0° → 1.6°
        assertEquals(1.6, ForecastChange.activityAverage(points, DAY, LocalTime.of(22, 0),
                LocalTime.of(2, 0)), 0.001);
    }
}
