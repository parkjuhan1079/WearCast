package com.juhan.wearcast.data.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * 앱의 DB (파일 이름 wearcast.db). 표 5개를 가진다.
 * DB를 여는 일은 무거워서 앱 전체에서 하나만 만들어 같이 쓴다(싱글톤).
 *
 * version: 표 모양(칸)을 바꾸면 숫자를 올리고 옮기는 방법(Migration)을 적어야 한다.
 * exportSchema = false: 표 모양을 JSON 파일로 따로 내보내지 않는다 (개인 프로젝트라 필요 없음).
 */
@Database(entities = {ClothingItem.class, WearRecord.class, WearRecordItem.class,
        CareEvent.class, DailyWeather.class},
        version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase instance;

    public abstract ClothingItemDao clothingItemDao();

    public abstract WearRecordDao wearRecordDao();

    public abstract CareEventDao careEventDao();

    public abstract DailyWeatherDao dailyWeatherDao();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            // synchronized: 두 스레드가 동시에 처음 부를 때 DB가 두 개 만들어지지 않게 한다.
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "wearcast.db").build();
                }
            }
        }
        return instance;
    }
}
