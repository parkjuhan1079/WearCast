package com.juhan.wearcast.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * 5-day / 3-hour Forecast API(/data/2.5/forecast) 응답.
 * list에 3시간 간격 예보가 최대 40칸(5일) 들어 있다.
 */
public class ForecastResponse {
    public List<Item> list;
    public City city;

    /** 예보 한 칸 (3시간 단위). */
    public static class Item {
        public long dt;          // 예보 시각 (UTC 기준 초) → 화면에 쓸 때 Asia/Seoul로 바꾼다
        public WeatherMain main;
        public List<WeatherCondition> weather;
        public Wind wind;
        public double pop;       // 강수확률 0~1 (0.6 = 60%)

        @SerializedName("dt_txt")
        public String dtText;    // "2026-11-07 12:00:00" (UTC)
    }

    public static class City {
        public String name;
        public int timezone;     // UTC와의 차이(초)
    }
}
