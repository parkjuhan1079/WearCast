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
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.Garment;
import com.juhan.wearcast.domain.OutfitRecommender;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherWarning;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 오늘의 코디 화면의 데이터 보관소.
 * 날씨(홈에서 받은 것) + 옷장(DB) + 입력(활동 시간·체크) 중 하나라도 바뀌면 추천을 다시 계산한다.
 */
public class OutfitViewModel extends AndroidViewModel {

    /** 화면에 보여줄 상태 */
    public enum State {
        LOADING,     // 날씨·옷장을 아직 불러오는 중
        ENDED,       // 오늘 활동 시간이 이미 지났다
        READY        // 추천 결과 있음
    }

    /** 화면에 보여줄 것 묶음 */
    public static class Display {
        public final State state;
        public final OutfitRecommender.Result result;
        public final WeatherAnalyzer.Summary summary;
        public final List<WeatherWarning> warnings;

        Display(State state, OutfitRecommender.Result result, WeatherAnalyzer.Summary summary,
                List<WeatherWarning> warnings) {
            this.state = state;
            this.result = result;
            this.summary = summary;
            this.warnings = warnings;
        }
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final LiveData<WeatherData> weather = WeatherRepository.getInstance().getWeatherData();
    private final LiveData<List<ClothingItem>> items;
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();

    // 입력 값 (기본 활동 시간은 첫 실행 세팅에서 정한 값)
    private final MutableLiveData<LocalTime> start = new MutableLiveData<>();
    private final MutableLiveData<LocalTime> end = new MutableLiveData<>();
    private final MutableLiveData<Boolean> indoor = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> sweaty = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> smelly = new MutableLiveData<>(false);

    /** 입력·날씨·옷장 중 하나라도 바뀌면 recompute()로 새 결과를 만든다. */
    private final MediatorLiveData<Display> display = new MediatorLiveData<>();

    public OutfitViewModel(@NonNull Application application) {
        super(application);
        items = new ClosetRepository(application).observeAll();
        AppSettings settings = new AppSettings(application);
        start.setValue(settings.getDefaultStart());
        end.setValue(settings.getDefaultEnd());

        display.addSource(weather, v -> recompute());
        display.addSource(items, v -> recompute());
        display.addSource(catalog, v -> recompute());
        display.addSource(start, v -> recompute());
        display.addSource(end, v -> recompute());
        display.addSource(indoor, v -> recompute());
        display.addSource(sweaty, v -> recompute());
        display.addSource(smelly, v -> recompute());

        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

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

    /**
     * 추천 다시 계산. 옷 수십 벌의 조합(수천 개) 정도라 메인 스레드에서 해도 금방 끝난다.
     * (DB·네트워크는 여기서 하지 않는다: 이미 LiveData로 받아 둔 값만 쓴다)
     */
    private void recompute() {
        WeatherData data = weather.getValue();
        List<ClothingItem> closet = items.getValue();
        ClothingCatalog c = catalog.getValue();
        LocalTime from = start.getValue();
        LocalTime to = end.getValue();
        if (data == null || closet == null || c == null || from == null || to == null) {
            display.setValue(new Display(State.LOADING, null, null, new ArrayList<>()));
            return;
        }

        // 활동 시간만 잘라 날씨 요약 (지난 시간은 빼고, 자정을 넘기면 다음 날까지)
        LocalDateTime now = LocalDateTime.now(WeatherAnalyzer.SEOUL);
        LocalDate today = now.toLocalDate();
        WeatherAnalyzer.Summary summary =
                WeatherAnalyzer.analyzeActivity(data.hourlyPoints(), today, from, to, now);
        if (summary == null) {
            display.setValue(new Display(State.ENDED, null, null, new ArrayList<>()));
            return;
        }

        OutfitRecommender.Conditions conditions = new OutfitRecommender.Conditions(
                summary, activityHours(from, to), isIndoor(), isSweaty(), isSmelly());
        OutfitRecommender.Result result =
                OutfitRecommender.recommend(toGarments(closet, c), conditions);
        display.setValue(new Display(State.READY, result, summary,
                WeatherAnalyzer.activityWarnings(summary)));
    }

    /** 활동 시간 길이 (시간). 끝이 시작보다 이르면 자정을 넘긴 것으로 본다. */
    static double activityHours(LocalTime from, LocalTime to) {
        long minutes = Duration.between(from, to).toMinutes();
        if (minutes <= 0) {
            minutes += 24 * 60;
        }
        return minutes / 60.0;
    }

    /** DB의 옷(ClothingItem) → 추천 로직용 옷(Garment) */
    static List<Garment> toGarments(List<ClothingItem> closet, ClothingCatalog catalog) {
        List<Garment> list = new ArrayList<>();
        for (ClothingItem item : closet) {
            ClothingCatalog.SubType subType = catalog.subType(item.subType);
            if (subType == null) {
                continue; // 표에 없는 종류(예전 데이터)는 건너뛴다
            }
            list.add(new Garment(item.id, subType, item.color, item.material, item.warmthAdj,
                    ClothingStatus.gaugePercent(item), stateOf(item)));
        }
        return list;
    }

    private static Garment.State stateOf(ClothingItem item) {
        switch (item.status) {
            case ClothingItem.STATUS_AIRING:
                return Garment.State.AIRING;
            case ClothingItem.STATUS_WASHING:
            case ClothingItem.STATUS_DRY_CLEANING:
                return Garment.State.UNAVAILABLE;
            default:
                return Garment.State.CLEAN;
        }
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
