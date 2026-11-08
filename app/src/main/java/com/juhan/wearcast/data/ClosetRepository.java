package com.juhan.wearcast.data;

import android.content.Context;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.ClothingItemDao;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 옷장(ClothingItem) 저장·조회 창구.
 * DB 작업은 메인 스레드에서 하면 안 되므로 ExecutorService(백그라운드 스레드)에서 실행한다.
 */
public class ClosetRepository {

    /** 저장이 끝나면 불리는 콜백. 백그라운드 스레드에서 불리니 화면을 바꿀 때는 runOnUiThread 등을 쓴다. */
    public interface OnDone {
        void onDone();
    }

    // 모든 ClosetRepository가 스레드 하나를 같이 쓴다 → 저장 순서가 섞이지 않는다.
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AppDatabase db;
    private final ClothingItemDao dao;

    public ClosetRepository(Context context) {
        db = AppDatabase.getInstance(context);
        dao = db.clothingItemDao();
    }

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
            if (onDone != null) {
                onDone.onDone();
            }
        });
    }
}
