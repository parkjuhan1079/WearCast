package com.juhan.wearcast.data.model;

import java.util.List;

/**
 * Current Weather API(/data/2.5/weather) 응답.
 * Gson이 JSON을 이 클래스의 필드 이름에 맞춰 자동으로 채워준다.
 */
public class CurrentWeatherResponse {
    public long dt;          // 측정 시각 (UTC 기준 초)
    public String name;      // API가 주는 지역 이름 (영어일 수 있음)
    public WeatherMain main;
    public Wind wind;
    public List<WeatherCondition> weather;

    /** weather 배열의 첫 칸. 배열이 비어 있으면 null. */
    public WeatherCondition firstCondition() {
        if (weather == null || weather.isEmpty()) {
            return null;
        }
        return weather.get(0);
    }
}
