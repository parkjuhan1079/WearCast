package com.juhan.wearcast.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/** 냄새·오염 기록 읽고 쓰기. 백그라운드 스레드에서 부른다. */
@Dao
public interface CareEventDao {

    @Insert
    long insert(CareEvent event);

    @Update
    void update(CareEvent event);

    @Query("SELECT * FROM care_event WHERE itemId = :itemId ORDER BY date")
    List<CareEvent> getByItem(long itemId);

    /** 아직 해결 안 된 기록 (환기 중 확인 카드용) */
    @Query("SELECT * FROM care_event WHERE resolved = 0 ORDER BY date")
    List<CareEvent> getUnresolved();
}
