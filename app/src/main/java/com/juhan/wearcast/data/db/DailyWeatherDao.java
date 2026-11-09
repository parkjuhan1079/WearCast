package com.juhan.wearcast.data.db;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

/** 하루 날씨 기록 읽고 쓰기. LiveData가 아닌 메서드는 백그라운드 스레드에서 부른다. */
@Dao
public interface DailyWeatherDao {

    /** REPLACE: 같은 날짜 줄이 이미 있으면 새 값으로 바꾼다 (없으면 새로 넣는다). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void save(DailyWeather weather);

    /** 그날 기록. 없으면 null. */
    @Query("SELECT * FROM daily_weather WHERE date = :date")
    DailyWeather get(String date);

    /** from 날짜(포함) 이후의 기록. 세탁한 날의 습도(세탁 중 +1일)를 찾는 데 쓴다. */
    @Query("SELECT * FROM daily_weather WHERE date >= :from ORDER BY date")
    LiveData<List<DailyWeather>> observeSince(String from);
}
