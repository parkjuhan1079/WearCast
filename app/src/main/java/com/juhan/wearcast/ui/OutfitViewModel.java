package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.WearRecordRepository;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.Garment;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.domain.OutfitRecommender;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherWarning;
import com.juhan.wearcast.domain.WornOutfit;
import com.juhan.wearcast.util.Clock;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 오늘의 코디 화면의 데이터 보관소.
 * 날씨(홈에서 받은 것) + 옷장(DB) + 착용 기록(DB) + 입력(활동 시간·체크·순위·시드) 중
 * 하나라도 바뀌면 recompute()로 화면에 보여줄 것을 다시 만든다.
 *
 * 순서:
 *   1) 오늘 활동 시간이 다 지났으면 "내일 코디"(내일 같은 활동 시간, 내일 예보)
 *   2) 그 날짜에 확정한 코디(착용 기록)가 있으면 → 확정 코디를 보여준다 (다시 계산하지 않음)
 *   3) 없으면 → 추천 1~3순위 (사용자가 옷을 바꿨으면 바꾼 코디)
 */
public class OutfitViewModel extends AndroidViewModel {

    /** 화면에 보여줄 상태 */
    public enum State {
        LOADING,      // 날씨·옷장을 아직 불러오는 중
        NO_FORECAST,  // 그 날짜·시간의 예보가 없다
        EMPTY,        // 입을 상의나 하의가 없다
        READY,        // 추천 결과 있음
        CONFIRMED     // "이걸로 입을게"로 확정한 코디
    }

    /** 화면에 보여줄 것 묶음 */
    public static class Display {
        public final State state;
        /** true면 "내일 코디" */
        public final boolean tomorrow;
        /** 코디를 입을 날 */
        public final LocalDate date;
        public final WeatherAnalyzer.Summary summary;
        public final List<WeatherWarning> warnings;
        /** 보여줄 코디 (READY·CONFIRMED). 없으면 null */
        public final OutfitRecommender.Outfit outfit;
        public final OutfitRecommender.Targets targets;
        /** 지금 보고 있는 순위 (0 = 1순위) */
        public final int rank;
        /** 추천 개수 (1~3) */
        public final int rankCount;
        /** 사용자가 옷을 바꾼 코디인지 */
        public final boolean edited;
        /** 여름 실내 "챙겨가기" 겉옷. 없으면 null */
        public final Garment carry;
        /** 안내 문구 (공통 + 코디별) */
        public final List<String> notes;

        Display(State state, boolean tomorrow, LocalDate date, WeatherAnalyzer.Summary summary,
                List<WeatherWarning> warnings, OutfitRecommender.Outfit outfit,
                OutfitRecommender.Targets targets, int rank, int rankCount, boolean edited,
                Garment carry, List<String> notes) {
            this.state = state;
            this.tomorrow = tomorrow;
            this.date = date;
            this.summary = summary;
            this.warnings = warnings;
            this.outfit = outfit;
            this.targets = targets;
            this.rank = rank;
            this.rankCount = rankCount;
            this.edited = edited;
            this.carry = carry;
            this.notes = notes;
        }

        static Display simple(State state, boolean tomorrow, LocalDate date, List<String> notes) {
            return new Display(state, tomorrow, date, null, new ArrayList<>(), null, null, 0, 0,
                    false, null, notes);
        }
    }

    /** 착용 기록은 신선도(최근 7일)·어제 비교·내일 확정 코디를 위해 2주 전부터 읽는다 */
    private static final int HISTORY_DAYS = 14;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final WearRecordRepository wearRepository;
    private final LiveData<WeatherData> weather = WeatherRepository.getInstance().getWeatherData();
    private final LiveData<List<ClothingItem>> items;
    private final LiveData<List<RecordWithItems>> records;
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    /** 옷 id → 세탁 게이지·상태 */
    private final LaundryStates laundry;

    // 입력 값 (기본 활동 시간은 첫 실행 세팅에서 정한 값)
    private final MutableLiveData<LocalTime> start = new MutableLiveData<>();
    private final MutableLiveData<LocalTime> end = new MutableLiveData<>();
    private final MutableLiveData<Boolean> indoor = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> sweaty = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> smelly = new MutableLiveData<>(false);

    // 화면 안에서만 쓰는 선택 값 (LiveData가 아니라서 바꾼 뒤 recompute()를 직접 부른다)
    /** "다시 추천"을 누른 횟수 = 난수 시드 */
    private int seed = 0;
    /** 보고 있는 순위 (0~2) */
    private int rank = 0;
    /** 사용자가 옷을 바꾼 코디. 없으면 null */
    private OutfitRecommender.Outfit custom;

    // 마지막 계산에 쓴 값 (옷 바꾸기·확정할 때 다시 쓴다)
    private List<Garment> lastGarments = new ArrayList<>();
    private OutfitRecommender.Conditions lastConditions;
    private Long confirmedRecordId;

    /** 입력·날씨·옷장·기록 중 하나라도 바뀌면 recompute()로 새 결과를 만든다. */
    private final MediatorLiveData<Display> display = new MediatorLiveData<>();

    public OutfitViewModel(@NonNull Application application) {
        super(application);
        items = new ClosetRepository(application).observeAll();
        wearRepository = new WearRecordRepository(application);
        records = wearRepository.observeSince(Clock.today().minusDays(HISTORY_DAYS));
        AppSettings settings = new AppSettings(application);
        start.setValue(settings.getDefaultStart());
        end.setValue(settings.getDefaultEnd());

        display.addSource(weather, v -> recompute());
        // 옷장이 바뀌면 바꿔 둔 옷이 지워졌을 수 있으므로 바꾼 코디는 버린다.
        display.addSource(items, v -> {
            custom = null;
            recompute();
        });
        display.addSource(records, v -> recompute());
        display.addSource(catalog, v -> recompute());
        // 세탁 게이지·상태가 바뀌면(세탁하기, 착용 기록 수정 등) 다시 추천
        laundry = new LaundryStates(application, items, catalog);
        display.addSource(laundry, v -> recompute());
        display.addSource(start, v -> resetChoice());
        display.addSource(end, v -> resetChoice());
        display.addSource(indoor, v -> resetChoice());
        display.addSource(sweaty, v -> resetChoice());
        display.addSource(smelly, v -> resetChoice());

        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

    // ═════════════════════════════ 입력 ═════════════════════════════

    public LiveData<Display> getDisplay() {
        return display;
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    public LiveData<LocalTime> getStart() {
        return start;
    }

    public LiveData<LocalTime> getEnd() {
        return end;
    }

    public void setStart(LocalTime value) {
        start.setValue(value);
    }

    public void setEnd(LocalTime value) {
        end.setValue(value);
    }

    public boolean isIndoor() {
        return Boolean.TRUE.equals(indoor.getValue());
    }

    public boolean isSweaty() {
        return Boolean.TRUE.equals(sweaty.getValue());
    }

    public boolean isSmelly() {
        return Boolean.TRUE.equals(smelly.getValue());
    }

    public void setIndoor(boolean value) {
        indoor.setValue(value);
    }

    public void setSweaty(boolean value) {
        sweaty.setValue(value);
    }

    public void setSmelly(boolean value) {
        smelly.setValue(value);
    }

    /** 1~3순위 중 보기 (0부터) */
    public void selectRank(int value) {
        rank = value;
        custom = null;
        recompute();
    }

    /** "다시 추천": 시드를 바꿔 새 조합 */
    public void reroll() {
        seed++;
        rank = 0;
        custom = null;
        recompute();
    }

    /** 입력이 바뀌면 순위·바꾼 옷을 처음으로 */
    private void resetChoice() {
        rank = 0;
        custom = null;
        recompute();
    }

    // ═════════════════════════════ 옷 바꾸기 ═════════════════════════════

    /** 이 칸에 넣을 수 있는 다른 옷들 */
    public List<Garment> alternatives(String slot) {
        Display d = display.getValue();
        if (d == null || d.outfit == null) {
            return new ArrayList<>();
        }
        return OutfitRecommender.alternatives(lastGarments, slot, d.outfit);
    }

    /** 칸 하나를 다른 옷으로 (g가 null이면 비우기) */
    public void swap(String slot, Garment g) {
        Display d = display.getValue();
        if (d == null || d.outfit == null || lastConditions == null) {
            return;
        }
        custom = OutfitRecommender.swap(d.outfit, slot, g, lastConditions, d.targets);
        recompute();
    }

    /** 액세서리 index번째를 바꾸기 (g가 null이면 빼기, index가 개수와 같으면 더하기) */
    public void swapAccessory(int index, Garment g) {
        Display d = display.getValue();
        if (d == null || d.outfit == null || lastConditions == null) {
            return;
        }
        custom = OutfitRecommender.swapAccessory(d.outfit, index, g, lastConditions, d.targets);
        recompute();
    }

    // ═════════════════════════════ 확정 ═════════════════════════════

    /**
     * "이걸로 입을게": 보고 있는 코디를 그 날짜(오늘 또는 내일)의 착용 기록으로 저장한다.
     * 저장되면 Room LiveData(records)가 새 값을 보내서 자동으로 확정 코디 화면이 된다.
     */
    public void confirm() {
        Display d = display.getValue();
        LocalTime from = start.getValue();
        LocalTime to = end.getValue();
        if (d == null || d.state != State.READY || d.outfit == null || from == null || to == null) {
            return;
        }
        WearRecord record = new WearRecord();
        record.date = d.date.toString();
        record.startTime = from.toString();
        record.endTime = to.toString();
        record.maxFeels = d.summary.maxFeels;
        record.sweaty = isSweaty();
        record.rainy = d.summary.maxPop >= 0.5;

        OutfitRecommender.Outfit o = d.outfit;
        List<WearRecordItem> list = new ArrayList<>();
        addItem(list, o.outer, WearRecordItem.ROLE_OUTER);
        addItem(list, o.mid, WearRecordItem.ROLE_MID);
        addItem(list, o.top, WearRecordItem.ROLE_TOP);
        addItem(list, o.under, WearRecordItem.ROLE_INNER);
        addItem(list, o.bottom, WearRecordItem.ROLE_BOTTOM);
        addItem(list, o.bottomUnder, WearRecordItem.ROLE_BOTTOM_INNER); // 하의 발열 내의도 기록에 넣는다
        addItem(list, o.shoes, WearRecordItem.ROLE_SHOES);
        for (Garment acc : o.accessories) {
            addItem(list, acc, WearRecordItem.ROLE_ACC);
        }
        custom = null;
        wearRepository.saveOutfit(record, list, null);
    }

    private static void addItem(List<WearRecordItem> list, Garment g, String role) {
        if (g == null) {
            return;
        }
        WearRecordItem item = new WearRecordItem();
        item.itemId = g.id;
        item.role = role;
        list.add(item);
    }

    /** "다시 고르기": 확정을 취소한다 (그 착용 기록을 지운다) */
    public void unconfirm() {
        if (confirmedRecordId != null) {
            rank = 0;
            custom = null;
            wearRepository.deleteRecord(confirmedRecordId, null);
        }
    }

    // ═════════════════════════════ 계산 ═════════════════════════════

    /**
     * 추천 다시 계산. 칸별 상위 8벌만 조합해서 수천 개 정도라 메인 스레드에서 해도 금방 끝난다.
     * (DB·네트워크는 여기서 하지 않는다: 이미 LiveData로 받아 둔 값만 쓴다)
     */
    private void recompute() {
        WeatherData data = weather.getValue();
        List<ClothingItem> closet = items.getValue();
        List<RecordWithItems> saved = records.getValue();
        ClothingCatalog c = catalog.getValue();
        Map<Long, LaundryCalculator.Result> states = laundry.getValue();
        LocalTime from = start.getValue();
        LocalTime to = end.getValue();
        confirmedRecordId = null;
        if (data == null || closet == null || saved == null || c == null || states == null
                || from == null || to == null) {
            display.setValue(Display.simple(State.LOADING, false, null, new ArrayList<>()));
            return;
        }

        // 1) 오늘 활동 시간이 다 지났으면 내일 같은 시간으로
        LocalDateTime now = Clock.now();
        LocalDate today = now.toLocalDate();
        boolean tomorrow = WeatherAnalyzer.isActivityOver(today, from, to, now);
        LocalDate date = tomorrow ? today.plusDays(1) : today;

        WeatherAnalyzer.Summary summary =
                WeatherAnalyzer.analyzeActivity(data.hourlyPoints(), date, from, to, now);
        if (summary == null) {
            display.setValue(Display.simple(State.NO_FORECAST, tomorrow, date, new ArrayList<>()));
            return;
        }
        List<WeatherWarning> warnings = WeatherAnalyzer.activityWarnings(summary);

        List<Garment> garments = toGarments(closet, c, states);
        Map<Long, Garment> byId = new HashMap<>();
        for (Garment g : garments) {
            byId.put(g.id, g);
        }
        List<WornOutfit> history = new ArrayList<>();
        RecordWithItems confirmed = null;
        WornOutfit confirmedWorn = null;
        for (RecordWithItems r : saved) {
            WornOutfit worn = toWorn(r, byId);
            if (worn == null) {
                continue;
            }
            history.add(worn);
            if (worn.date.equals(date) && worn.top != null && worn.bottom != null) {
                confirmed = r;       // 그날 기록이 여러 개면 마지막(순번이 큰) 것
                confirmedWorn = worn;
            }
        }

        OutfitRecommender.Conditions conditions = new OutfitRecommender.Conditions(
                summary, activityHours(from, to), isIndoor(), isSweaty(), isSmelly(),
                date, seed, history);
        lastGarments = garments;
        lastConditions = conditions;

        // 2) 확정한 코디가 있으면 그대로 보여준다 (게이지가 바뀌어도 다시 추천하지 않는다)
        if (confirmed != null) {
            confirmedRecordId = confirmed.record.id;
            OutfitRecommender.Outfit o = OutfitRecommender.assemble(confirmedWorn.outer,
                    confirmedWorn.mid, confirmedWorn.top, confirmedWorn.under, confirmedWorn.bottom,
                    confirmedWorn.bottomUnder, confirmedWorn.shoes, confirmedWorn.accessories,
                    conditions, null);
            display.setValue(new Display(State.CONFIRMED, tomorrow, date, summary, warnings, o,
                    null, 0, 1, false, null, new ArrayList<>(o.notes)));
            return;
        }

        // 3) 추천
        OutfitRecommender.Result result = OutfitRecommender.recommend(garments, conditions);
        List<String> notes = new ArrayList<>(result.notes);
        if (result.outfits.isEmpty()) {
            display.setValue(new Display(State.EMPTY, tomorrow, date, summary, warnings, null,
                    result.targets, 0, 0, false, result.carry, notes));
            return;
        }
        rank = Math.min(rank, result.outfits.size() - 1);
        OutfitRecommender.Outfit shown = result.outfits.get(rank);
        boolean edited = false;
        if (custom != null) {
            // 날씨가 새로 와도 바꾼 옷은 유지하고, 보온 합·안내만 새 날씨로 다시 계산한다
            shown = OutfitRecommender.assemble(custom.outer, custom.mid, custom.top, custom.under,
                    custom.bottom, custom.bottomUnder, custom.shoes, custom.accessories,
                    conditions, result.targets);
            edited = true;
        }
        notes.addAll(shown.notes);
        display.setValue(new Display(State.READY, tomorrow, date, summary, warnings, shown,
                result.targets, rank, result.outfits.size(), edited, result.carry, notes));
    }

    /** 활동 시간 길이 (시간). 끝이 시작보다 이르면 자정을 넘긴 것으로 본다. */
    static double activityHours(LocalTime from, LocalTime to) {
        long minutes = Duration.between(from, to).toMinutes();
        if (minutes <= 0) {
            minutes += 24 * 60;
        }
        return minutes / 60.0;
    }

    /**
     * DB의 옷(ClothingItem) + 세탁 계산 결과 → 추천 로직용 옷(Garment).
     * 추천은 깨끗하고 게이지 80% 미만인 옷부터 쓰고, 모자라면 곧 세탁 → 세탁 필요 순으로 넓힌다.
     * 같은 옷 여러 벌이면 게이지 낮은 것부터 고른다. (둘 다 domain/OutfitRecommender에 있다)
     */
    static List<Garment> toGarments(List<ClothingItem> closet, ClothingCatalog catalog,
                                    Map<Long, LaundryCalculator.Result> states) {
        List<Garment> list = new ArrayList<>();
        for (ClothingItem item : closet) {
            ClothingCatalog.SubType subType = catalog.subType(item.subType);
            if (subType == null) {
                continue; // 표에 없는 종류(예전 데이터)는 건너뛴다
            }
            LaundryCalculator.Result r = states.get(item.id);
            list.add(new Garment(item.id, subType, item.color, item.material, item.warmthAdj,
                    ClothingStatus.gaugePercent(r), LaundryStates.garmentState(r),
                    item.washMethod));
        }
        return list;
    }

    /** 착용 기록 1개 → domain의 WornOutfit. 날짜가 이상하면 null */
    private static WornOutfit toWorn(RecordWithItems r, Map<Long, Garment> byId) {
        LocalDate date;
        try {
            date = LocalDate.parse(r.record.date);
        } catch (DateTimeParseException e) {
            return null;
        }
        Garment outer = null, mid = null, top = null, under = null;
        Garment bottom = null, bottomUnder = null, shoes = null;
        List<Garment> accs = new ArrayList<>();
        if (r.items != null) {
            for (WearRecordItem item : r.items) {
                Garment g = byId.get(item.itemId); // 옷장에서 지운 옷이면 null
                if (g == null) {
                    continue;
                }
                switch (item.role) {
                    case WearRecordItem.ROLE_OUTER: outer = g; break;
                    case WearRecordItem.ROLE_MID: mid = g; break;
                    case WearRecordItem.ROLE_TOP: top = g; break;
                    case WearRecordItem.ROLE_INNER: under = g; break;
                    case WearRecordItem.ROLE_BOTTOM: bottom = g; break;
                    case WearRecordItem.ROLE_BOTTOM_INNER: bottomUnder = g; break;
                    case WearRecordItem.ROLE_SHOES: shoes = g; break;
                    case WearRecordItem.ROLE_ACC: accs.add(g); break;
                    default: break;
                }
            }
        }
        return new WornOutfit(date, outer, mid, top, under, bottom, bottomUnder, shoes, accs);
    }

    /** 화면이 다시 보일 때: 날짜가 바뀌었으면 세탁 중 → 깨끗함 등을 다시 계산 */
    public void refreshLaundry() {
        laundry.refresh();
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
