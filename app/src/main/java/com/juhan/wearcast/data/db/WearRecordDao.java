package com.juhan.wearcast.data.db;

import androidx.lifecycle.LiveData;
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

    /**
     * 하루 순번을 정해서 저장한다: 그날 기록 중 가장 큰 순번 + 1.
     * 순번 읽기와 저장을 한 묶음(@Transaction)으로 해서 순번이 겹치지 않게 한다.
     */
    @Transaction
    public long insertNextSeq(WearRecord record, List<WearRecordItem> items) {
        record.seq = maxSeq(record.date) + 1;
        return insertWithItems(record, items);
    }

    /** 그날 가장 큰 순번. 기록이 없으면 0 */
    @Query("SELECT COALESCE(MAX(seq), 0) FROM wear_record WHERE date = :date")
    public abstract int maxSeq(String date);

    /** 기록 삭제 (연결된 WearRecordItem은 CASCADE로 같이 지워진다) */
    @Query("DELETE FROM wear_record WHERE id = :id")
    public abstract void deleteById(long id);

    /**
     * from 날짜 이후 기록 + 입은 옷들. LiveData라서 기록이 추가·삭제되면 자동으로 새 목록이 온다.
     * @Transaction: 기록과 옷 연결을 두 번에 나눠 읽으므로, 그 사이에 값이 바뀌지 않게 묶는다.
     */
    @Transaction
    @Query("SELECT * FROM wear_record WHERE date >= :from ORDER BY date, seq")
    public abstract LiveData<List<RecordWithItems>> observeWithItemsSince(String from);

    @Query("SELECT * FROM wear_record WHERE date = :date ORDER BY seq")
    public abstract List<WearRecord> getByDate(String date);

    /** from 날짜 이후(포함)의 기록. 날짜 글자가 "yyyy-MM-dd"라서 글자 비교로 날짜 순서가 맞다. */
    @Query("SELECT * FROM wear_record WHERE date >= :from ORDER BY date, seq")
    public abstract List<WearRecord> getSince(String from);

    @Query("SELECT * FROM wear_record_item WHERE recordId = :recordId")
    public abstract List<WearRecordItem> getItemsOf(long recordId);

    /**
     * 모든 기록 + 입은 옷들 (세탁 게이지 계산용).
     * 게이지는 "마지막 세탁 이후" 기록으로 계산하는데, 패딩처럼 30번 입어야 하는 옷은
     * 몇 달 전 기록도 필요해서 전부 읽는다. 기록을 고치거나 지우면 새 목록이 와서 게이지가 다시 계산된다.
     */
    @Transaction
    @Query("SELECT * FROM wear_record ORDER BY date, seq")
    public abstract LiveData<List<RecordWithItems>> observeAllWithItems();

    @Query("SELECT * FROM wear_record WHERE id = :id")
    public abstract WearRecord getById(long id);

    /** 그날 착용 기록들에 들어 있는 옷 id (중복 없이) */
    @Query("SELECT DISTINCT wear_record_item.itemId FROM wear_record_item "
            + "INNER JOIN wear_record ON wear_record.id = wear_record_item.recordId "
            + "WHERE wear_record.date = :date")
    public abstract List<Long> getItemIdsOn(String date);

    /** 그날 기록 + 입은 옷 (냄새·오염 기록 창에서 그날 입은 옷을 자동 선택할 때) */
    @Transaction
    @Query("SELECT * FROM wear_record WHERE date = :date ORDER BY seq")
    public abstract List<RecordWithItems> getWithItemsOn(String date);

    /**
     * 기록의 옷을 새 목록으로 바꾼다 (착용 기록 수정).
     * 지우기와 넣기를 한 묶음(@Transaction)으로 해서, 중간에 실패하면 원래대로 남는다.
     */
    @Transaction
    public void replaceItems(long recordId, List<WearRecordItem> items) {
        deleteItemsOf(recordId);
        for (WearRecordItem item : items) {
            item.recordId = recordId;
        }
        insertItems(items);
    }

    /** 이 옷이 들어간 기록들 (옷 상세의 착용 기록 표시용) */
    @Query("SELECT wear_record.* FROM wear_record "
            + "INNER JOIN wear_record_item ON wear_record.id = wear_record_item.recordId "
            + "WHERE wear_record_item.itemId = :itemId ORDER BY date, seq")
    public abstract List<WearRecord> getRecordsOfItem(long itemId);
}
