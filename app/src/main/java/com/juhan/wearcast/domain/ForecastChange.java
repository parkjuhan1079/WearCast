package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * "예보가 바뀌었어요 → 코디 다시 보기" (기능 9번, 10단계).
 * 코디를 확정할 때 활동 시간의 평균 예보 체감을 저장해 두고(DailyWeather.forecastAtConfirm),
 * 나중에 같은 활동 시간의 평균 예보 체감과 비교해서 3° 이상 차이 나면 알린다.
 * 순수 Java라서 JUnit으로 테스트한다.
 */
public final class ForecastChange {

    /** 이만큼(°) 이상 바뀌면 알린다 */
    public static final int CHANGE_LIMIT = 3;

    private ForecastChange() {
    }

    /**
     * 활동 시간(date의 start ~ end) 안에 있는 점들의 평균 체감. 점이 없으면 null.
     * 끝이 시작보다 이르거나 같으면 자정을 넘긴 것으로 본다 (22:00 ~ 다음 날 02:00).
     * 이미 지난 시간도 자르지 않는다: 확정할 때와 나중에 볼 때 같은 시간대를 비교해야 하기 때문이다.
     */
    public static Double activityAverage(List<WeatherPoint> points, LocalDate date,
                                         LocalTime start, LocalTime end) {
        LocalDateTime from = date.atTime(start);
        LocalDateTime to = end.isAfter(start) ? date.atTime(end) : date.plusDays(1).atTime(end);
        double sum = 0;
        int count = 0;
        if (points != null) {
            for (WeatherPoint p : points) {
                if (p == null || p.time.isBefore(from) || p.time.isAfter(to)) {
                    continue;
                }
                sum += p.feelsLike;
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    /**
     * 예보(지금부터)는 지난 시간이 없으므로, 그날 저장해 둔 시간별 체감(DailyWeather.hourlyFeels)으로
     * 첫 예보 칸보다 이른 시간을 채운다. 그래야 활동 시간 도중에 열어도 같은 시간대를 비교할 수 있다.
     *
     * @param savedFeels 그날 0~23시 체감 (없는 칸은 null). null이면 예보만 쓴다.
     */
    public static List<WeatherPoint> withPastHours(Double[] savedFeels, LocalDate day,
                                                   List<WeatherPoint> hourly) {
        List<WeatherPoint> list = new ArrayList<>();
        LocalDateTime firstForecast = hourly != null && !hourly.isEmpty()
                ? hourly.get(0).time : null;
        if (savedFeels != null) {
            for (int h = 0; h < savedFeels.length; h++) {
                LocalDateTime time = day.atTime(h, 0);
                if (savedFeels[h] == null
                        || (firstForecast != null && !time.isBefore(firstForecast))) {
                    continue;
                }
                // 기온은 비교에 쓰지 않으므로 체감 값을 그대로 넣는다
                list.add(new WeatherPoint(time, savedFeels[h], savedFeels[h], 0, 0, null));
            }
        }
        if (hourly != null) {
            list.addAll(hourly);
        }
        return list;
    }

    /**
     * 확정 때보다 몇 ° 바뀌었는지 (지금 − 확정 때, 반올림). 3° 미만이거나 비교할 값이 없으면 null(알림 없음).
     * 예) 확정 10°, 지금 7° → −3 ("3° 내려갔어요")
     */
    public static Integer changeToShow(Double atConfirm, Double now) {
        if (atConfirm == null || now == null) {
            return null;
        }
        double diff = now - atConfirm;
        if (Math.abs(diff) < CHANGE_LIMIT) {
            return null;
        }
        return (int) Math.round(diff);
    }
}
