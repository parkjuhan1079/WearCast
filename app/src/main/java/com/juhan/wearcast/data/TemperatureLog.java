package com.juhan.wearcast.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.domain.WeatherAnalyzer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 오늘 받은 "현재 기온"을 SharedPreferences에 모아 두는 곳.
 * 저녁에 열어도 낮 최고기온을 알 수 있게 하기 위해서다 (DailyTemperature에서 사용).
 *
 * 저장 모양 (한 줄 문자열): "측정시각초:기온;측정시각초:기온;..."
 *  예) "1762480800:12.4;1762491600:15.1"
 *
 * - 날짜가 바뀌면 지난 기록은 지운다 (오늘 것만 필요).
 * - 위치가 크게 바뀌면(약 10km) 다른 동네 기온이 섞이지 않게 지운다.
 * - 4단계에서 Room(DailyWeather)을 만들면 그쪽으로 옮길 예정이다.
 */
public class TemperatureLog {

    private static final String PREFS = "temperature_log";
    private static final String KEY_DATE = "date";
    private static final String KEY_LAT = "lat";
    private static final String KEY_LON = "lon";
    private static final String KEY_RECORDS = "records";

    /** 위도·경도가 이만큼(약 10km) 넘게 바뀌면 다른 곳으로 본다. */
    private static final double SAME_PLACE_DEGREES = 0.1;

    private final SharedPreferences prefs;

    public TemperatureLog(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * 현재 기온 하나를 기록한다. 같은 측정 시각(dt)이 이미 있으면 다시 넣지 않는다.
     * (화면 회전 등으로 같은 응답을 여러 번 받아도 한 번만 저장된다)
     *
     * @param epochSeconds 현재 날씨 API의 dt (UTC 기준 초)
     */
    public void add(long epochSeconds, double temp, double lat, double lon) {
        String date = WeatherAnalyzer.toSeoulTime(epochSeconds).toLocalDate().toString();
        String records = prefs.getString(KEY_RECORDS, "");

        boolean sameDay = date.equals(prefs.getString(KEY_DATE, null));
        boolean samePlace = Math.abs(prefs.getFloat(KEY_LAT, 999f) - lat) < SAME_PLACE_DEGREES
                && Math.abs(prefs.getFloat(KEY_LON, 999f) - lon) < SAME_PLACE_DEGREES;
        if (!sameDay || !samePlace) {
            records = ""; // 날짜나 위치가 바뀌었으면 처음부터 다시 모은다
        }

        String prefix = epochSeconds + ":";
        if (records.startsWith(prefix) || records.contains(";" + prefix)) {
            return; // 이미 기록한 측정값
        }
        String item = epochSeconds + ":" + temp;
        records = records.isEmpty() ? item : records + ";" + item;

        // apply(): 파일 쓰기를 백그라운드에서 해서 화면이 멈추지 않는다.
        prefs.edit()
                .putString(KEY_DATE, date)
                .putFloat(KEY_LAT, (float) lat)
                .putFloat(KEY_LON, (float) lon)
                .putString(KEY_RECORDS, records)
                .apply();
    }

    /** today 날짜의 기록. 저장된 날짜가 다르면 빈 목록. */
    public List<DailyTemperature.Record> load(LocalDate today) {
        List<DailyTemperature.Record> list = new ArrayList<>();
        if (!today.toString().equals(prefs.getString(KEY_DATE, null))) {
            return list;
        }
        String records = prefs.getString(KEY_RECORDS, "");
        if (records.isEmpty()) {
            return list;
        }
        for (String item : records.split(";")) {
            String[] parts = item.split(":");
            if (parts.length != 2) {
                continue;
            }
            try {
                LocalDateTime time = WeatherAnalyzer.toSeoulTime(Long.parseLong(parts[0]));
                list.add(new DailyTemperature.Record(time, Double.parseDouble(parts[1])));
            } catch (NumberFormatException e) {
                // 잘못 저장된 칸은 건너뛴다
            }
        }
        return list;
    }
}
