package com.juhan.wearcast.data;

import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;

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
}
