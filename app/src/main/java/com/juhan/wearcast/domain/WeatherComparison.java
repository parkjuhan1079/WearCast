package com.juhan.wearcast.domain;

import java.time.LocalTime;

/**
 * "어제보다 N° 추워요/더워요" 계산 (PLAN 3.1절 1번).
 *
 * 같은 시간대(기본 활동 시간)의 체감온도를 오늘·어제 각각 평균 내서 비교한다.
 * - 오늘과 어제 둘 다 값이 있는 시간만 쓴다 (한쪽만 있는 시간은 빼야 공평하다).
 * - 차이가 2° 미만이면 비슷한 날로 보고 표시하지 않는다.
 */
public final class WeatherComparison {

    /** 이만큼 이상 차이 날 때만 표시 */
    static final double NOTABLE_DIFF = 2.0;

    private WeatherComparison() {
    }

    /**
     * @param todayFeels     오늘 시간별 체감 (24칸, 없는 시간은 null)
     * @param yesterdayFeels 어제 시간별 체감 (24칸). 어제 기록이 없으면 null.
     * @param start          비교할 시간대 시작 (기본 활동 시작)
     * @param end            비교할 시간대 끝 (기본 활동 끝). start보다 이르면 자정을 넘긴 것으로 본다.
     * @return 오늘 평균 − 어제 평균 (반올림 정수, 음수면 오늘이 더 추움).
     *         어제 기록이 없거나, 겹치는 시간이 없거나, 차이가 2° 미만이면 null (→ 화면에서 숨김)
     */
    public static Integer diffFromYesterday(Double[] todayFeels, Double[] yesterdayFeels,
                                            LocalTime start, LocalTime end) {
        if (todayFeels == null || yesterdayFeels == null) {
            return null;
        }
        double todaySum = 0;
        double yesterdaySum = 0;
        int count = 0;
        for (int h = 0; h < HourlyValues.HOURS; h++) {
            if (!inRange(h, start, end)) {
                continue;
            }
            if (todayFeels[h] != null && yesterdayFeels[h] != null) {
                todaySum += todayFeels[h];
                yesterdaySum += yesterdayFeels[h];
                count++;
            }
        }
        if (count == 0) {
            return null;
        }
        double diff = todaySum / count - yesterdaySum / count;
        if (Math.abs(diff) < NOTABLE_DIFF) {
            return null;
        }
        return (int) Math.round(diff);
    }

    /**
     * h시가 시간대 안에 있는지. 시작·끝 시각의 "시"를 모두 포함한다 (09:00~18:00 → 9~18시).
     * 22:00~02:00처럼 자정을 넘기면 22~23시와 0~2시를 쓴다.
     */
    static boolean inRange(int h, LocalTime start, LocalTime end) {
        int from = start.getHour();
        int to = end.getHour();
        if (from <= to) {
            return h >= from && h <= to;
        }
        return h >= from || h <= to;
    }
}
