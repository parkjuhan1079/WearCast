package com.juhan.wearcast.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.CareEvent;
import com.juhan.wearcast.data.db.CareEventDao;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 냄새·비·땀·얼룩 기록(CareEvent) 저장·조회 창구 (PLAN 4.4절, 9단계).
 * 쓰기는 ExecutorService(백그라운드 스레드)에서 한다.
 * 상태(환기 중·세탁 필요)는 저장하지 않고 LaundryCalculator가 이 기록들로 계산한다.
 */
public class CareRepository {

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AppDatabase db;
    private final CareEventDao dao;

    public CareRepository(Context context) {
        db = AppDatabase.getInstance(context);
        dao = db.careEventDao();
    }

    /** 모든 기록 (게이지 계산용 LiveData) */
    public LiveData<List<CareEvent>> observeAll() {
        return dao.observeAll();
    }

    /**
     * date에 고른 옷들에 type 기록을 남긴다. 그날 그 옷에 같은 기록이 이미 있으면 다시 넣지 않는다
     * (비 맞음 +20%가 두 번 붙지 않게).
     */
    public void record(LocalDate date, String type, List<Long> itemIds,
                       ClosetRepository.OnDone onDone) {
        executor.execute(() -> {
            db.runInTransaction(() -> {
                List<CareEvent> list = new ArrayList<>();
                for (long id : itemIds) {
                    if (dao.count(date.toString(), id, type) > 0) {
                        continue;
                    }
                    CareEvent e = new CareEvent();
                    e.date = date.toString();
                    e.itemId = id;
                    e.type = type;
                    list.add(e);
                }
                dao.insertAll(list);
            });
            if (onDone != null) {
                onDone.onDone();
            }
        });
    }

    /**
     * "냄새 빠졌어?"에 대한 답.
     * - 빠졌어(cleared): 해결(resolved) → 깨끗함으로 돌아간다
     * - 아직 남아: 오늘 날짜를 checkDate에 적는다 → 하루 더 환기, 2일 넘게 남으면 세탁 필요(LaundryCalculator)
     */
    public void answerSmell(long itemId, boolean cleared, LocalDate today) {
        executor.execute(() -> {
            List<CareEvent> list = dao.getUnresolvedSmell(itemId);
            for (CareEvent e : list) {
                if (cleared) {
                    e.resolved = true;
                } else {
                    e.checkDate = today.toString();
                }
            }
            dao.updateAll(list);
        });
    }
}
