package com.juhan.wearcast.data.db;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/** 냄새·오염 기록 읽고 쓰기. LiveData가 아닌 메서드는 백그라운드 스레드에서 부른다. */
@Dao
public interface CareEventDao {

    @Insert
    long insert(CareEvent event);

    @Insert
    void insertAll(List<CareEvent> events);

    @Update
    void update(CareEvent event);

    @Update
    void updateAll(List<CareEvent> events);

    /**
     * 모든 기록 (세탁 게이지·환기 상태 계산용).
     * LiveData라서 기록을 넣거나 지우면 새 목록이 와서 게이지가 저절로 다시 계산된다.
     */
    @Query("SELECT * FROM care_event ORDER BY date, id")
    LiveData<List<CareEvent>> observeAll();

    @Query("SELECT * FROM care_event WHERE itemId = :itemId ORDER BY date")
    List<CareEvent> getByItem(long itemId);

    /** 아직 해결 안 된 기록 (환기 중 확인 카드용) */
    @Query("SELECT * FROM care_event WHERE resolved = 0 ORDER BY date")
    List<CareEvent> getUnresolved();

    /** 이 옷의 아직 안 빠진 냄새 기록 ("냄새 빠졌어?"에 답할 때 고친다) */
    @Query("SELECT * FROM care_event WHERE itemId = :itemId AND type = 'SMELL' AND resolved = 0")
    List<CareEvent> getUnresolvedSmell(long itemId);

    /** 그날 그 옷에 같은 종류 기록이 이미 있는지 (두 번 눌러도 한 번만 저장) */
    @Query("SELECT COUNT(*) FROM care_event WHERE date = :date AND itemId = :itemId AND type = :type")
    int count(String date, long itemId, String type);

    /** 착용 기록을 지울 때: 그날 그 옷들의 냄새·오염 기록을 지운다 */
    @Query("DELETE FROM care_event WHERE date = :date AND itemId IN (:itemIds)")
    void deleteOn(String date, List<Long> itemIds);
}
