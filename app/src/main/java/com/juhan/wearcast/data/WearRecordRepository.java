package com.juhan.wearcast.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordDao;
import com.juhan.wearcast.data.db.WearRecordItem;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 착용 기록(WearRecord + WearRecordItem) 저장·조회 창구.
 * - 읽기: Room의 LiveData (기록이 바뀌면 자동으로 새 값이 온다)
 * - 쓰기: 메인 스레드에서 하면 안 되므로 ExecutorService(백그라운드 스레드)에서 실행한다.
 */
public class WearRecordRepository {

    // 쓰기 순서가 섞이지 않게 스레드 하나를 같이 쓴다.
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final WearRecordDao dao;

    public WearRecordRepository(Context context) {
        dao = AppDatabase.getInstance(context).wearRecordDao();
    }

    /** from 날짜(포함) 이후의 기록 + 입은 옷 */
    public LiveData<List<RecordWithItems>> observeSince(LocalDate from) {
        return dao.observeWithItemsSince(from.toString());
    }

    /** 모든 기록 + 입은 옷 (세탁 게이지 계산용) */
    public LiveData<List<RecordWithItems>> observeAll() {
        return dao.observeAllWithItems();
    }

    /** "이걸로 입을게": 하루 순번을 붙여 기록과 옷을 함께 저장한다. */
    public void saveOutfit(WearRecord record, List<WearRecordItem> items,
                           ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            dao.insertNextSeq(record, items);
            if (onDone != null) {
                onDone.onDone();
            }
        });
    }

    /** "다시 고르기": 확정한 기록을 지운다. */
    public void deleteRecord(long recordId, ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            dao.deleteById(recordId);
            if (onDone != null) {
                onDone.onDone();
            }
        });
    }
}
