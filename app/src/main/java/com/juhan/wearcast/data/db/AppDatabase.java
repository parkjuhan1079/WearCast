package com.juhan.wearcast.data.db;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * 앱의 DB (파일 이름 wearcast.db). 표 5개를 가진다.
 * DB를 여는 일은 무거워서 앱 전체에서 하나만 만들어 같이 쓴다(싱글톤).
 *
 * version: 표 모양(칸)을 바꾸면 숫자를 올리고 옮기는 방법(Migration)을 적어야 한다.
 * exportSchema = false: 표 모양을 JSON 파일로 따로 내보내지 않는다 (개인 프로젝트라 필요 없음).
 *
 * 버전 기록
 *   1: 4단계 처음 만든 표
 *   2: 9단계 care_event에 checkDate 칸 추가 ("냄새 아직 남아"라고 답한 날)
 */
@Database(entities = {ClothingItem.class, WearRecord.class, WearRecordItem.class,
        CareEvent.class, DailyWeather.class},
        version = 2, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    /** DB 파일 이름 (시연 모드 스냅샷이 이 파일과 -wal·-shm을 복사한다) */
    public static final String DB_NAME = "wearcast.db";

    private static volatile AppDatabase instance;

    /**
     * 1 → 2: care_event 표에 checkDate 칸(글자, 비어 있어도 됨)을 더한다.
     * ALTER TABLE ... ADD COLUMN은 기존 줄을 그대로 두고 칸만 늘리므로 옷장·착용 기록이 그대로 남는다.
     * (fallbackToDestructiveMigration은 DB를 지우고 새로 만들어서 데이터가 사라지므로 쓰지 않는다)
     */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE care_event ADD COLUMN checkDate TEXT");
        }
    };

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
                                    AppDatabase.class, DB_NAME)
                            .addMigrations(MIGRATION_1_2)
                            .build();
                }
            }
        }
        return instance;
    }

    /**
     * DB를 닫는다 (시연 모드를 끌 때 스냅샷 파일로 되돌리기 전에).
     * 다음에 getInstance()를 부르면 되돌린 파일로 새로 연다.
     */
    public static void closeInstance() {
        synchronized (AppDatabase.class) {
            if (instance != null) {
                instance.close();
                instance = null;
            }
        }
    }
}
