package com.juhan.wearcast.data;

import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.data.model.Wind;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherPoint;

import java.util.ArrayList;
import java.util.List;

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

    public WeatherData(double lat, double lon, CurrentWeatherResponse current,
                       ForecastResponse forecast, AirPollutionResponse air, long fetchedAtMillis) {
        this.lat = lat;
        this.lon = lon;
        this.current = current;
        this.forecast = forecast;
        this.air = air;
        this.fetchedAtMillis = fetchedAtMillis;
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

    // wind 자체가 없을 수도 있어서 null을 먼저 확인한다.
    private static double windSpeed(Wind wind) {
        return wind != null ? wind.speed : 0;
    }

    private static Double gust(Wind wind) {
        return wind != null ? wind.gust : null;
    }
}
