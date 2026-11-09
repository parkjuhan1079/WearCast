package com.juhan.wearcast.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.ClothingItemDao;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordDao;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 옷장(ClothingItem) 저장·조회 창구.
 * - 읽기: Room이 돌려주는 LiveData를 그대로 넘긴다 (Room이 알아서 백그라운드에서 읽고, 바뀌면 다시 보내 준다).
 * - 쓰기(추가·수정·삭제): 메인 스레드에서 하면 안 되므로 ExecutorService(백그라운드 스레드)에서 실행한다.
 */
public class ClosetRepository {

    /** 작업이 끝나면 불리는 콜백. 백그라운드 스레드에서 불리니 화면을 바꿀 때는 postValue 등을 쓴다. */
    public interface OnDone {
        void onDone();
    }

    /** 백그라운드에서 읽은 결과를 돌려주는 콜백 (백그라운드 스레드에서 불린다) */
    public interface OnLoaded<T> {
        void onLoaded(T value);
    }

    // 모든 ClosetRepository가 스레드 하나를 같이 쓴다 → 저장 순서가 섞이지 않는다.
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AppDatabase db;
    private final ClothingItemDao dao;
    private final WearRecordDao wearRecordDao;

    public ClosetRepository(Context context) {
        db = AppDatabase.getInstance(context);
        dao = db.clothingItemDao();
        wearRecordDao = db.wearRecordDao();
    }

    // ─────────────────────────── 읽기 (LiveData) ───────────────────────────

    /** 옷장 전체. 옷을 추가·수정·삭제하면 자동으로 새 목록이 온다. */
    public LiveData<List<ClothingItem>> observeAll() {
        return dao.observeAll();
    }

    /** 옷 한 벌. 지워지면 null이 온다. */
    public LiveData<ClothingItem> observeItem(long id) {
        return dao.observeById(id);
    }

    /** 이 옷의 착용 기록 (옷 상세 화면) */
    public void loadWearRecords(long itemId, OnLoaded<List<WearRecord>> onLoaded) {
        executor.execute(() -> onLoaded.onLoaded(wearRecordDao.getRecordsOfItem(itemId)));
    }

    // ─────────────────────────── 쓰기 (백그라운드) ───────────────────────────

    /**
     * 첫 실행 세팅의 옷장을 저장한다. 혹시 남아 있던 옷은 지우고 새로 넣는다.
     * (저장 직후 앱이 꺼져서 세팅을 다시 하게 되어도 옷이 두 번 들어가지 않게)
     * runInTransaction: 지우기와 넣기를 한 묶음으로 처리해서, 중간에 실패하면 둘 다 취소된다.
     */
    public void saveInitialCloset(List<ClothingItem> items, OnDone onDone) {
        executor.execute(() -> {
            db.runInTransaction(() -> {
                dao.deleteAll();
                dao.insertAll(items);
            });
            done(onDone);
        });
    }

    /** 새 옷 등록 (같은 옷 여러 벌이면 여러 줄) */
    public void insertAll(List<ClothingItem> items, OnDone onDone) {
        executor.execute(() -> {
            dao.insertAll(items);
            done(onDone);
        });
    }

    public void update(ClothingItem item, OnDone onDone) {
        executor.execute(() -> {
            dao.update(item);
            done(onDone);
        });
    }

    // ─────────────────────────── 세탁 (8단계) ───────────────────────────

    /**
     * 세탁 바구니의 "세탁하기": 고른 옷들을 세탁 중(드라이는 드라이 맡김)으로 바꾼다.
     * 오늘이 마지막 세탁일이 되어 게이지가 0부터 다시 쌓이고, 손으로 바꾼 보정값도 0으로 돌린다.
     */
    public void wash(List<ClothingItem> items, LocalDate today, OnDone onDone) {
        executor.execute(() -> {
            for (ClothingItem item : items) {
                item.status = LaundryCalculator.storedStatusAfterWash(item.washMethod);
                item.statusDate = today.toString();
                item.lastWashDate = today.toString();
                item.gaugeOffset = 0;
            }
            dao.updateAll(items);
            done(onDone);
        });
    }

    /** 드라이 맡긴 옷 "찾아옴" → 사용 가능 (세탁일은 맡긴 날 그대로) */
    public void pickUp(ClothingItem item, LocalDate today, OnDone onDone) {
        executor.execute(() -> {
            item.status = ClothingItem.STATUS_AVAILABLE;
            item.statusDate = today.toString();
            dao.update(item);
            done(onDone);
        });
    }

    /** 옷 상세의 "미리 세탁함": 이미 빨아서 깨끗하다 → 게이지 0, 바로 사용 가능 */
    public void markWashed(ClothingItem item, LocalDate today, OnDone onDone) {
        executor.execute(() -> {
            item.status = ClothingItem.STATUS_AVAILABLE;
            item.statusDate = today.toString();
            item.lastWashDate = today.toString();
            item.gaugeOffset = 0;
            dao.update(item);
            done(onDone);
        });
    }

    /** "아직 괜찮아"·"게이지 조정": 보정값만 바꾼다 (값은 LaundryCalculator.offsetFor로 구한다) */
    public void setGaugeOffset(ClothingItem item, double offset, OnDone onDone) {
        executor.execute(() -> {
            item.gaugeOffset = offset;
            dao.update(item);
            done(onDone);
        });
    }

    /** 삭제. 이 옷의 착용 기록 연결·냄새 기록도 CASCADE로 같이 지워진다. */
    public void deleteAll(List<ClothingItem> items, OnDone onDone) {
        executor.execute(() -> {
            dao.deleteItems(items);
            done(onDone);
        });
    }

    private static void done(OnDone onDone) {
        if (onDone != null) {
            onDone.onDone();
        }
    }
}
