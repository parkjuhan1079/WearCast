package com.juhan.wearcast.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Air Pollution API(/data/2.5/air_pollution) 응답.
 * OpenWeather 자체 등급(aqi 1~5)은 한국 기준과 달라서 쓰지 않고,
 * PM10·PM2.5 수치로 한국 예보 등급을 직접 계산한다 (domain/AirQuality).
 */
public class AirPollutionResponse {
    public List<Item> list;

    public static class Item {
        public long dt;
        public Components components;
    }

    /** 오염 물질 농도 (단위: μg/m³). */
    public static class Components {
        public double pm10;

        @SerializedName("pm2_5")
        public double pm25;
    }

    /** list의 첫 칸. 없으면 null. */
    public Item firstItem() {
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0);
    }
}
