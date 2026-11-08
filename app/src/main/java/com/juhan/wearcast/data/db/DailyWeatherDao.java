package com.juhan.wearcast.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

/** 하루 날씨 기록 읽고 쓰기. 백그라운드 스레드에서 부른다. */
@Dao
public interface DailyWeatherDao {

    /** REPLACE: 같은 날짜 줄이 이미 있으면 새 값으로 바꾼다 (없으면 새로 넣는다). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void save(DailyWeather weather);

    /** 그날 기록. 없으면 null. */
    @Query("SELECT * FROM daily_weather WHERE date = :date")
    DailyWeather get(String date);
}
