package com.juhan.wearcast.data;

import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Query;

/**
 * OpenWeather API 주소 목록 (Retrofit 인터페이스).
 * 메서드 몸통은 없고, Retrofit이 이 선언을 보고 실제 HTTP 요청 코드를 만들어 준다.
 * 기본 주소: https://api.openweathermap.org/
 */
public interface WeatherApi {

    /** 현재 날씨. 예) /data/2.5/weather?lat=37.5&lon=126.9&units=metric&lang=kr&appid=키 */
    @GET("data/2.5/weather")
    Call<CurrentWeatherResponse> getCurrentWeather(
            @Query("lat") double lat,
            @Query("lon") double lon,
            @Query("units") String units,
            @Query("lang") String lang,
            @Query("appid") String apiKey);

    /** 5일 / 3시간 간격 예보. */
    @GET("data/2.5/forecast")
    Call<ForecastResponse> getForecast(
            @Query("lat") double lat,
            @Query("lon") double lon,
            @Query("units") String units,
            @Query("lang") String lang,
            @Query("appid") String apiKey);

    /** 대기 오염 (미세먼지). units·lang 파라미터는 없다. */
    @GET("data/2.5/air_pollution")
    Call<AirPollutionResponse> getAirPollution(
            @Query("lat") double lat,
            @Query("lon") double lon,
            @Query("appid") String apiKey);
}
