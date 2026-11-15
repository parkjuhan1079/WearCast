package com.juhan.wearcast.data;

import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.data.model.Wind;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherPoint;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 한 번에 받아 온 날씨 정보 묶음 (현재 + 예보 + 미세먼지).
 * Forecast는 3단계 시간별 날씨 화면에서도 다시 쓴다.
 */
public class WeatherData {
    public final double lat;
    public final double lon;
    public final CurrentWeatherResponse current;
    public final ForecastResponse forecast;
    /** 미세먼지 호출만 실패했을 수도 있으므로 null일 수 있다. */
    public final AirPollutionResponse air;
    /** 받아 온 시각 (System.currentTimeMillis) */
    public final long fetchedAtMillis;
    /** 시연 모드에서 직접 입력한 날씨 (미세먼지 카드를 숨긴다) */
    public final boolean demo;

    public WeatherData(double lat, double lon, CurrentWeatherResponse current,
                       ForecastResponse forecast, AirPollutionResponse air, long fetchedAtMillis) {
        this(lat, lon, current, forecast, air, fetchedAtMillis, false);
    }

    public WeatherData(double lat, double lon, CurrentWeatherResponse current,
                       ForecastResponse forecast, AirPollutionResponse air, long fetchedAtMillis,
                       boolean demo) {
        this.lat = lat;
        this.lon = lon;
        this.current = current;
        this.forecast = forecast;
        this.air = air;
        this.fetchedAtMillis = fetchedAtMillis;
        this.demo = demo;
    }

    /**
     * 현재 날씨 → WeatherPoint (분석 로직용).
     * 현재 날씨 API에는 강수확률이 없어서, 지금 비·눈이 오면 100%, 아니면 첫 예보 칸의 값을 쓴다.
     */
    public WeatherPoint currentPoint() {
        double pop = 0;
        WeatherCondition condition = current.firstCondition();
        // 날씨 id 200~699 = 뇌우·이슬비·비·눈 (OpenWeather 날씨 코드)
        if (condition != null && condition.id >= 200 && condition.id < 700) {
            pop = 1.0;
        } else if (forecast.list != null) {
            for (ForecastResponse.Item item : forecast.list) {
                if (item != null) {
                    pop = item.pop;
                    break;
                }
            }
        }
        return new WeatherPoint(WeatherAnalyzer.toSeoulTime(current.dt),
                current.main.temp, current.main.feelsLike, pop,
                windSpeed(current.wind), gust(current.wind));
    }

    /** 3시간 예보 → WeatherPoint 목록. main이 빠진 칸은 건너뛴다. */
    public List<WeatherPoint> forecastPoints() {
        List<WeatherPoint> points = new ArrayList<>();
        if (forecast.list == null) {
            return points;
        }
        for (ForecastResponse.Item item : forecast.list) {
            if (item == null || item.main == null) {
                continue;
            }
            points.add(new WeatherPoint(WeatherAnalyzer.toSeoulTime(item.dt),
                    item.main.temp, item.main.feelsLike, item.pop,
                    windSpeed(item.wind), gust(item.wind)));
        }
        return points;
    }

    /** 현재 날씨를 첫 점으로 넣고 1시간 단위로 보간한 목록. */
    public List<WeatherPoint> hourlyPoints() {
        return WeatherAnalyzer.toHourly(currentPoint(), forecastPoints());
    }

    /** 지금 비·눈이 오는지 (날씨 id 200~699) */
    public boolean isRainingNow() {
        WeatherCondition condition = current.firstCondition();
        return condition != null && condition.id >= 200 && condition.id < 700;
    }

    /** 현재 습도 (%). 응답에 없으면 null */
    public Integer currentHumidity() {
        return current.main != null ? current.main.humidity : null;
    }

    /**
     * 3시간 예보를 날짜별로 묶어 하루 최대 강수확률·평균 습도를 구한다 (빨래 날 추천용).
     * 날짜는 한국 시간 기준이고, 날짜 순서대로 돌려준다.
     */
    public List<LaundryCalculator.DayWeather> dayWeathers() {
        // TreeMap: 키(날짜) 순서로 정렬해서 보관하는 Map
        Map<LocalDate, double[]> byDate = new TreeMap<>(); // [최대 강수확률, 습도 합, 칸 수]
        if (forecast.list != null) {
            for (ForecastResponse.Item item : forecast.list) {
                if (item == null || item.main == null) {
                    continue;
                }
                LocalDate date = WeatherAnalyzer.toSeoulTime(item.dt).toLocalDate();
                double[] v = byDate.get(date);
                if (v == null) {
                    v = new double[3];
                    byDate.put(date, v);
                }
                v[0] = Math.max(v[0], item.pop);
                v[1] += item.main.humidity;
                v[2]++;
            }
        }
        List<LaundryCalculator.DayWeather> days = new ArrayList<>();
        for (Map.Entry<LocalDate, double[]> e : byDate.entrySet()) {
            double[] v = e.getValue();
            days.add(new LaundryCalculator.DayWeather(e.getKey(), v[0],
                    (int) Math.round(v[1] / v[2])));
        }
        return days;
    }

    // wind 자체가 없을 수도 있어서 null을 먼저 확인한다.
    private static double windSpeed(Wind wind) {
        return wind != null ? wind.speed : 0;
    }

    private static Double gust(Wind wind) {
        return wind != null ? wind.gust : null;
    }
}
