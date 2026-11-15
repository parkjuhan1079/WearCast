package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.CareRepository;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.WearRecordRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.util.Clock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 옷 상세·등록·수정 화면의 데이터 보관소.
 * 입력 중인 값(draft)을 여기에 두어서 화면을 돌려도 고르던 값이 사라지지 않는다.
 */
public class ItemEditViewModel extends AndroidViewModel {

    public static final int MAX_COUNT = 20;

    private final ClosetRepository repository;
    private final CareRepository careRepository;
    private final WearRecordRepository wearRepository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    /** 상세 화면에 보여줄 옷 (DB에서 읽음). 새 옷 등록이면 쓰지 않는다. */
    private LiveData<ClothingItem> item;
    private final MutableLiveData<List<WearRecord>> wearRecords = new MutableLiveData<>();
    /** true: 입력 화면 / false: 상세 화면 */
    private final MutableLiveData<Boolean> editing = new MutableLiveData<>(false);
    /** 저장·삭제가 끝나면 true → 화면을 닫거나 상세로 돌아간다 */
    private final MutableLiveData<Boolean> finished = new MutableLiveData<>(false);

    private long itemId = 0; // 0이면 새 옷
    private boolean started = false;
    /** 새 옷을 저장하는 중인지 (두 번 저장 막기) */
    private boolean saving = false;
    /** 새 옷 등록에서 대분류 → 세부 종류 → 색 고르기 창을 이미 띄웠는지 (화면 회전 시 다시 띄우지 않게) */
    public boolean pickersShown = false;

    // ───── 입력 중인 값 (draft) ─────
    public String categoryId;
    public String subTypeId;
    public String colorId;
    public String materialId;
    public String washMethod;
    /** true: 사용자가 세탁 방법을 직접 바꿈 / false: 소재에 맞게 자동 입력 */
    public boolean washManual;
    public int warmthAdj;
    public int count = 1;
    public String memo = "";

    /** 옷 id → 세탁 게이지·상태 (옷장 전체를 계산하고 그중 이 옷 것만 쓴다) */
    private final LaundryStates laundry;

    public ItemEditViewModel(@NonNull Application application) {
        super(application);
        repository = new ClosetRepository(application);
        careRepository = new CareRepository(application);
        wearRepository = new WearRecordRepository(application);
        laundry =new LaundryStates(application, repository.observeAll(), catalog);
        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

    public LiveData<Map<Long, LaundryCalculator.Result>> getLaundry() {
        return laundry;
    }

    /** 이 옷의 게이지·상태. 아직 계산 전이면 null */
    public LaundryCalculator.Result laundryResult() {
        Map<Long, LaundryCalculator.Result> map = laundry.getValue();
        return map != null ? map.get(itemId) : null;
    }

    // ─────────────────────────── 세탁 (8단계) ───────────────────────────

    /** "미리 세탁함": 이미 빨았다 → 게이지 0, 사용 가능 */
    public void markWashed() {
        ClothingItem current = item != null ? item.getValue() : null;
        if (current != null) {
            repository.markWashed(current, Clock.today(), null);
        }
    }

    /** "아직 괜찮아": 게이지를 70%로 */
    public void markStillOk() {
        setGauge(LaundryCalculator.STILL_OK_GAUGE);
    }

    /**
     * "게이지 조정": 게이지가 target(%)이 되도록 보정값을 저장한다.
     * 착용 기록으로 계산한 값은 그대로 두고 차이만 저장하므로, 그 뒤에 입으면 거기서부터 다시 쌓인다.
     */
    public void setGauge(int target) {
        ClothingItem current = item != null ? item.getValue() : null;
        ClothingCatalog c = catalog.getValue();
        List<RecordWithItems> records = laundry.getRecords();
        if (current == null || c == null || records == null) {
            return;
        }
        double offset = LaundryCalculator.offsetFor(target, LaundryStates.toItem(current, c),
                LaundryStates.wearsOf(current.id, records), laundry.caresOf(current.id),
                Clock.today());
        repository.setGaugeOffset(current, offset, null);
    }

    // ─────────────────────────── 9단계: 냄새·오염 기록 / 착용 기록 수정·삭제 ───────────────────────────

    /** 오늘 입은 옷 중 이 기록에 해당하는 옷 + 지금 보고 있는 옷 (창에서 자동으로 체크된다) */
    public List<ClothingItem> careCandidates(String type) {
        ClothingCatalog c = catalog.getValue();
        ClothingItem current = item != null ? item.getValue() : null;
        if (c == null || current == null) {
            return new ArrayList<>();
        }
        return CareDialogs.candidates(type, laundry.getRecords(), Clock.today(),
                laundry.getCloset(), c, current);
    }

    public void recordCare(String type, List<ClothingItem> picked) {
        careRepository.record(Clock.today(), type, CareDialogs.idsOf(picked), null);
    }

    /** "냄새 빠졌어?" → 빠졌어(cleared) / 아직 남아 */
    public void answerSmell(boolean cleared) {
        careRepository.answerSmell(itemId, cleared, Clock.today());
    }

    public List<ClothingItem> getCloset() {
        return laundry.getCloset();
    }

    /** 이 기록에 들어 있는 옷 id (수정 창에서 미리 체크) */
    public List<Long> itemIdsOfRecord(long recordId) {
        List<Long> ids = new ArrayList<>();
        List<RecordWithItems> records = laundry.getRecords();
        if (records == null) {
            return ids;
        }
        for (RecordWithItems r : records) {
            if (r.record.id == recordId && r.items != null) {
                for (WearRecordItem i : r.items) {
                    ids.add(i.itemId);
                }
            }
        }
        return ids;
    }

    /** 착용 기록 수정 → 끝나면 이 옷의 착용 기록 목록을 다시 읽는다 */
    public void editRecord(long recordId, List<ClothingItem> picked) {
        ClothingCatalog c = catalog.getValue();
        if (c == null || picked.isEmpty()) {
            return;
        }
        wearRepository.updateItems(recordId, OutfitPicker.toRecordItems(picked, c),
                this::reloadWearRecords);
    }

    /** 착용 기록 삭제 (그날 냄새·오염 기록 정리 포함) */
    public void deleteRecord(long recordId) {
        wearRepository.deleteRecord(recordId, this::reloadWearRecords);
    }

    /** 화면이 처음 열릴 때 한 번만: itemId가 0이면 새 옷 등록, 아니면 그 옷의 상세. */
    public void start(long id) {
        if (started) {
            return;
        }
        started = true;
        itemId = id;
        if (isNew()) {
            editing.setValue(true);
            item = new MutableLiveData<>();
        } else {
            item = repository.observeItem(id);
            reloadWearRecords();
        }
    }

    public boolean isNew() {
        return itemId == 0;
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    public LiveData<ClothingItem> getItem() {
        return item;
    }

    public LiveData<List<WearRecord>> getWearRecords() {
        return wearRecords;
    }

    public LiveData<Boolean> getEditing() {
        return editing;
    }

    public LiveData<Boolean> getFinished() {
        return finished;
    }

    private void reloadWearRecords() {
        // 결과가 백그라운드 스레드에서 오므로 postValue
        repository.loadWearRecords(itemId, wearRecords::postValue);
    }

    // ─────────────────────────── 상세 ↔ 수정 ───────────────────────────

    /** "수정" 버튼: 지금 옷의 값을 입력 칸에 복사하고 입력 화면으로 바꾼다. */
    public void startEditing(ClothingItem current) {
        categoryId = current.category;
        subTypeId = current.subType;
        colorId = current.color;
        materialId = current.material;
        washMethod = current.washMethod;
        ClothingCatalog c = catalog.getValue();
        ClothingCatalog.Material m = c != null ? c.material(subTypeId, materialId) : null;
        washManual = m != null && !m.washMethod.equals(washMethod);
        warmthAdj = current.warmthAdj;
        memo = current.memo != null ? current.memo : "";
        editing.setValue(true);
    }

    public void cancelEditing() {
        editing.setValue(false);
    }

    // ─────────────────────────── 입력 값 바꾸기 ───────────────────────────

    /** 대분류를 바꾸면 세부 종류부터 다시 골라야 한다. */
    public void setCategory(String value) {
        if (value.equals(categoryId)) {
            return;
        }
        categoryId = value;
        subTypeId = null;
        materialId = null;
        washMethod = null;
        warmthAdj = 0;
    }

    /** 세부 종류를 고르면 첫 번째 소재와 그 세탁 방법이 자동으로 들어간다. */
    public void setSubType(ClothingCatalog catalog, ClothingCatalog.SubType subType) {
        categoryId = subType.category;
        subTypeId = subType.id;
        warmthAdj = 0;
        if (subType.defaultColor != null) {
            colorId = subType.defaultColor; // 하의 발열 내의: 색을 안 골라도 검정으로
        }
        setMaterial(catalog, subType.defaultMaterial());
    }

    /**
     * 소재를 바꾸면 세탁 방법을 그 소재에 맞게 자동으로 다시 정한다.
     * 예) 니트 면·아크릴(울코스) → 캐시미어로 바꾸면 드라이클리닝.
     * 고를 수 없는 색이 되면(데님 ↔ 일반 소재) 색을 비워서 다시 고르게 한다.
     */
    public void setMaterial(ClothingCatalog catalog, ClothingCatalog.Material material) {
        materialId = material.id;
        washMethod = material.washMethod;
        washManual = false;
        if (colorId != null && !catalog.isColorAllowed(material, colorId)) {
            colorId = null;
        }
    }

    public void setWashMethod(ClothingCatalog catalog, String value) {
        washMethod = value;
        ClothingCatalog.Material m = catalog.material(subTypeId, materialId);
        washManual = m == null || !m.washMethod.equals(value);
    }

    /** 두께: 얇음 −1 / 보통 0 / 두꺼움 +1 */
    public void setThickness(int adj) {
        warmthAdj = ClothingCatalog.clampWarmthAdj(adj);
    }

    public void changeCount(int delta) {
        count = Math.max(1, Math.min(MAX_COUNT, count + delta));
    }

    /** 저장할 수 있는지: 세부 종류·색·소재가 모두 정해져야 한다. */
    public boolean canSave() {
        return subTypeId != null && colorId != null && materialId != null && washMethod != null;
    }

    /**
     * 11단계: 저장하지 않은 입력이 있는지 (뒤로 가기를 눌렀을 때 "저장하지 않고 나갈까요?"를 물어볼지).
     * 새 옷: 대분류라도 골랐으면 true. 수정: DB의 값과 하나라도 다르면 true.
     */
    public boolean hasUnsavedChanges() {
        if (!Boolean.TRUE.equals(editing.getValue())) {
            return false; // 상세 화면
        }
        if (isNew()) {
            return categoryId != null;
        }
        ClothingItem current = item != null ? item.getValue() : null;
        if (current == null) {
            return false;
        }
        String newMemo = memo != null ? memo.trim() : "";
        String oldMemo = current.memo != null ? current.memo : "";
        return !Objects.equals(subTypeId, current.subType)
                || !Objects.equals(colorId, current.color)
                || !Objects.equals(materialId, current.material)
                || !Objects.equals(washMethod, current.washMethod)
                || warmthAdj != current.warmthAdj
                || !newMemo.equals(oldMemo);
    }

    // ─────────────────────────── 저장 / 삭제 ───────────────────────────

    public void save() {
        ClothingCatalog c = catalog.getValue();
        if (c == null || !canSave()) {
            return;
        }
        ClothingCatalog.SubType subType = c.subType(subTypeId);
        ClothingCatalog.Material material = subType != null ? subType.material(materialId) : null;
        if (subType == null || material == null) {
            return; // 표에 없는 종류·소재(예전 데이터)면 저장하지 않는다 → 세부 종류·소재를 다시 고르면 된다
        }

        if (isNew()) {
            if (saving) {
                return; // 저장 중에 화면을 돌려 버튼이 다시 켜져도 두 번 저장하지 않는다
            }
            saving = true;
            // 같은 옷 count벌 = DB에 count줄
            List<ClothingItem> items = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ClothingItem newItem = new ClothingItem();
                fill(newItem, subType, material);
                newItem.status = ClothingItem.STATUS_AVAILABLE;
                items.add(newItem);
            }
            repository.insertAll(items, () -> finished.postValue(true));
        } else {
            ClothingItem current = item.getValue();
            if (current == null) {
                return;
            }
            // 상태·세탁일·게이지 보정값은 그대로 두고 옷 정보만 바꾼다.
            fill(current, subType, material);
            repository.update(current, () -> editing.postValue(false));
        }
    }

    private void fill(ClothingItem target, ClothingCatalog.SubType subType,
                      ClothingCatalog.Material material) {
        target.category = subType.category;
        target.subType = subType.id;
        target.color = colorId;
        target.material = material.id;
        target.washMethod = washMethod;
        target.wearLimit = material.wearLimit;
        target.warmthAdj = ClothingCatalog.clampWarmthAdj(warmthAdj);
        String trimmed = memo != null ? memo.trim() : "";
        target.memo = trimmed.isEmpty() ? null : trimmed;
    }

    public void delete() {
        ClothingItem current = item != null ? item.getValue() : null;
        if (current == null) {
            return;
        }
        repository.deleteAll(Collections.singletonList(current), () -> finished.postValue(true));
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
