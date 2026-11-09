package com.juhan.wearcast.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 날씨 분석 (PLAN.md 4.1절 1단계 + 4.6절 날씨 경고).
 *
 * 순서:
 * 1) toHourly(): 현재 날씨를 첫 점으로 넣고, 3시간 예보 사이를 1시간 단위로 선형 보간한다.
 * 2) analyzeActivity() / analyzeRestOfToday(): 필요한 시간만 잘라낸다(지난 시간은 뺀다).
 * 3) summarize(): 잘라낸 구간의 최저·최고 체감, 기온 차, 비 시작 시각, 최대 풍속·돌풍을 구한다.
 * 4) homeWarnings() / activityWarnings(): 4.6절 표대로 경고를 만든다.
 *
 * Android 코드가 없는 순수 Java라서 JUnit으로 테스트할 수 있다.
 */
public final class WeatherAnalyzer {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    // ── 4.6절 경고 기준 ──
    static final int DAILY_RANGE_LIMIT = 10;      // 하루 일교차 10° 이상
    static final int ACTIVITY_RANGE_LIMIT = 8;    // 활동 중 기온 차 8° 이상
    static final int SHARP_DROP_LIMIT = 5;        // 3시간 안에 5° 이상 하강
    static final int SHARP_DROP_HOURS = 3;
    static final double RAIN_POP_LIMIT = 0.5;     // 강수확률 50% 이상
    static final double WIND_LIMIT = 7.0;         // 풍속 7m/s 이상
    static final double GUST_LIMIT = 10.0;        // 돌풍 10m/s 이상
    static final int HEAT_FEELS_LIMIT = 33;       // 체감 33° 이상
    static final int COLD_FEELS_LIMIT = -10;      // 체감 −10° 이하

    private WeatherAnalyzer() {
    }

    /** API의 시각(UTC 기준 초) → 한국 시간. */
    public static LocalDateTime toSeoulTime(long epochSeconds) {
        return Instant.ofEpochSecond(epochSeconds).atZone(SEOUL).toLocalDateTime();
    }

    // ─────────────────────────── 1) 1시간 단위 보간 ───────────────────────────

    /**
     * 현재 날씨 + 3시간 예보 → 1시간 간격 목록.
     * 첫 칸은 현재 날씨(지금 시각 그대로), 그다음부터는 정각(10:00, 11:00 …)이다.
     * 예) 9시 6°, 12시 15° → 9시 6°, 10시 9°, 11시 12°, 12시 15°
     *
     * @param current  현재 날씨 (첫 점)
     * @param forecast 3시간 예보 (시간 순서). 현재 시각 이전 칸은 버린다.
     */
    public static List<WeatherPoint> toHourly(WeatherPoint current, List<WeatherPoint> forecast) {
        List<WeatherPoint> result = new ArrayList<>();
        result.add(current);

        WeatherPoint prev = current;
        for (WeatherPoint next : forecast) {
            if (!next.time.isAfter(prev.time)) {
                continue; // 이미 지난 예보 칸 (또는 순서가 뒤집힌 칸)
            }
            // prev 다음 정각부터 next 직전 정각까지 채운다.
            LocalDateTime hour = prev.time.truncatedTo(ChronoUnit.HOURS).plusHours(1);
            while (hour.isBefore(next.time)) {
                result.add(interpolate(prev, next, hour));
                hour = hour.plusHours(1);
            }
            result.add(next);
            prev = next;
        }
        return result;
    }

    /** a와 b 사이의 time 시각 값을 직선으로 이어서 구한다 (선형 보간). */
    private static WeatherPoint interpolate(WeatherPoint a, WeatherPoint b, LocalDateTime time) {
        // ratio: a에서 0, b에서 1. 분 단위로 계산해서 9:30 같은 현재 시각도 맞게 처리한다.
        double total = Duration.between(a.time, b.time).toMinutes();
        double passed = Duration.between(a.time, time).toMinutes();
        double ratio = passed / total;

        Double gust;
        if (a.gust != null && b.gust != null) {
            gust = lerp(a.gust, b.gust, ratio);
        } else if (a.gust != null) {
            gust = a.gust;            // 한쪽만 있으면 있는 값을 쓴다
        } else {
            gust = b.gust;            // 둘 다 없으면 null
        }

        return new WeatherPoint(time,
                lerp(a.temp, b.temp, ratio),
                lerp(a.feelsLike, b.feelsLike, ratio),
                lerp(a.pop, b.pop, ratio),
                lerp(a.windSpeed, b.windSpeed, ratio),
                gust);
    }

    private static double lerp(double from, double to, double ratio) {
        return from + (to - from) * ratio;
    }

    // ─────────────────────────── 2) 시간 자르기 ───────────────────────────

    /**
     * 활동 시간만 잘라서 분석한다. 이미 지난 시간은 뺀다.
     * 종료 시각이 시작 시각보다 이르거나 같으면(예: 22:00~02:00) 자정을 넘긴 것으로 보고
     * 다음 날 예보까지 이어서 쓴다.
     *
     * @return 남은 시간이 없으면(활동이 끝났거나 예보 범위 밖) null
     */
    public static Summary analyzeActivity(List<WeatherPoint> hourly, LocalDate date,
                                          LocalTime start, LocalTime end, LocalDateTime now) {
        LocalDateTime from = date.atTime(start);
        LocalDateTime to = end.isAfter(start) ? date.atTime(end) : date.plusDays(1).atTime(end);
        return summarize(slice(hourly, from, to, now));
    }

    /**
     * 그 날의 활동 시간이 이미 다 지났는지. 지났으면 코디 화면이 "내일 코디"를 보여준다.
     * 자정을 넘기는 활동(22:00~02:00)은 다음 날 02:00이 끝이다.
     */
    public static boolean isActivityOver(LocalDate date, LocalTime start, LocalTime end,
                                         LocalDateTime now) {
        LocalDateTime to = end.isAfter(start) ? date.atTime(end) : date.plusDays(1).atTime(end);
        return !now.isBefore(to);
    }

    /** 홈 화면용: 지금부터 오늘 자정 전까지. 남은 칸이 없으면 null. */
    public static Summary analyzeRestOfToday(List<WeatherPoint> hourly, LocalDateTime now) {
        LocalDateTime endOfToday = now.toLocalDate().atTime(LocalTime.MAX);
        return summarize(slice(hourly, now, endOfToday, now));
    }

    /** from ~ to 사이(양 끝 포함)이면서 지금(now) 이후인 칸만 고른다. */
    static List<WeatherPoint> slice(List<WeatherPoint> hourly, LocalDateTime from,
                                    LocalDateTime to, LocalDateTime now) {
        // 시작이 이미 지났으면 지금부터. 단, 현재 날씨 칸은 now보다 몇 분 앞설 수 있어서
        // (API 측정 시각) 1시간 안쪽의 칸은 지금으로 본다.
        LocalDateTime realFrom = from.isAfter(now) ? from : now.minusMinutes(59);
        List<WeatherPoint> result = new ArrayList<>();
        for (WeatherPoint p : hourly) {
            if (!p.time.isBefore(realFrom) && !p.time.isAfter(to)) {
                result.add(p);
            }
        }
        return result;
    }

    // ─────────────────────────── 3) 요약 ───────────────────────────

    /** 잘라낸 구간의 요약 값. */
    public static class Summary {
        /** 구간 안의 1시간 칸들 (6단계 시간대별 안내에서 다시 쓴다) */
        public final List<WeatherPoint> points;
        public final double minFeels;
        public final double maxFeels;
        public final double minTemp;
        public final double maxTemp;
        public final double maxPop;
        /** 강수확률이 처음 50% 이상이 되는 시각. 없으면 null. */
        public final LocalDateTime rainStart;
        public final double maxWind;
        /** 돌풍 값이 하나도 없으면 null. */
        public final Double maxGust;

        Summary(List<WeatherPoint> points, double minFeels, double maxFeels, double minTemp,
                double maxTemp, double maxPop, LocalDateTime rainStart, double maxWind,
                Double maxGust) {
            this.points = points;
            this.minFeels = minFeels;
            this.maxFeels = maxFeels;
            this.minTemp = minTemp;
            this.maxTemp = maxTemp;
            this.maxPop = maxPop;
            this.rainStart = rainStart;
            this.maxWind = maxWind;
            this.maxGust = maxGust;
        }

        /** 구간 안 기온 차 (최고 − 최저). */
        public double tempRange() {
            return maxTemp - minTemp;
        }
    }

    /** 칸들을 한 번 훑으며 최저·최고 등을 구한다. 칸이 없으면 null. */
    public static Summary summarize(List<WeatherPoint> points) {
        if (points == null || points.isEmpty()) {
            return null;
        }
        WeatherPoint first = points.get(0);
        double minFeels = first.feelsLike;
        double maxFeels = first.feelsLike;
        double minTemp = first.temp;
        double maxTemp = first.temp;
        double maxPop = 0;
        LocalDateTime rainStart = null;
        double maxWind = 0;
        Double maxGust = null;

        for (WeatherPoint p : points) {
            minFeels = Math.min(minFeels, p.feelsLike);
            maxFeels = Math.max(maxFeels, p.feelsLike);
            minTemp = Math.min(minTemp, p.temp);
            maxTemp = Math.max(maxTemp, p.temp);
            maxPop = Math.max(maxPop, p.pop);
            maxWind = Math.max(maxWind, p.windSpeed);
            if (rainStart == null && p.pop >= RAIN_POP_LIMIT) {
                rainStart = p.time; // 시간 순서라서 처음 만난 칸이 시작 시각
            }
            if (p.gust != null && (maxGust == null || p.gust > maxGust)) {
                maxGust = p.gust;
            }
        }
        return new Summary(points, minFeels, maxFeels, minTemp, maxTemp, maxPop,
                rainStart, maxWind, maxGust);
    }

    /** 3시간 안의 급격한 기온 하강. */
    public static class Drop {
        public final WeatherPoint from;
        public final WeatherPoint to;
        public final double degrees;

        Drop(WeatherPoint from, WeatherPoint to, double degrees) {
            this.from = from;
            this.to = to;
            this.degrees = degrees;
        }
    }

    /**
     * 어떤 칸에서 3시간 안에 기온이 5° 이상 떨어지는 곳을 찾는다. 가장 크게 떨어지는 곳을 돌려준다.
     * 화면에는 반올림한 정수가 보이므로 반올림한 값으로 비교한다.
     *
     * @return 없으면 null
     */
    public static Drop findSharpDrop(List<WeatherPoint> points) {
        Drop best = null;
        for (int i = 0; i < points.size(); i++) {
            WeatherPoint a = points.get(i);
            LocalDateTime limit = a.time.plusHours(SHARP_DROP_HOURS);
            for (int j = i + 1; j < points.size(); j++) {
                WeatherPoint b = points.get(j);
                if (b.time.isAfter(limit)) {
                    break; // 3시간보다 뒤는 볼 필요 없다
                }
                long drop = round(a.temp) - round(b.temp);
                if (drop >= SHARP_DROP_LIMIT && (best == null || drop > best.degrees)) {
                    best = new Drop(a, b, drop);
                }
            }
        }
        return best;
    }

    // ─────────────────────────── 4) 날씨 경고 (4.6절) ───────────────────────────

    /**
     * 홈 화면 경고.
     *
     * @param today  오늘 남은 시간 요약 (analyzeRestOfToday). null이면 시간별 경고는 건너뛴다.
     * @param dayMin 하루 최저 기온 (DailyTemperature 결과)
     * @param dayMax 하루 최고 기온
     * @param air    미세먼지 등급. 모르면 null.
     */
    public static List<WeatherWarning> homeWarnings(Summary today, double dayMin, double dayMax,
                                                    AirQuality.Grade air) {
        List<WeatherWarning> list = new ArrayList<>();

        long dayRange = round(dayMax) - round(dayMin);
        if (dayRange >= DAILY_RANGE_LIMIT) {
            list.add(new WeatherWarning(WeatherWarning.Type.DAILY_RANGE,
                    "일교차 " + dayRange + "°",
                    "일교차가 커요 (" + dayRange + "°). 겉옷을 챙기세요."));
        }
        if (today != null) {
            addCommonWarnings(today, list);
        }
        if (air != null && air.ordinal() >= AirQuality.Grade.BAD.ordinal()) {
            list.add(new WeatherWarning(WeatherWarning.Type.DUST,
                    "미세먼지 " + air.label,
                    "미세먼지 " + air.label + ": 마스크를 챙기고, 니트·플리스는 털어서 보관하세요."));
        }
        return list;
    }

    /** 코디 화면 경고 (활동 시간 기준). 요약이 null이면 빈 목록. */
    public static List<WeatherWarning> activityWarnings(Summary activity) {
        List<WeatherWarning> list = new ArrayList<>();
        if (activity == null) {
            return list;
        }
        long range = round(activity.maxTemp) - round(activity.minTemp);
        if (range >= ACTIVITY_RANGE_LIMIT) {
            list.add(new WeatherWarning(WeatherWarning.Type.ACTIVITY_RANGE,
                    "기온 차 " + range + "°",
                    "활동 중 기온 차가 " + range + "°예요. 겹쳐 입고 단계별로 벗으세요."));
        }
        addCommonWarnings(activity, list);
        return list;
    }

    /** 홈·코디에 똑같이 들어가는 경고: 급격한 하강, 비, 바람, 폭염, 한파. */
    private static void addCommonWarnings(Summary s, List<WeatherWarning> list) {
        Drop drop = findSharpDrop(s.points);
        if (drop != null) {
            list.add(new WeatherWarning(WeatherWarning.Type.SHARP_DROP,
                    "급격한 기온 하강",
                    "급격히 추워져요: " + hourText(drop.from.time) + "→" + hourText(drop.to.time)
                            + " " + Math.round(drop.degrees) + "° 하강"));
        }

        if (s.maxPop >= RAIN_POP_LIMIT && s.rainStart != null) {
            String when = rainStartText(s.rainStart, s.points.get(0).time);
            list.add(new WeatherWarning(WeatherWarning.Type.RAIN,
                    when + "부터 비",
                    when + "부터 비 (강수확률 최대 " + Math.round(s.maxPop * 100)
                            + "%). 우산을 챙기고 흰 신발은 피하세요."));
        }

        boolean windy = s.maxWind >= WIND_LIMIT;
        boolean gusty = s.maxGust != null && s.maxGust >= GUST_LIMIT;
        if (windy || gusty) {
            String detail = String.format(Locale.KOREA, "풍속 %.1fm/s", s.maxWind);
            if (s.maxGust != null) {
                detail += String.format(Locale.KOREA, " · 돌풍 %.1fm/s", s.maxGust);
            }
            list.add(new WeatherWarning(WeatherWarning.Type.WIND,
                    "강풍",
                    "바람이 강해요 (" + detail + "). 방풍 아우터와 비니를 추천해요."));
        }

        if (round(s.maxFeels) >= HEAT_FEELS_LIMIT) {
            list.add(new WeatherWarning(WeatherWarning.Type.HEAT,
                    "폭염",
                    "폭염: 밝은 색·통풍 잘 되는 옷, 모자·물 챙기기"));
        }
        if (round(s.minFeels) <= COLD_FEELS_LIMIT) {
            list.add(new WeatherWarning(WeatherWarning.Type.COLD,
                    "한파",
                    "한파: 노출 부위 가리기, 장갑·목도리·핫팩"));
        }
    }

    /** "15시", 다음 날이면 "내일 2시". 정각이 아니면 현재 날씨 칸이라서 "지금". */
    private static String rainStartText(LocalDateTime rainStart, LocalDateTime firstTime) {
        if (rainStart.getMinute() != 0) {
            return "지금";
        }
        String hour = rainStart.getHour() + "시";
        if (rainStart.toLocalDate().isAfter(firstTime.toLocalDate())) {
            return "내일 " + hour;
        }
        return hour;
    }

    /** "15시" 또는 정각이 아니면 "15:20" */
    private static String hourText(LocalDateTime time) {
        if (time.getMinute() == 0) {
            return time.getHour() + "시";
        }
        return String.format(Locale.KOREA, "%d:%02d", time.getHour(), time.getMinute());
    }

    private static long round(double value) {
        return Math.round(value);
    }
}
