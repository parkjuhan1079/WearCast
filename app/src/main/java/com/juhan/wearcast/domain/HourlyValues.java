package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 하루 24시간의 값(0시~23시)을 DB에 글자 한 줄로 저장하고 다시 읽는 도우미.
 *
 * 저장 모양: 값 24개를 쉼표로 이어 붙이고, 값이 없는 시간은 비워 둔다.
 *   예) ",,,,,,,4.5,5.1,6.0,,,,,,,,,,,,,,"  (7·8·9시만 값이 있음)
 *
 * Room은 배열을 바로 저장하지 못해서, 이렇게 글자로 바꿔 한 칸(column)에 넣는다.
 */
public final class HourlyValues {

    public static final int HOURS = 24;

    private HourlyValues() {
    }

    /** 빈 24칸 (모두 null) */
    public static Double[] empty() {
        return new Double[HOURS];
    }

    /**
     * 1시간 단위 날씨 중 date 날짜의 칸을 시간 자리에 써 넣는다 (기존 값은 새 값으로 덮어쓴다).
     * 이미 지나간 시간은 points에 없으므로 예전에 저장한 값이 그대로 남는다.
     * 그래서 저녁에 열어도 아침·낮에 저장해 둔 기온을 쓸 수 있다.
     */
    public static void fill(Double[] temps, Double[] feels, List<WeatherPoint> points,
                            LocalDate date) {
        for (WeatherPoint p : points) {
            if (!p.time.toLocalDate().equals(date)) {
                continue; // 내일 예보는 오늘 기록에 넣지 않는다
            }
            int h = p.time.getHour();
            temps[h] = p.temp;
            feels[h] = p.feelsLike;
        }
    }

    /** 24칸 기온 → DailyTemperature에 넘길 기록 목록 (h시 정각에 잰 값으로 본다) */
    public static List<DailyTemperature.Record> toRecords(Double[] temps, LocalDate date) {
        List<DailyTemperature.Record> list = new ArrayList<>();
        for (int h = 0; h < HOURS; h++) {
            if (temps[h] != null) {
                list.add(new DailyTemperature.Record(date.atTime(h, 0), temps[h]));
            }
        }
        return list;
    }

    /** 글자 → 24칸. null이거나 망가진 글자면 빈 칸으로 처리한다. */
    public static Double[] parse(String text) {
        Double[] values = empty();
        if (text == null || text.isEmpty()) {
            return values;
        }
        // split(",", -1): 끝쪽의 빈 칸도 버리지 않고 남긴다.
        String[] parts = text.split(",", -1);
        for (int h = 0; h < HOURS && h < parts.length; h++) {
            if (parts[h].isEmpty()) {
                continue;
            }
            try {
                values[h] = Double.parseDouble(parts[h]);
            } catch (NumberFormatException e) {
                values[h] = null; // 잘못 저장된 칸은 없는 값으로 본다
            }
        }
        return values;
    }

    /** 24칸 → 글자 (소수 첫째 자리까지) */
    public static String format(Double[] values) {
        StringBuilder sb = new StringBuilder();
        for (int h = 0; h < HOURS; h++) {
            if (h > 0) {
                sb.append(',');
            }
            if (values[h] != null) {
                sb.append(Math.round(values[h] * 10) / 10.0);
            }
        }
        return sb.toString();
    }
}
