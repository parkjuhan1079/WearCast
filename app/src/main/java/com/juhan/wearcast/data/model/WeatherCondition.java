package com.juhan.wearcast.data.model;

/**
 * 응답의 "weather" 배열 한 칸: 날씨 설명(lang=kr이라 한국어)과 아이콘 코드(예: "10d").
 */
public class WeatherCondition {
    public int id;
    public String main;
    public String description;
    public String icon;
}
