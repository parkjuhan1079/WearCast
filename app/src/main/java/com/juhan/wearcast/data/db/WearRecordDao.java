package com.juhan.wearcast.data.db;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.List;

/**
 * 착용 기록(wear_record)과 기록-옷 연결(wear_record_item) 읽고 쓰기.
 * 모든 메서드는 백그라운드 스레드에서 부른다.
 */
@Dao
public abstract class WearRecordDao {

    @Insert
    public abstract long insertRecord(WearRecord record);

    @Insert
    public abstract void insertItems(List<WearRecordItem> items);

    @Update
    public abstract void updateRecord(WearRecord record);

    /** 기록을 지우면 CASCADE 때문에 연결된 WearRecordItem도 같이 지워진다. */
    @Delete
    public abstract void deleteRecord(WearRecord record);

    @Query("DELETE FROM wear_record_item WHERE recordId = :recordId")
    public abstract void deleteItemsOf(long recordId);

    /**
     * 기록 + 입은 옷 목록을 한 번에 저장한다.
     * @Transaction: 중간에 실패하면 전부 취소해서, 옷 없는 기록이 남지 않게 한다.
     */
    @Transaction
    public long insertWithItems(WearRecord record, List<WearRecordItem> items) {
        long id = insertRecord(record);
        for (WearRecordItem item : items) {
            item.recordId = id;
        }
        insertItems(items);
        return id;
    }

    @Query("SELECT * FROM wear_record WHERE date = :date ORDER BY seq")
    public abstract List<WearRecord> getByDate(String date);

    /** from 날짜 이후(포함)의 기록. 날짜 글자가 "yyyy-MM-dd"라서 글자 비교로 날짜 순서가 맞다. */
    @Query("SELECT * FROM wear_record WHERE date >= :from ORDER BY date, seq")
    public abstract List<WearRecord> getSince(String from);

    @Query("SELECT * FROM wear_record_item WHERE recordId = :recordId")
    public abstract List<WearRecordItem> getItemsOf(long recordId);

    /** 이 옷이 들어간 기록들 (게이지 계산·착용 기록 표시용) */
    @Query("SELECT wear_record.* FROM wear_record "
            + "INNER JOIN wear_record_item ON wear_record.id = wear_record_item.recordId "
            + "WHERE wear_record_item.itemId = :itemId ORDER BY date, seq")
    public abstract List<WearRecord> getRecordsOfItem(long itemId);
}
