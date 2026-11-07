package com.juhan.wearcast.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 오늘의 최저·최고 기온 계산.
 * 현재 기온과, 3시간 예보 중 "한국 날짜로 오늘"인 칸들을 모아 가장 낮은 값과 높은 값을 고른다.
 *
 * 주의: 예보에는 지나간 시간이 없으므로 "지금부터 오늘 자정까지" 범위다.
 * 그래서 현재 기온을 꼭 함께 넣는다.
 */
public final class DailyTemperature {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 계산 결과 (°C). */
    public static class Range {
        public final double min;
        public final double max;

        public Range(double min, double max) {
            this.min = min;
            this.max = max;
        }
    }

    private DailyTemperature() {
    }

    /**
     * @param currentTemp  현재 기온
     * @param epochSeconds 예보 칸들의 시각 (API의 dt, UTC 기준 초)
     * @param temps        예보 칸들의 기온 (epochSeconds와 같은 순서)
     * @param today        한국 기준 오늘 날짜
     */
    public static Range todayRange(double currentTemp, long[] epochSeconds, double[] temps,
                                   LocalDate today) {
        double min = currentTemp;
        double max = currentTemp;
        for (int i = 0; i < epochSeconds.length; i++) {
            // UTC 초 → 한국 시간 → 날짜. (UTC 그대로 쓰면 9시간 어긋난다)
            LocalDate date = Instant.ofEpochSecond(epochSeconds[i]).atZone(SEOUL).toLocalDate();
            if (date.equals(today)) {
                min = Math.min(min, temps[i]);
                max = Math.max(max, temps[i]);
            }
        }
        return new Range(min, max);
    }
}
