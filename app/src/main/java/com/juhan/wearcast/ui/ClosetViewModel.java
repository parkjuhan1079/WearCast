package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 옷장 탭의 데이터 보관소.
 * DB의 옷 목록 + 세부 종류 표 + 지금 고른 탭(대분류) 세 가지를 합쳐서 "화면에 보여줄 묶음 목록"을 만든다.
 */
public class ClosetViewModel extends AndroidViewModel {

    private final ClosetRepository repository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final LiveData<List<ClothingItem>> items;
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    private final MutableLiveData<String> category = new MutableLiveData<>(ClothingCatalog.OUTER);

    /**
     * 화면에 보여줄 묶음 목록.
     * MediatorLiveData: 옷 목록·표·탭 셋 중 하나라도 바뀌면 rebuild()로 목록을 다시 만든다.
     */
    private final MediatorLiveData<List<ClothingGroup>> groups = new MediatorLiveData<>();

    /** 옷 id → 세탁 게이지·상태 (LaundryCalculator로 계산) */
    private final LaundryStates states;

    public ClosetViewModel(@NonNull Application application) {
        super(application);
        repository = new ClosetRepository(application);
        items = repository.observeAll();

        states = new LaundryStates(application, items, catalog);

        groups.addSource(items, value -> rebuild());
        groups.addSource(catalog, value -> rebuild());
        groups.addSource(category, value -> rebuild());
        // 게이지가 바뀌면(착용 기록 추가·세탁하기) 목록을 다시 그린다.
        groups.addSource(states, value -> rebuild());

        // assets 파일 읽기는 디스크 작업이라 백그라운드에서
        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

    private void rebuild() {
        List<ClothingItem> all = items.getValue();
        ClothingCatalog c = catalog.getValue();
        String selected = category.getValue();
        if (all == null || c == null || selected == null) {
            return; // 아직 다 불러오지 않았다
        }
        groups.setValue(ClothingGroup.group(all, selected, c));
    }

    public LiveData<List<ClothingGroup>> getGroups() {
        return groups;
    }

    public LiveData<List<ClothingItem>> getItems() {
        return items;
    }

    /** 옷 id → 게이지·상태. 아직 계산 전이면 빈 Map */
    public Map<Long, LaundryCalculator.Result> getStates() {
        Map<Long, LaundryCalculator.Result> map = states.getValue();
        return map != null ? map : new HashMap<>();
    }

    /** 화면이 다시 보일 때: 그사이 날짜가 바뀌었을 수 있어서 오늘 날짜로 다시 계산 */
    public void refreshStates() {
        states.refresh();
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    public String getCategory() {
        return category.getValue();
    }

    public void setCategory(String value) {
        if (!value.equals(category.getValue())) {
            category.setValue(value);
        }
    }

    /** 묶음에서 한 벌만 지운다. 지금은 가장 나중에 등록한 옷 (8단계에서 게이지가 가장 높은 옷으로 바꿀 수 있다) */
    public void deleteOne(ClothingGroup group) {
        List<ClothingItem> one = new ArrayList<>();
        one.add(group.items.get(group.size() - 1));
        repository.deleteAll(one, null);
    }

    /** 묶음 전체 삭제 */
    public void deleteGroup(ClothingGroup group) {
        repository.deleteAll(new ArrayList<>(group.items), null);
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
