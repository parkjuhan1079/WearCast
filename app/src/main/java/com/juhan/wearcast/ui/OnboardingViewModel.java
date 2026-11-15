package com.juhan.wearcast.ui;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClosetSetupRule;
import com.juhan.wearcast.domain.ClothingCatalog;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 첫 실행 세팅 화면의 데이터 보관소.
 * 지금 몇 단계인지, 고른 활동 시간, 옷 목록을 들고 있어서 화면을 돌려도 처음부터 다시 하지 않는다.
 */
public class OnboardingViewModel extends AndroidViewModel {

    public static final int STEP_PERMISSION = 1;
    public static final int STEP_TIME = 2;
    public static final int STEP_CLOSET = 3;
    public static final int MAX_COUNT = 20;

    private final MutableLiveData<Integer> step = new MutableLiveData<>(STEP_PERMISSION);
    /** 세부 종류 표. 파일을 다 읽기 전에는 null. */
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    /** 저장이 끝나면 true (화면이 메인으로 넘어간다) */
    private final MutableLiveData<Boolean> saved = new MutableLiveData<>(false);

    /** 옷 목록. RecyclerView가 이 목록을 그대로 보여준다. */
    private final List<ClosetDraft> rows = new ArrayList<>();

    private LocalTime startTime = AppSettings.DEFAULT_START;
    private LocalTime endTime = AppSettings.DEFAULT_END;
    private boolean saving = false;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    /** 상의·하의 수 계산 결과 (완료 버튼과 안내 문구에 쓴다) */
    public static class Summary {
        public final int tops;
        public final int bottoms;
        /** 체크했는데 색을 아직 안 고른 옷 수 */
        public final int missingColor;

        Summary(int tops, int bottoms, int missingColor) {
            this.tops = tops;
            this.bottoms = bottoms;
            this.missingColor = missingColor;
        }

        public boolean canFinish() {
            return ClosetSetupRule.isEnough(tops, bottoms) && missingColor == 0;
        }
    }

    public OnboardingViewModel(@NonNull Application application) {
        super(application);
        // assets 파일 읽기는 디스크 작업이라 백그라운드에서 한다.
        executor.execute(() -> {
            ClothingCatalog loaded = CatalogLoader.getCatalog(application);
            List<ClothingCatalog.DefaultItem> defaults = CatalogLoader.loadDefaultCloset(application);
            List<ClosetDraft> list = new ArrayList<>();
            for (ClothingCatalog.DefaultItem d : defaults) {
                list.add(new ClosetDraft(d.subType, d.color, d.material, d.count, true));
            }
            // rows는 메인 스레드에서만 만지도록, 목록 채우기도 메인 스레드로 넘긴다.
            new Handler(Looper.getMainLooper()).post(() -> {
                rows.clear();
                rows.addAll(list);
                catalog.setValue(loaded);
            });
        });
    }

    public LiveData<Integer> getStep() {
        return step;
    }

    public void setStep(int value) {
        step.setValue(value);
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    public LiveData<Boolean> getSaved() {
        return saved;
    }

    public List<ClosetDraft> getRows() {
        return rows;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setStartTime(LocalTime time) {
        startTime = time;
    }

    public void setEndTime(LocalTime time) {
        endTime = time;
    }

    /** "+ 다른 옷 추가": 색은 사용자가 바로 고르게 비워 두고, 소재는 첫 번째 소재로 시작한다. */
    public int addRow(ClothingCatalog.SubType subType) {
        // 기본 색이 있는 옷(하의 발열 내의 → 검정)은 색을 미리 넣어 둔다. 없으면 null = 사용자가 고른다
        rows.add(new ClosetDraft(subType.id, subType.defaultColor, subType.defaultMaterial().id, 1, true));
        return rows.size() - 1;
    }

    /** 체크된 옷으로 상의·하의 수를 센다. */
    public Summary summarize() {
        ClothingCatalog c = catalog.getValue();
        int tops = 0;
        int bottoms = 0;
        int missing = 0;
        if (c == null) {
            return new Summary(0, 0, 0);
        }
        for (ClosetDraft row : rows) {
            if (!row.checked) {
                continue;
            }
            ClothingCatalog.SubType s = c.subType(row.subTypeId);
            if (s == null) {
                continue; // 표에 없는 종류는 세지 않는다 (finish에서도 저장하지 않는다)
            }
            if (ClosetSetupRule.countsAsTop(s)) tops += row.count;
            if (ClosetSetupRule.countsAsBottom(s)) bottoms += row.count;
            if (row.colorId == null) missing++;
        }
        return new Summary(tops, bottoms, missing);
    }

    /** 완료: 활동 시간과 옷장을 저장한다. 저장이 끝나면 saved가 true가 된다. */
    public void finish() {
        ClothingCatalog c = catalog.getValue();
        if (c == null || saving || !summarize().canFinish()) {
            return;
        }
        saving = true;

        // 체크된 줄을 "벌 수"만큼 ClothingItem으로 펼친다 (흰 반팔 티 ×2 → 두 줄)
        List<ClothingItem> items = new ArrayList<>();
        for (ClosetDraft row : rows) {
            if (!row.checked) {
                continue;
            }
            ClothingCatalog.SubType s = c.subType(row.subTypeId);
            ClothingCatalog.Material m = s != null ? s.material(row.materialId) : null;
            if (m == null) {
                continue; // 표에 없는 종류·소재는 건너뛴다
            }
            for (int i = 0; i < row.count; i++) {
                ClothingItem item = new ClothingItem();
                item.category = s.category;
                item.subType = s.id;
                item.color = row.colorId;
                item.material = m.id;
                item.washMethod = m.washMethod;   // 소재에서 자동으로 정한 세탁 방법
                item.wearLimit = m.wearLimit;
                item.warmthAdj = ClothingCatalog.clampWarmthAdj(row.warmthAdj); // 두께
                item.status = ClothingItem.STATUS_AVAILABLE;
                items.add(item);
            }
        }

        AppSettings settings = new AppSettings(getApplication());
        settings.setDefaultActivityTime(startTime, endTime);
        new ClosetRepository(getApplication()).saveInitialCloset(items, () -> {
            // DB 저장이 끝난 뒤에 "세팅 완료"를 표시한다 (저장 전에 앱이 꺼지면 다음에 다시 세팅).
            settings.setOnboardingDone();
            saved.postValue(true); // 백그라운드 스레드라서 postValue
        });
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
