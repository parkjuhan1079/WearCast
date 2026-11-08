package com.juhan.wearcast.domain;

import java.time.LocalDateTime;

/**
 * 어느 한 시각의 날씨 값 (현재 날씨 1개, 또는 예보 1칸, 또는 보간으로 만든 1시간 칸).
 * API 응답 모양과 상관없이 로직에서 쓰기 쉽게 필요한 값만 모았다.
 * 시각은 이미 한국 시간(Asia/Seoul)으로 바꾼 값이다.
 */
public class WeatherPoint {
    public final LocalDateTime time;
    public final double temp;        // 기온 °C
    public final double feelsLike;   // 체감온도 °C
    public final double pop;         // 강수확률 0~1
    public final double windSpeed;   // 풍속 m/s
    /** 돌풍 m/s. 응답에 없을 수 있어서 null 가능. */
    public final Double gust;

    public WeatherPoint(LocalDateTime time, double temp, double feelsLike, double pop,
                        double windSpeed, Double gust) {
        this.time = time;
        this.temp = temp;
        this.feelsLike = feelsLike;
        this.pop = pop;
        this.windSpeed = windSpeed;
        this.gust = gust;
    }

    @Override
    public String toString() {
        return time + " " + temp + "° (체감 " + feelsLike + "°, 강수 " + pop + ")";
    }
}
