package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.util.Clock;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 세탁 탭(세탁 바구니)의 데이터 보관소.
 * 옷장 + 세탁 게이지·상태 + 날씨 중 하나라도 바뀌면 rebuild()로 화면 목록을 다시 만든다.
 *
 * 목록 순서:
 *   세탁기 / 울·손세탁 / 드라이 (곧 세탁·세탁 필요인 옷, 골라서 "세탁하기")
 *   → 세탁 중 (언제 깨끗해지는지) → 드라이 맡김 ("찾아옴")
 */
public class LaundryViewModel extends AndroidViewModel {

    // 바구니 묶음 (세탁 방법별)
    public static final String GROUP_MACHINE = "MACHINE";
    public static final String GROUP_WOOL = "WOOL";   // 울코스·손세탁
    public static final String GROUP_DRY = "DRY";

    /** 목록 한 줄. type에 따라 머리글 / 바구니 옷 / 세탁 중 옷 / 드라이 맡긴 옷 */
    public static class Row {
        public static final int HEADER = 0;
        public static final int BASKET = 1;
        public static final int WASHING = 2;
        public static final int DRY_CLEANING = 3;

        public final int type;
        /** 머리글 글자 리소스 (HEADER) */
        public final int titleRes;
        /** 바구니 묶음 (HEADER·BASKET) */
        public final String group;
        public final ClothingItem item;
        public final LaundryCalculator.Result result;
        public final boolean checked;

        Row(int type, int titleRes, String group, ClothingItem item,
            LaundryCalculator.Result result, boolean checked) {
            this.type = type;
            this.titleRes = titleRes;
            this.group = group;
            this.item = item;
            this.result = result;
            this.checked = checked;
        }
    }

    /** 화면 전체 */
    public static class Screen {
        public final List<Row> rows;
        public final LaundryCalculator.Advice advice;
        /** 지금 습도 80% 이상 (실내 건조 안내) */
        public final boolean humidNow;
        public final int selectedCount;

        Screen(List<Row> rows, LaundryCalculator.Advice advice, boolean humidNow,
               int selectedCount) {
            this.rows = rows;
            this.advice = advice;
            this.humidNow = humidNow;
            this.selectedCount = selectedCount;
        }
    }

    private final ClosetRepository repository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final LiveData<List<ClothingItem>> items;
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    private final LaundryStates states;
    private final LiveData<WeatherData> weather = WeatherRepository.getInstance().getWeatherData();

    /** 고른 옷 id (화면을 돌려도 남도록 ViewModel에 둔다) */
    private final Set<Long> selected = new HashSet<>();

    private final MediatorLiveData<Screen> screen = new MediatorLiveData<>();

    public LaundryViewModel(@NonNull Application application) {
        super(application);
        repository = new ClosetRepository(application);
        items = repository.observeAll();
        states = new LaundryStates(application, items, catalog);

        screen.addSource(states, v -> rebuild());
        screen.addSource(weather, v -> rebuild());

        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

    public LiveData<Screen> getScreen() {
        return screen;
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    /** 화면이 다시 보일 때: 날짜가 바뀌었으면 세탁 중 → 깨끗함 등을 다시 계산 */
    public void refresh() {
        states.refresh();
    }

    // ─────────────────────────── 고르기 ───────────────────────────

    public void toggle(ClothingItem item) {
        if (!selected.remove(item.id)) {
            selected.add(item.id);
        }
        rebuild();
    }

    /** 묶음 안의 옷을 모두 고르기 (이미 모두 골랐으면 모두 풀기) */
    public void toggleGroup(String group) {
        Screen s = screen.getValue();
        if (s == null) {
            return;
        }
        List<Long> ids = new ArrayList<>();
        boolean all = true;
        for (Row r : s.rows) {
            if (r.type == Row.BASKET && group.equals(r.group)) {
                ids.add(r.item.id);
                all &= r.checked;
            }
        }
        if (all) {
            selected.removeAll(ids);
        } else {
            selected.addAll(ids);
        }
        rebuild();
    }

    // ─────────────────────────── 세탁하기 / 찾아옴 ───────────────────────────

    /** 고른 옷들 "세탁하기" → 세탁 중(드라이는 드라이 맡김). 몇 벌인지 돌려준다. */
    public int washSelected() {
        List<ClothingItem> closet = items.getValue();
        if (closet == null || selected.isEmpty()) {
            return 0;
        }
        List<ClothingItem> list = new ArrayList<>();
        for (ClothingItem item : closet) {
            if (selected.contains(item.id)) {
                list.add(item);
            }
        }
        selected.clear();
        repository.wash(list, Clock.today(), null);
        return list.size();
    }

    /** 드라이 맡긴 옷 "찾아옴" → 깨끗함 */
    public void pickUp(ClothingItem item) {
        repository.pickUp(item, Clock.today(), null);
    }

    // ─────────────────────────── 목록 만들기 ───────────────────────────

    private void rebuild() {
        List<ClothingItem> closet = items.getValue();
        Map<Long, LaundryCalculator.Result> map = states.getValue();
        if (closet == null || map == null) {
            return; // 아직 다 불러오지 않았다
        }

        List<Row> machine = new ArrayList<>();
        List<Row> wool = new ArrayList<>();
        List<Row> dry = new ArrayList<>();
        List<Row> washing = new ArrayList<>();
        List<Row> dryCleaning = new ArrayList<>();
        Set<Long> inBasket = new HashSet<>();
        List<LaundryCalculator.Result> all = new ArrayList<>();

        for (ClothingItem item : closet) {
            LaundryCalculator.Result r = map.get(item.id);
            if (r == null) {
                continue;
            }
            all.add(r);
            switch (r.status) {
                case SOON:
                case NEEDS_WASH: {
                    String group = groupOf(item.washMethod);
                    Row row = new Row(Row.BASKET, 0, group, item, r, selected.contains(item.id));
                    inBasket.add(item.id);
                    if (GROUP_DRY.equals(group)) dry.add(row);
                    else if (GROUP_WOOL.equals(group)) wool.add(row);
                    else machine.add(row);
                    break;
                }
                case WASHING:
                    washing.add(new Row(Row.WASHING, 0, null, item, r, false));
                    break;
                case DRY_CLEANING:
                    dryCleaning.add(new Row(Row.DRY_CLEANING, 0, null, item, r, false));
                    break;
                default:
                    break;
            }
        }
        // 바구니에서 빠진 옷(다른 화면에서 세탁함 등)은 고른 목록에서도 뺀다
        selected.retainAll(inBasket);

        List<Row> rows = new ArrayList<>();
        addSection(rows, R.string.laundry_group_machine, GROUP_MACHINE, machine);
        addSection(rows, R.string.laundry_group_wool, GROUP_WOOL, wool);
        addSection(rows, R.string.laundry_group_dry, GROUP_DRY, dry);
        addSection(rows, R.string.laundry_section_washing, null, washing);
        addSection(rows, R.string.laundry_section_dry_cleaning, null, dryCleaning);

        // 빨래 날 추천에 쓸 날씨 (홈에서 아직 날씨를 못 받았으면 날씨 없이 계산)
        WeatherData data = weather.getValue();
        LocalDate today = Clock.today();
        boolean rainToday = false;
        Integer humidity = null;
        List<LaundryCalculator.DayWeather> upcoming = new ArrayList<>();
        if (data != null) {
            humidity = data.currentHumidity();
            rainToday = data.isRainingNow();
            for (LaundryCalculator.DayWeather d : data.dayWeathers()) {
                if (d.date.equals(today) && d.maxPop >= LaundryCalculator.RAINY_POP) {
                    rainToday = true;
                }
                upcoming.add(d);
            }
        }
        LaundryCalculator.Advice advice = LaundryCalculator.adviseLaundryDay(all, today,
                rainToday, humidity, upcoming);
        boolean humidNow = humidity != null && humidity >= LaundryCalculator.HUMID;

        screen.setValue(new Screen(rows, advice, humidNow, selected.size()));
    }

    /** 목록이 비어 있지 않으면 머리글 + 줄들을 붙인다. 세탁 필요(게이지 높은 것)가 위로. */
    private static void addSection(List<Row> rows, int titleRes, String group, List<Row> list) {
        if (list.isEmpty()) {
            return;
        }
        list.sort((a, b) -> Integer.compare(b.result.gauge, a.result.gauge));
        rows.add(new Row(Row.HEADER, titleRes, group, null, null, false));
        rows.addAll(list);
    }

    /** 세탁 방법 → 바구니 묶음 */
    static String groupOf(String washMethod) {
        if (LaundryCalculator.WASH_DRY.equals(washMethod)) return GROUP_DRY;
        if (LaundryCalculator.WASH_WOOL.equals(washMethod)
                || LaundryCalculator.WASH_HAND.equals(washMethod)) return GROUP_WOOL;
        return GROUP_MACHINE;
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
