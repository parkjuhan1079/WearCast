package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import com.juhan.wearcast.data.CareRepository;
import com.juhan.wearcast.data.DailyWeatherRepository;
import com.juhan.wearcast.data.WearRecordRepository;
import com.juhan.wearcast.data.db.CareEvent;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.DailyWeather;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.Garment;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.util.Clock;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 옷마다의 세탁 게이지·상태 (옷 id → 계산 결과).
 *
 * MediatorLiveData: 옷장, 착용 기록, 냄새·오염 기록, 하루 날씨(습도), 세부 종류 표 중 하나라도 바뀌면
 * LaundryCalculator로 전부 다시 계산해서 새 값을 보낸다.
 * → 착용 기록을 고치거나 지우거나 "세탁하기"를 누르면 옷장·추천·세탁 바구니의 게이지가 저절로 바뀐다.
 *
 * 옷장 탭, 오늘의 코디, 세탁 탭, 옷 상세가 모두 이 클래스를 같이 쓴다.
 */
public class LaundryStates extends MediatorLiveData<Map<Long, LaundryCalculator.Result>> {

    /** 세탁한 날의 습도는 며칠 전까지만 있으면 된다 (세탁 중은 길어야 3일) */
    private static final int HUMIDITY_DAYS = 7;

    private final LiveData<List<ClothingItem>> items;
    private final LiveData<ClothingCatalog> catalog;
    private final LiveData<List<RecordWithItems>> records;
    private final LiveData<List<DailyWeather>> weathers;
    private final LiveData<List<CareEvent>> cares;

    public LaundryStates(Application app, LiveData<List<ClothingItem>> items,
                         LiveData<ClothingCatalog> catalog) {
        this.items = items;
        this.catalog = catalog;
        records = new WearRecordRepository(app).observeAll();
        weathers = new DailyWeatherRepository(app).observeSince(
                Clock.today().minusDays(HUMIDITY_DAYS));
        addSource(items, v -> recompute());
        addSource(catalog, v -> recompute());
        addSource(records, v -> recompute());
        addSource(weathers, v -> recompute());
        cares = new CareRepository(app).observeAll();
        addSource(cares, v -> recompute());
    }

    /** 앱을 켜 둔 채 날짜가 바뀌었을 때 등, 지금 날짜로 다시 계산 (화면이 다시 보일 때 부른다) */
    public void refresh() {
        recompute();
    }

    private void recompute() {
        List<ClothingItem> closet = items.getValue();
        ClothingCatalog c = catalog.getValue();
        List<RecordWithItems> saved = records.getValue();
        List<DailyWeather> days = weathers.getValue();
        List<CareEvent> events = cares.getValue();
        if (closet == null || c == null || saved == null || days == null || events == null) {
            return; // 아직 다 불러오지 않았다
        }
        setValue(compute(closet, c, saved, events, days, Clock.today()));
    }

    /** 옷 id → 게이지·상태 */
    static Map<Long, LaundryCalculator.Result> compute(List<ClothingItem> closet,
                                                      ClothingCatalog catalog,
                                                      List<RecordWithItems> records,
                                                      List<CareEvent> events,
                                                      List<DailyWeather> days, LocalDate today) {
        Map<Long, List<LaundryCalculator.Wear>> wears = wearsByItem(records);
        Map<Long, List<LaundryCalculator.Care>> careMap = caresByItem(events);
        Map<String, Integer> humidity = new HashMap<>();
        for (DailyWeather d : days) {
            humidity.put(d.date, d.humidity);
        }

        Map<Long, LaundryCalculator.Result> map = new HashMap<>();
        for (ClothingItem item : closet) {
            LaundryCalculator.Item info = toItem(item, catalog);
            List<LaundryCalculator.Wear> list = wears.get(item.id);
            Integer washDayHumidity = item.statusDate != null ? humidity.get(item.statusDate) : null;
            map.put(item.id, LaundryCalculator.evaluate(info,
                    list != null ? list : new ArrayList<>(), careMap.get(item.id), today,
                    washDayHumidity));
        }
        return map;
    }

    /** DB의 옷 → 계산용 옷 정보 */
    static LaundryCalculator.Item toItem(ClothingItem item, ClothingCatalog catalog) {
        return new LaundryCalculator.Item(catalog.subType(item.subType), item.wearLimit,
                item.washMethod, item.gaugeOffset, item.status, parseDate(item.statusDate),
                parseDate(item.lastWashDate));
    }

    /**
     * 착용 기록 → 옷 id별 "입은 기록" 목록.
     * 기록 하나에 받쳐 입은 상의(INNER)나 하의 발열 내의(BOTTOM_INNER)가 있었는지도 함께 넣어 준다
     * (겉 상의·바지의 "받쳐 입음 ×0.5"에 쓴다).
     */
    static Map<Long, List<LaundryCalculator.Wear>> wearsByItem(List<RecordWithItems> records) {
        Map<Long, List<LaundryCalculator.Wear>> map = new HashMap<>();
        for (RecordWithItems r : records) {
            LocalDate date = parseDate(r.record.date);
            if (date == null || r.items == null) {
                continue;
            }
            boolean withInner = false;
            boolean withBottomInner = false;
            for (WearRecordItem i : r.items) {
                if (WearRecordItem.ROLE_INNER.equals(i.role)) withInner = true;
                if (WearRecordItem.ROLE_BOTTOM_INNER.equals(i.role)) withBottomInner = true;
            }
            for (WearRecordItem i : r.items) {
                List<LaundryCalculator.Wear> list = map.get(i.itemId);
                if (list == null) {
                    list = new ArrayList<>();
                    map.put(i.itemId, list);
                }
                list.add(new LaundryCalculator.Wear(date, i.role, r.record.maxFeels,
                        r.record.sweaty, withInner, withBottomInner));
            }
        }
        return map;
    }

    /** 냄새·오염 기록(DB) → 옷 id별 계산용 기록 목록 */
    static Map<Long, List<LaundryCalculator.Care>> caresByItem(List<CareEvent> events) {
        Map<Long, List<LaundryCalculator.Care>> map = new HashMap<>();
        for (CareEvent e : events) {
            LocalDate date = parseDate(e.date);
            if (date == null) {
                continue;
            }
            List<LaundryCalculator.Care> list = map.get(e.itemId);
            if (list == null) {
                list = new ArrayList<>();
                map.put(e.itemId, list);
            }
            list.add(new LaundryCalculator.Care(date, e.type, e.resolved, parseDate(e.checkDate)));
        }
        return map;
    }

    /** 이 옷의 냄새·오염 기록만 */
    List<LaundryCalculator.Care> caresOf(long itemId) {
        List<CareEvent> events = cares.getValue();
        if (events == null) {
            return new ArrayList<>();
        }
        List<LaundryCalculator.Care> list = caresByItem(events).get(itemId);
        return list != null ? list : new ArrayList<>();
    }

    /** 이 옷의 입은 기록만 (옷 상세의 "아직 괜찮아"·"게이지 조정" 계산용) */
    static List<LaundryCalculator.Wear> wearsOf(long itemId, List<RecordWithItems> records) {
        List<LaundryCalculator.Wear> list = wearsByItem(records).get(itemId);
        return list != null ? list : new ArrayList<>();
    }

    /** 지금 옷장 (아직 안 읽었으면 null) */
    List<ClothingItem> getCloset() {
        return items.getValue();
    }

    /** 지금 저장된 착용 기록 (아직 안 읽었으면 null) */
    List<RecordWithItems> getRecords() {
        return records.getValue();
    }

    /** 계산 결과 → 추천에서 쓰는 상태. 세탁 중·드라이 맡김은 집에 없으니 추천하지 않는다. */
    static Garment.State garmentState(LaundryCalculator.Result r) {
        if (r == null) {
            return Garment.State.CLEAN;
        }
        switch (r.status) {
            case AIRING:
                return Garment.State.AIRING;
            case WASHING:
            case DRY_CLEANING:
                return Garment.State.UNAVAILABLE;
            default:
                return Garment.State.CLEAN; // 곧 세탁·세탁 필요는 게이지로 걸러진다
        }
    }

    static LocalDate parseDate(String iso) {
        if (iso == null) {
            return null;
        }
        try {
            return LocalDate.parse(iso);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
