package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 오늘의 최저·최고 기온 계산.
 *
 * 예보에는 이미 지나간 시간이 없어서, 저녁에 열면 낮 최고기온이 빠진다.
 * 그래서 앱이 날씨를 받을 때마다 DB(DailyWeather)에 저장해 둔 "오늘의 시간별 기온 기록"과
 * "남은 오늘 예보"를 합쳐서 하루 최저·최고를 구한다.
 *
 * 하루 최저는 보통 새벽~아침, 최고는 오후 2~3시쯤이다. 그래서
 * 아침(09시 이전)과 오후(12~16시) 값이 둘 다 있을 때만 "하루 전체"로 본다.
 * 하나라도 없으면 기록을 섞지 않고 "남은 시간 최저/최고"로 표시한다.
 */
public final class DailyTemperature {

    /** WeatherAnalyzer.SEOUL과 같다. (2단계 코드 호환용) */
    public static final ZoneId SEOUL = WeatherAnalyzer.SEOUL;

    /** 아침 값으로 인정하는 마지막 시각 */
    static final LocalTime MORNING_END = LocalTime.of(9, 0);
    /** 오후(최고기온 무렵) 구간 */
    static final LocalTime AFTERNOON_START = LocalTime.of(12, 0);
    static final LocalTime AFTERNOON_END = LocalTime.of(16, 0);

    /** 저장해 둔 기온 기록 하나: 언제, 몇 도였는지. */
    public static class Record {
        public final LocalDateTime time;
        public final double temp;

        public Record(LocalDateTime time, double temp) {
            this.time = time;
            this.temp = temp;
        }
    }

    /** 계산 결과 (°C). */
    public static class Result {
        public final double min;
        public final double max;
        /** true: 하루 전체 최저·최고 / false: 지금부터 남은 시간의 최저·최고 */
        public final boolean wholeDay;

        public Result(double min, double max, boolean wholeDay) {
            this.min = min;
            this.max = max;
            this.wholeDay = wholeDay;
        }
    }

    private DailyTemperature() {
    }

    /**
     * @param records   오늘 저장해 둔 현재 기온 기록 (다른 날짜 기록은 무시)
     * @param remaining 현재 날씨 + 앞으로의 예보 (WeatherAnalyzer.toHourly 결과). 비어 있으면 안 된다.
     * @param today     한국 기준 오늘 날짜
     */
    public static Result calculate(List<Record> records, List<WeatherPoint> remaining,
                                   LocalDate today) {
        // 1) 남은 오늘 예보만 모은다 (내일 칸은 뺀다)
        List<Record> rest = new ArrayList<>();
        for (WeatherPoint p : remaining) {
            if (p.time.toLocalDate().equals(today)) {
                rest.add(new Record(p.time, p.temp));
            }
        }
        if (rest.isEmpty() && !remaining.isEmpty()) {
            // 밤 11시 넘어 열어서 오늘 칸이 현재 날씨뿐일 때도 최소한 현재 값은 쓴다
            WeatherPoint first = remaining.get(0);
            rest.add(new Record(first.time, first.temp));
        }

        // 2) 저장 기록 + 남은 예보를 합친 것
        List<Record> all = new ArrayList<>(rest);
        for (Record r : records) {
            if (r.time.toLocalDate().equals(today)) {
                all.add(r);
            }
        }

        // 3) 아침·오후 값이 모두 있으면 하루 전체, 아니면 남은 시간만
        if (hasMorning(all) && hasAfternoon(all)) {
            return range(all, true);
        }
        return range(rest, false);
    }

    private static boolean hasMorning(List<Record> list) {
        for (Record r : list) {
            if (!r.time.toLocalTime().isAfter(MORNING_END)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAfternoon(List<Record> list) {
        for (Record r : list) {
            LocalTime t = r.time.toLocalTime();
            if (!t.isBefore(AFTERNOON_START) && !t.isAfter(AFTERNOON_END)) {
                return true;
            }
        }
        return false;
    }

    private static Result range(List<Record> list, boolean wholeDay) {
        double min = list.get(0).temp;
        double max = list.get(0).temp;
        for (Record r : list) {
            min = Math.min(min, r.temp);
            max = Math.max(max, r.temp);
        }
        return new Result(min, max, wholeDay);
    }
}
