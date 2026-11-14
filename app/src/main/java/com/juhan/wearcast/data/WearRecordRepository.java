package com.juhan.wearcast.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.CareEventDao;
import com.juhan.wearcast.data.db.DailyWeather;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordDao;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.HourlyValues;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 착용 기록(WearRecord + WearRecordItem) 저장·조회 창구.
 * - 읽기: Room의 LiveData (기록이 바뀌면 자동으로 새 값이 온다)
 * - 쓰기: 메인 스레드에서 하면 안 되므로 ExecutorService(백그라운드 스레드)에서 실행한다.
 *
 * 게이지는 저장하지 않고 착용 기록에서 계산하므로, 기록을 고치거나 지우기만 하면
 * LaundryStates가 새 기록을 받아 게이지를 저절로 다시 계산한다.
 */
public class WearRecordRepository {

    // 쓰기 순서가 섞이지 않게 스레드 하나를 같이 쓴다.
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AppDatabase db;
    private final WearRecordDao dao;
    private final CareEventDao careDao;

    public WearRecordRepository(Context context) {
        db = AppDatabase.getInstance(context);
        dao = db.wearRecordDao();
        careDao = db.careEventDao();
    }

    /** from 날짜(포함) 이후의 기록 + 입은 옷 */
    public LiveData<List<RecordWithItems>> observeSince(LocalDate from) {
        return dao.observeWithItemsSince(from.toString());
    }

    /** 모든 기록 + 입은 옷 (세탁 게이지 계산용) */
    public LiveData<List<RecordWithItems>> observeAll() {
        return dao.observeAllWithItems();
    }

    /** 그날 기록 + 입은 옷 (백그라운드에서 읽어 콜백으로 돌려준다) */
    public void loadDay(LocalDate date, ClosetRepository.OnLoaded<List<RecordWithItems>> onLoaded) {
        executor.execute(() -> onLoaded.onLoaded(dao.getWithItemsOn(date.toString())));
    }

    /** 기록 하나 + 입은 옷 (착용 기록 수정 창용) */
    public void loadRecord(long recordId, ClosetRepository.OnLoaded<RecordWithItems> onLoaded) {
        executor.execute(() -> {
            WearRecord record = dao.getById(recordId);
            RecordWithItems r = null;
            if (record != null) {
                r = new RecordWithItems();
                r.record = record;
                r.items = dao.getItemsOf(recordId);
            }
            onLoaded.onLoaded(r);
        });
    }

    /**
     * "이걸로 입을게"·"코디 추가"·"어제 뭐 입었어?": 하루 순번(seq)을 붙여 기록과 옷을 함께 저장한다.
     * 하루 여러 번 저장하면 seq가 1, 2, 3 … 으로 늘어 각각 착용 1회가 된다.
     */
    public void saveOutfit(WearRecord record, List<WearRecordItem> items,
                           ClosetRepository.OnDone onDone) {
        saveOutfit(record, items, false, onDone);
    }

    /**
     * lookUpFeels가 true면 최고 체감(maxFeels)을 그날 하루 날씨 기록(DailyWeather)에서 찾아 채운다.
     * "어제 뭐 입었어?"처럼 나중에 넣는 기록에 쓴다. (DB를 읽어야 하므로 백그라운드에서 한다)
     * 순서: 활동 중 최고 체감(actMax) → 시간별 체감 최댓값 → 하루 최고기온 → 모르면 가중치 ×1
     */
    public void saveOutfit(WearRecord record, List<WearRecordItem> items, boolean lookUpFeels,
                           ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            if (lookUpFeels) {
                DailyWeather w = db.dailyWeatherDao().get(record.date);
                record.maxFeels = w == null
                        ? LaundryCalculator.feelsForLateRecord(null, null, null)
                        : LaundryCalculator.feelsForLateRecord(w.actMax,
                        HourlyValues.parse(w.hourlyFeels), w.dayMax);
            }
            dao.insertNextSeq(record, items);
            done(onDone);
        });
    }

    /**
     * 착용 기록 삭제 ("다시 고르기"도 이것을 쓴다).
     * 냄새·오염 기록(CareEvent)은 착용 기록과 직접 연결되어 있지 않으므로,
     * 지운 기록에 있던 옷 중 그날 다른 기록에 없는 옷의 그날 CareEvent를 같이 지운다.
     * runInTransaction: 기록 삭제와 CareEvent 정리를 한 묶음으로 처리한다.
     */
    public void deleteRecord(long recordId, ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            db.runInTransaction(() -> {
                WearRecord record = dao.getById(recordId);
                if (record == null) {
                    return;
                }
                List<Long> removed = itemIdsOf(dao.getItemsOf(recordId));
                dao.deleteById(recordId); // 연결된 WearRecordItem은 CASCADE로 같이 지워진다
                cleanUpCare(record.date, removed);
            });
            done(onDone);
        });
    }

    /**
     * 착용 기록 수정: 입은 옷을 새 목록으로 바꾼다.
     * 기록에서 뺀 옷도 그날 다른 기록에 없으면 그날 CareEvent를 정리한다.
     */
    public void updateItems(long recordId, List<WearRecordItem> items,
                            ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            db.runInTransaction(() -> {
                WearRecord record = dao.getById(recordId);
                if (record == null) {
                    return;
                }
                List<Long> before = itemIdsOf(dao.getItemsOf(recordId));
                dao.replaceItems(recordId, items);
                cleanUpCare(record.date, before);
            });
            done(onDone);
        });
    }

    /**
     * 그날 착용 기록에 더는 없는 옷의 그날 CareEvent를 지운다.
     * (어떤 옷을 지울지는 domain의 LaundryCalculator.careItemsToRemove가 정한다)
     */
    private void cleanUpCare(String date, List<Long> candidates) {
        List<Long> stillWorn = dao.getItemIdsOn(date);
        Set<Long> remove = LaundryCalculator.careItemsToRemove(candidates, stillWorn);
        if (!remove.isEmpty()) {
            careDao.deleteOn(date, new ArrayList<>(remove));
        }
    }

    private static List<Long> itemIdsOf(List<WearRecordItem> items) {
        List<Long> ids = new ArrayList<>();
        for (WearRecordItem i : items) {
            ids.add(i.itemId);
        }
        return ids;
    }

    private static void done(ClosetRepository.OnDone onDone) {
        if (onDone != null) {
            onDone.onDone();
        }
    }
}
