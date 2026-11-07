package com.juhan.wearcast.data.model;

import com.google.gson.annotations.SerializedName;

/**
 * 응답의 "main" 부분: 기온, 체감온도, 습도.
 * Current Weather와 Forecast가 같은 모양이라 함께 쓴다.
 * units=metric 이라 기온은 °C 단위다.
 */
public class WeatherMain {
    public double temp;

    // JSON 이름(feels_like)과 Java 변수 이름(feelsLike)이 달라서 @SerializedName으로 연결한다.
    @SerializedName("feels_like")
    public double feelsLike;

    @SerializedName("temp_min")
    public double tempMin;

    @SerializedName("temp_max")
    public double tempMax;

    public int humidity; // %
}
