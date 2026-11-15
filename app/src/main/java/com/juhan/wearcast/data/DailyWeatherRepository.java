package com.juhan.wearcast.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.DailyWeather;
import com.juhan.wearcast.data.db.DailyWeatherDao;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordDao;
import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.domain.ForecastChange;
import com.juhan.wearcast.domain.HourlyValues;
import com.juhan.wearcast.domain.WeatherPoint;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 하루 날씨 기록(DailyWeather) 저장·조회.
 *
 * ⚠ 이 클래스의 메서드는 DB를 바로 읽고 쓰므로 **백그라운드 스레드에서만** 부른다.
 *   (HomeViewModel이 ExecutorService 안에서 부른다)
 */
public class DailyWeatherRepository {

    /** 위도·경도가 이만큼(약 10km) 넘게 바뀌면 다른 곳으로 보고 시간별 값을 새로 모은다. */
    private static final double SAME_PLACE_DEGREES = 0.1;

    /** 3단계에서 쓰던 SharedPreferences 파일 이름 (지금은 안 쓴다, 남은 파일을 지우기 위해서만 필요) */
    private static final String OLD_TEMPERATURE_LOG_PREFS = "temperature_log";

    /** 저장 결과: 오늘·어제 시간별 체감과 하루 최저·최고. */
    public static class Recorded {
        public final Double[] todayFeels;
        /** 어제 기록이 없으면 null */
        public final Double[] yesterdayFeels;
        public final DailyTemperature.Result dayTemp;

        Recorded(Double[] todayFeels, Double[] yesterdayFeels, DailyTemperature.Result dayTemp) {
            this.todayFeels = todayFeels;
            this.yesterdayFeels = yesterdayFeels;
            this.dayTemp = dayTemp;
        }
    }

    private final Context appContext;
    private final DailyWeatherDao dao;
    private final WearRecordDao wearRecordDao;

    public DailyWeatherRepository(Context context) {
        appContext = context.getApplicationContext();
        dao = AppDatabase.getInstance(context).dailyWeatherDao();
        wearRecordDao = AppDatabase.getInstance(context).wearRecordDao();
    }

    /** from 날짜 이후의 하루 날씨 기록 (LiveData라서 메인 스레드에서 불러도 된다) */
    public LiveData<List<DailyWeather>> observeSince(LocalDate from) {
        return dao.observeSince(from.toString());
    }

    /**
     * 이번에 받은 날씨를 오늘 기록에 합쳐 저장하고, 하루 최저·최고와 어제 기록을 돌려준다.
     *
     * @param hourly   현재 날씨 + 1시간 단위 예보 (WeatherAnalyzer.toHourly 결과)
     * @param humidity 현재 습도 (%)
     */
    public Recorded recordToday(LocalDate today, List<WeatherPoint> hourly, int humidity,
                                double lat, double lon) {
        DailyWeather row = dao.get(today.toString());
        Double[] temps;
        Double[] feels;
        if (row == null) {
            row = new DailyWeather();
            row.date = today.toString();
            temps = HourlyValues.empty();
            feels = HourlyValues.empty();
        } else if (isFarAway(row, lat, lon)) {
            // 다른 동네로 옮겼으면 아까 동네의 시간별 기온은 버린다.
            temps = HourlyValues.empty();
            feels = HourlyValues.empty();
            row.humidity = null;
        } else {
            temps = HourlyValues.parse(row.hourlyTemps);
            feels = HourlyValues.parse(row.hourlyFeels);
        }

        // 1) 지금부터 오늘 자정까지의 칸을 새 값으로 덮어쓴다 (지난 시간 칸은 그대로 남는다)
        HourlyValues.fill(temps, feels, hourly, today);

        // 2) 저장된 칸 + 남은 예보 → 하루 최저·최고
        DailyTemperature.Result dayTemp = DailyTemperature.calculate(
                HourlyValues.toRecords(temps, today), hourly, today);

        // 3) 저장
        row.lat = lat;
        row.lon = lon;
        row.hourlyTemps = HourlyValues.format(temps);
        row.hourlyFeels = HourlyValues.format(feels);
        row.dayMin = dayTemp.min;
        row.dayMax = dayTemp.max;
        row.humidity = row.humidity == null ? humidity : Math.max(row.humidity, humidity);
        dao.save(row);

        // 4) 어제 기록 (없으면 null)
        DailyWeather yesterday = dao.get(today.minusDays(1).toString());
        Double[] yesterdayFeels = yesterday != null ? HourlyValues.parse(yesterday.hourlyFeels) : null;

        deleteOldTemperatureLog();
        return new Recorded(feels, yesterdayFeels, dayTemp);
    }

    // ─────────────────────────── 10단계: 예보 변화 ───────────────────────────

    /**
     * 코디를 확정할 때: 그 활동 시간의 평균 예보 체감을 forecastAtConfirm에, 활동 중 최저·최고 체감을
     * actMin·actMax에 저장한다. 내일 코디면 내일 날짜 줄이 아직 없으므로 새로 만든다.
     *
     * @param hourly 지금 받은 1시간 단위 예보 (WeatherData.hourlyPoints)
     */
    public void saveConfirmForecast(LocalDate date, LocalTime start, LocalTime end,
                                    List<WeatherPoint> hourly, double actMin, double actMax) {
        DailyWeather row = dao.get(date.toString());
        if (row == null) {
            row = new DailyWeather();
            row.date = date.toString();
        }
        List<WeatherPoint> points = ForecastChange.withPastHours(
                HourlyValues.parse(row.hourlyFeels), date, hourly);
        row.forecastAtConfirm = ForecastChange.activityAverage(points, date, start, end);
        row.actMin = actMin;
        row.actMax = actMax;
        dao.save(row);
    }

    /**
     * 확정한 코디의 예보가 바뀌었는지: 지금 예보로 같은 활동 시간의 평균 체감을 다시 구해 비교한다.
     *
     * @return 바뀐 정도(°, 지금 − 확정 때). 3° 미만이거나 확정한 코디가 없거나 활동이 끝났으면 null
     */
    public Integer forecastChange(LocalDate date, List<WeatherPoint> hourly, LocalDateTime now) {
        DailyWeather row = dao.get(date.toString());
        if (row == null || row.forecastAtConfirm == null) {
            return null;
        }
        // 활동 시간은 그날 착용 기록(시간이 있는 첫 기록)에서 가져온다
        LocalTime start = null;
        LocalTime end = null;
        for (WearRecord r : wearRecordDao.getByDate(date.toString())) {
            if (r.startTime != null && r.endTime != null) {
                try {
                    start = LocalTime.parse(r.startTime);
                    end = LocalTime.parse(r.endTime);
                    break;
                } catch (DateTimeParseException e) {
                    // 잘못 저장된 시간이면 다음 기록을 본다
                }
            }
        }
        if (start == null) {
            return null; // 확정을 취소했거나 시간 없는 기록뿐
        }
        LocalDateTime to = end.isAfter(start) ? date.atTime(end) : date.plusDays(1).atTime(end);
        if (now.isAfter(to)) {
            return null; // 활동이 이미 끝났다
        }
        List<WeatherPoint> points = ForecastChange.withPastHours(
                HourlyValues.parse(row.hourlyFeels), date, hourly);
        Double current = ForecastChange.activityAverage(points, date, start, end);
        return ForecastChange.changeToShow(row.forecastAtConfirm, current);
    }

    private static boolean isFarAway(DailyWeather row, double lat, double lon) {
        return Math.abs(row.lat - lat) >= SAME_PLACE_DEGREES
                || Math.abs(row.lon - lon) >= SAME_PLACE_DEGREES;
    }

    /** 3단계의 SharedPreferences 기온 기록 파일이 남아 있으면 지운다 (없으면 아무 일도 안 함). */
    private void deleteOldTemperatureLog() {
        appContext.deleteSharedPreferences(OLD_TEMPERATURE_LOG_PREFS);
    }
}
