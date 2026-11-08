package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * 하루 날씨 기록 (PLAN 5.2절). 하루에 한 줄이고, 앱을 열어 날씨를 받을 때마다 갱신한다.
 * 과거 날씨 API는 유료라서, 이렇게 앱이 직접 저장해 두고 "어제보다 N°"를 계산한다.
 *
 * 시간별 기온·체감은 24칸을 글자 한 줄로 저장한다 (HourlyValues 참고).
 * 지나간 시간 칸은 마지막으로 받은 값이 남아 있어서, 저녁에 열어도 낮 최고기온을 알 수 있다.
 * (3단계의 TemperatureLog(SharedPreferences)가 하던 일을 여기로 옮겼다)
 *
 * Double(대문자)은 값이 없을 때 null을 넣을 수 있다. 소문자 double은 null이 안 된다.
 */
@Entity(tableName = "daily_weather")
public class DailyWeather {

    /** 날짜 "2026-11-08" (하루 한 줄이라 날짜를 기본 키로 쓴다) */
    @PrimaryKey
    @NonNull
    public String date = "";

    /** 하루 최저·최고 기온 */
    public Double dayMin;
    public Double dayMax;

    /** 확정한 코디의 활동 시간 중 최저·최고 체감 (7단계에서 채운다) */
    public Double actMin;
    public Double actMax;

    /** 그날 받은 현재 습도 중 가장 높은 값 (%). 세탁 건조 기간 계산용 */
    public Integer humidity;

    /** 코디를 확정할 때의 예보 체감 (10단계 "예보가 바뀌었어요"에서 쓴다) */
    public Double forecastAtConfirm;

    /** 기록한 위치. 위치가 크게 바뀌면 다른 동네 기온이 섞이지 않게 시간별 값을 지운다. */
    public double lat;
    public double lon;

    /** 0~23시 기온 (쉼표로 구분한 24칸) */
    public String hourlyTemps;

    /** 0~23시 체감온도 (쉼표로 구분한 24칸) */
    public String hourlyFeels;
}
