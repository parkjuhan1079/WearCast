package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.CareRepository;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.DailyWeatherRepository;
import com.juhan.wearcast.data.LoadStatus;
import com.juhan.wearcast.data.WearRecordRepository;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClosetSetupRule;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.Garment;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.domain.OutfitRecommender;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherPoint;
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
        NO_WEATHER,   // 날씨를 한 번도 받지 못했다 (첫 실행부터 인터넷이 꺼져 있는 등)
        NO_CLOTHES,   // 옷장에 상의나 하의가 한 벌도 없다 (옷을 다 지웠을 때)
        NO_FORECAST,  // 그 날짜·시간의 예보가 없다
        EMPTY,        // 입을 상의나 하의가 없다
        READY,        // 추천 결과 있음
        CONFIRMED,    // "이걸로 입을게"로 확정한 코디 (그날 착용 기록 전부)
        STAY_HOME     // "오늘 외출 안 함"
    }

    /** 그날 착용 기록 하나 (확정 코디 화면에 기록마다 한 묶음씩 보여준다) */
    public static class DayRecord {
        public final long id;
        public final int seq;
        /** "09:00~18:00". 시간을 모르는 기록이면 null */
        public final String timeText;
        public final WornOutfit worn;
        /** 이 기록의 옷 id (수정 창에서 미리 체크) */
        public final List<Long> itemIds;

        DayRecord(long id, int seq, String timeText, WornOutfit worn, List<Long> itemIds) {
            this.id = id;
            this.seq = seq;
            this.timeText = timeText;
            this.worn = worn;
            this.itemIds = itemIds;
        }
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
        /** CONFIRMED: 그날 착용 기록 전부 (순번 순). 그 밖에는 빈 목록 */
        public List<DayRecord> dayRecords = new ArrayList<>();
        /** 오늘 착용 기록이 있음 → 냄새·오염 기록 버튼을 보여준다 */
        public boolean todayHasRecords;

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
    private final CareRepository careRepository;
    private final DailyWeatherRepository dailyWeatherRepository;
    private final AppSettings settings;
    private final LiveData<WeatherData> weather = WeatherRepository.getInstance().getWeatherData();
    /** 날씨 불러오기 상태 (오류면 "날씨를 받지 못했어요" 안내) */
    private final LiveData<LoadStatus> weatherStatus = WeatherRepository.getInstance().getStatus();
    /** 마지막으로 계산한 날짜 (날짜가 바뀌었는지 확인용) */
    private LocalDate day = Clock.today();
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

    /** 입력·날씨·옷장·기록 중 하나라도 바뀌면 recompute()로 새 결과를 만든다. */
    private final MediatorLiveData<Display> display = new MediatorLiveData<>();

    public OutfitViewModel(@NonNull Application application) {
        super(application);
        items = new ClosetRepository(application).observeAll();
        wearRepository = new WearRecordRepository(application);
        careRepository = new CareRepository(application);
        dailyWeatherRepository = new DailyWeatherRepository(application);
        records = wearRepository.observeSince(Clock.today().minusDays(HISTORY_DAYS));
        settings = new AppSettings(application);
        start.setValue(settings.getDefaultStart());
        end.setValue(settings.getDefaultEnd());

        display.addSource(weather, v -> recompute());
        display.addSource(weatherStatus, v -> recompute());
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
    public boolean confirm() {
        Display d = display.getValue();
        LocalTime from = start.getValue();
        LocalTime to = end.getValue();
        if (d == null || d.state != State.READY || d.outfit == null || d.summary == null
                || from == null || to == null) {
            return false; // 저장할 코디가 없다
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

        // 10단계: 확정할 때의 예보를 저장해 둔다 → 나중에 3° 이상 바뀌면 홈에 "예보가 바뀌었어요"
        // DailyWeather를 읽고 쓰므로 백그라운드(executor)에서 한다.
        WeatherData data = weather.getValue();
        if (data != null) {
            List<WeatherPoint> hourly = data.hourlyPoints();
            LocalDate date = d.date;
            double actMin = d.summary.minFeels;
            double actMax = d.summary.maxFeels;
            executor.execute(() -> dailyWeatherRepository.saveConfirmForecast(date, from, to,
                    hourly, actMin, actMax));
        }
        return true;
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

    // ═════════════════════════════ 9단계: 하루 여러 번 · 기록 수정·삭제 · 외출 안 함 ═════════════════════════════

    /**
     * "코디 추가": 갈아입은 옷을 그 날짜의 새 착용 기록(순번 +1)으로 저장한다 → 각각 착용 1회.
     * 활동 시간·땀 체크는 지금 입력 값, 최고 체감은 그 날짜 예보(없으면 하루 날씨 기록)에서 가져온다.
     */
    public void addOutfit(List<ClothingItem> picked) {
        Display d = display.getValue();
        ClothingCatalog c = catalog.getValue();
        LocalTime from = start.getValue();
        LocalTime to = end.getValue();
        if (d == null || d.date == null || c == null || picked.isEmpty()) {
            return;
        }
        WearRecord record = new WearRecord();
        record.date = d.date.toString();
        record.startTime = from != null ? from.toString() : null;
        record.endTime = to != null ? to.toString() : null;
        record.sweaty = isSweaty();
        boolean lookUpFeels = d.summary == null;
        if (d.summary != null) {
            record.maxFeels = d.summary.maxFeels;
            record.rainy = d.summary.maxPop >= LaundryCalculator.RAINY_POP;
        }
        settings.setStayHome(d.date, false);
        wearRepository.saveOutfit(record, OutfitPicker.toRecordItems(picked, c), lookUpFeels, null);
    }

    /** 착용 기록 수정: 입은 옷을 바꾼다 (게이지는 LaundryStates가 자동으로 다시 계산) */
    public void editRecord(long recordId, List<ClothingItem> picked) {
        ClothingCatalog c = catalog.getValue();
        if (c == null || picked.isEmpty()) {
            return;
        }
        wearRepository.updateItems(recordId, OutfitPicker.toRecordItems(picked, c), null);
    }

    /**
     * 착용 기록 삭제. 그날 그 옷들의 냄새·오염 기록도 정리된다 (WearRecordRepository).
     * 마지막 기록을 지우면 다시 추천 화면이 된다 (예전의 "다시 고르기").
     */
    public void deleteRecord(long recordId) {
        rank = 0;
        custom = null;
        wearRepository.deleteRecord(recordId, null);
    }

    /** "오늘 외출 안 함" 켜기/끄기 (외출 안 하면 착용 기록을 남기지 않는다) */
    public void setStayHome(boolean stayHome) {
        settings.setStayHome(Clock.today(), stayHome);
        recompute();
    }

    // ═════════════════════════════ 9단계: 냄새·비·땀·얼룩 기록 ═════════════════════════════

    /** 오늘 입은 옷 중 이 기록에 해당하는 옷 (창에서 자동으로 체크된다) */
    public List<ClothingItem> careCandidates(String type) {
        ClothingCatalog c = catalog.getValue();
        if (c == null) {
            return new ArrayList<>();
        }
        return CareDialogs.candidates(type, records.getValue(), Clock.today(), items.getValue(),
                c, null);
    }

    /** 고른 옷에 오늘 날짜로 기록 → 게이지·상태가 자동으로 다시 계산된다 */
    public void recordCare(String type, List<ClothingItem> picked) {
        careRepository.record(Clock.today(), type, CareDialogs.idsOf(picked), null);
    }

    public List<ClothingItem> getCloset() {
        return items.getValue();
    }

    public Map<Long, LaundryCalculator.Result> getStates() {
        return laundry.getValue();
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
        if (data == null && weatherStatus.getValue() == LoadStatus.ERROR) {
            // 날씨를 한 번도 못 받았다 → 계속 "불러오는 중"으로 두지 않고 안내한다
            display.setValue(Display.simple(State.NO_WEATHER, false, null, new ArrayList<>()));
            return;
        }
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

        List<Garment> garments = toGarments(closet, c, states);
        Map<Long, Garment> byId = new HashMap<>();
        for (Garment g : garments) {
            byId.put(g.id, g);
        }
        // 착용 기록 → 신선도용 기록(history), 그 날짜의 기록들(dayRecords)
        List<WornOutfit> history = new ArrayList<>();
        List<DayRecord> dayRecords = new ArrayList<>();
        WornOutfit mainWorn = null; // 그날 상의·하의가 다 있는 마지막 기록 (안내 문구용)
        boolean todayHasRecords = false;
        for (RecordWithItems r : saved) {
            WornOutfit worn = toWorn(r, byId);
            if (worn == null) {
                continue;
            }
            history.add(worn);
            if (worn.date.equals(today)) {
                todayHasRecords = true;
            }
            if (worn.date.equals(date)) {
                dayRecords.add(new DayRecord(r.record.id, r.record.seq, timeText(r.record),
                        worn, itemIdsOf(r)));
                if (worn.top != null && worn.bottom != null) {
                    mainWorn = worn;
                }
            }
        }

        WeatherAnalyzer.Summary summary =
                WeatherAnalyzer.analyzeActivity(data.hourlyPoints(), date, from, to, now);
        List<WeatherWarning> warnings = summary != null
                ? WeatherAnalyzer.activityWarnings(summary) : new ArrayList<>();
        OutfitRecommender.Conditions conditions = summary == null ? null
                : new OutfitRecommender.Conditions(summary, activityHours(from, to), isIndoor(),
                isSweaty(), isSmelly(), date, seed, history);
        lastGarments = garments;
        lastConditions = conditions;

        // 2) 그 날짜에 착용 기록이 있으면 기록 전부를 보여준다 (게이지가 바뀌어도 다시 추천하지 않는다)
        if (!dayRecords.isEmpty()) {
            OutfitRecommender.Outfit o = null;
            List<String> notes = new ArrayList<>();
            if (mainWorn != null && conditions != null) {
                o = OutfitRecommender.assemble(mainWorn.outer, mainWorn.mid, mainWorn.top,
                        mainWorn.under, mainWorn.bottom, mainWorn.bottomUnder, mainWorn.shoes,
                        mainWorn.accessories, conditions, null);
                notes.addAll(o.notes);
            }
            Display d = new Display(State.CONFIRMED, tomorrow, date, summary, warnings, o,
                    null, 0, 1, false, null, notes);
            d.dayRecords = dayRecords;
            d.todayHasRecords = todayHasRecords;
            display.setValue(d);
            return;
        }

        // 3) "오늘 외출 안 함"
        if (!tomorrow && settings.isStayHome(today)) {
            Display d = Display.simple(State.STAY_HOME, false, date, new ArrayList<>());
            d.todayHasRecords = todayHasRecords;
            display.setValue(d);
            return;
        }

        if (summary == null) {
            Display d = Display.simple(State.NO_FORECAST, tomorrow, date, new ArrayList<>());
            d.todayHasRecords = todayHasRecords;
            display.setValue(d);
            return;
        }

        // 옷장에 상의나 하의가 한 벌도 없으면 추천할 수 없다.
        // (세탁 중이라 못 입는 것과 달리 "빨래하세요"가 아니라 "옷장에 옷을 추가하세요"로 안내)
        if (!hasTopAndBottom(closet, c)) {
            Display d = Display.simple(State.NO_CLOTHES, tomorrow, date, new ArrayList<>());
            d.todayHasRecords = todayHasRecords;
            display.setValue(d);
            return;
        }

        // 4) 추천
        OutfitRecommender.Result result = OutfitRecommender.recommend(garments, conditions);
        List<String> notes = new ArrayList<>(result.notes);
        if (result.outfits.isEmpty()) {
            Display d = new Display(State.EMPTY, tomorrow, date, summary, warnings, null,
                    result.targets, 0, 0, false, result.carry, notes);
            d.todayHasRecords = todayHasRecords;
            display.setValue(d);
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
        Display d = new Display(State.READY, tomorrow, date, summary, warnings, shown,
                result.targets, rank, result.outfits.size(), edited, result.carry, notes);
        d.todayHasRecords = todayHasRecords;
        display.setValue(d);
    }

    /** "09:00~18:00". 시간을 모르는 기록("어제 뭐 입었어?"로 넣은 기록)이면 null */
    private static String timeText(WearRecord record) {
        if (record.startTime == null || record.endTime == null) {
            return null;
        }
        return record.startTime + "~" + record.endTime;
    }

    /** 옷장에 상의(받쳐 입기 전용 제외)와 하의(바지)가 한 벌 이상씩 있는지 (첫 실행 세팅과 같은 기준) */
    static boolean hasTopAndBottom(List<ClothingItem> closet, ClothingCatalog catalog) {
        boolean top = false;
        boolean bottom = false;
        for (ClothingItem item : closet) {
            ClothingCatalog.SubType s = catalog.subType(item.subType);
            if (s == null) {
                continue; // 표에 없는 종류는 세지 않는다
            }
            top |= ClosetSetupRule.countsAsTop(s);
            bottom |= ClosetSetupRule.countsAsBottom(s);
        }
        return top && bottom;
    }

    private static List<Long> itemIdsOf(RecordWithItems r) {
        List<Long> ids = new ArrayList<>();
        if (r.items != null) {
            for (WearRecordItem i : r.items) {
                ids.add(i.itemId);
            }
        }
        return ids;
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

    /**
     * 화면이 다시 보일 때: 세탁 중 → 깨끗함 등을 다시 계산하고, 추천도 지금 시각으로 다시 만든다
     * (그사이 활동 시간이 끝났으면 "내일 코디"로 바뀐다).
     */
    public void refreshLaundry() {
        laundry.refresh();
        recompute();
    }

    /**
     * 11단계: 날짜가 바뀌면(자정이 지남·다음 날 다시 엶·시연 날짜 넘기기) 어제 고른 순위·바꾼 옷·
     * "다시 추천" 횟수를 처음으로 돌리고 새 날짜로 다시 계산한다. 확정 코디도 새 날짜 기준으로 찾는다.
     */
    public void onDayChanged(LocalDate newDay) {
        if (newDay.equals(day)) {
            return;
        }
        day = newDay;
        seed = 0;
        rank = 0;
        custom = null;
        refreshLaundry();
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
