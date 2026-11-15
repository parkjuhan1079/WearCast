package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.util.Clock;
import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.DailyWeatherRepository;
import com.juhan.wearcast.data.LoadStatus;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.domain.AirQuality;
import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherComparison;
import com.juhan.wearcast.domain.WeatherPoint;
import com.juhan.wearcast.domain.WeatherWarning;
import com.juhan.wearcast.util.LocationHelper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 홈 화면의 데이터 보관소.
 * ViewModel은 화면 회전으로 Fragment가 새로 만들어져도 그대로 남아 있어서, 받아 둔 값을 잃지 않는다.
 */
public class HomeViewModel extends AndroidViewModel {

    private final WeatherRepository repository = WeatherRepository.getInstance();

    /** 동네 이름 (Geocoder 결과). null이면 화면에서 API의 지역 이름을 대신 쓴다. */
    private final MutableLiveData<String> placeName = new MutableLiveData<>();

    /** 위치 출처 (현재 위치 / 최근 위치 / 저장 위치 / 기본값). */
    private final MutableLiveData<LocationHelper.Source> locationSource = new MutableLiveData<>();

    // Geocoder는 오래 걸릴 수 있어서 백그라운드 스레드 하나에서 돌린다.
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // 날씨 기록(DB) 저장·분석용 백그라운드 스레드. 하나라서 저장이 순서대로 하나씩 실행된다.
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private double placeLat = Double.NaN;
    private double placeLon = Double.NaN;

    /** 하루 날씨 기록 (Room). 하루 최저·최고와 "어제보다" 계산에 쓴다. */
    private final DailyWeatherRepository dailyWeatherRepository;
    private final AppSettings settings;

    /**
     * 날씨를 분석한 결과 (하루 최저·최고, 오늘 남은 시간 요약, 경고, 어제 비교).
     * MediatorLiveData: 다른 LiveData(여기서는 날씨 데이터)를 지켜보다가 값이 바뀌면
     * 그 값으로 새 결과를 만들어 내보낸다.
     */
    private final MediatorLiveData<Analysis> analysis = new MediatorLiveData<>();

    /** 홈 화면에 필요한 분석 결과 묶음. */
    public static class Analysis {
        public final DailyTemperature.Result dayTemp;
        /** 지금부터 오늘 자정 전까지 요약. 남은 칸이 없으면 null. */
        public final WeatherAnalyzer.Summary today;
        public final List<WeatherWarning> warnings;
        /** 오늘 − 어제 평균 체감 (°). 어제 기록이 없거나 차이가 2° 미만이면 null → 숨김 */
        public final Integer yesterdayDiff;
        /** 확정한 코디의 예보 체감이 바뀐 정도 (°, 지금 − 확정 때). 3° 미만이면 null → 숨김 */
        public final Integer forecastChange;

        Analysis(DailyTemperature.Result dayTemp, WeatherAnalyzer.Summary today,
                 List<WeatherWarning> warnings, Integer yesterdayDiff, Integer forecastChange) {
            this.dayTemp = dayTemp;
            this.today = today;
            this.warnings = warnings;
            this.yesterdayDiff = yesterdayDiff;
            this.forecastChange = forecastChange;
        }
    }

    public HomeViewModel(@NonNull Application application) {
        super(application);
        dailyWeatherRepository = new DailyWeatherRepository(application);
        settings = new AppSettings(application);
        // 날씨 데이터가 새로 들어올 때마다 analyze()를 돌려 결과를 바꾼다.
        // analyze()는 DB를 읽고 쓰므로 백그라운드(dbExecutor)에서 돌리고,
        // 결과는 postValue로 메인 스레드에 넘긴다 (백그라운드에서는 setValue를 쓸 수 없다).
        analysis.addSource(repository.getWeatherData(), data -> {
            if (data != null) {
                dbExecutor.execute(() -> analysis.postValue(analyze(data)));
            }
        });
    }

    public LiveData<Analysis> getAnalysis() {
        return analysis;
    }

    /** 마지막으로 계산한 날짜 (날짜가 바뀌었는지 확인용) */
    private LocalDate day = Clock.today();

    /**
     * 11단계: 날짜가 바뀌었으면(자정이 지남·다음 날 다시 엶·시연 날짜 넘기기)
     * 받아 둔 날씨로 오늘 최저·최고·경고·어제 비교·예보 변화를 새 날짜 기준으로 다시 계산한다.
     * @return 날짜가 바뀌었으면 true (홈 화면이 날씨도 새로 받는다)
     */
    public boolean onDayChanged(LocalDate newDay) {
        if (newDay.equals(day)) {
            return false;
        }
        day = newDay;
        WeatherData data = repository.getWeatherData().getValue();
        if (data != null) {
            dbExecutor.execute(() -> analysis.postValue(analyze(data)));
        }
        return true;
    }

    /**
     * 오늘 날씨를 DB(DailyWeather)에 저장하고, 하루 최저·최고·경고·어제 비교를 계산한다.
     * ⚠ 백그라운드 스레드에서 부른다 (DB 작업).
     */
    private Analysis analyze(WeatherData data) {
        LocalDateTime now = Clock.now(); // 시연 모드면 날짜 오프셋이 들어간 시각
        LocalDate today = now.toLocalDate();

        // 1) 1시간 단위 날씨 → 오늘 남은 시간 요약
        List<WeatherPoint> hourly = data.hourlyPoints();
        WeatherAnalyzer.Summary todaySummary = WeatherAnalyzer.analyzeRestOfToday(hourly, now);

        // 2) 오늘 기록에 합쳐 저장 → 하루 최저·최고, 어제 기록
        DailyWeatherRepository.Recorded recorded = dailyWeatherRepository.recordToday(
                today, hourly, data.current.main.humidity, data.lat, data.lon);
        DailyTemperature.Result dayTemp = recorded.dayTemp;

        // 3) 어제보다 N° (기본 활동 시간대의 평균 체감 비교)
        Integer yesterdayDiff = WeatherComparison.diffFromYesterday(
                recorded.todayFeels, recorded.yesterdayFeels,
                settings.getDefaultStart(), settings.getDefaultEnd());

        // 4) 경고
        AirQuality.Grade air = null;
        AirPollutionResponse.Item item = data.air != null ? data.air.firstItem() : null;
        if (item != null && item.components != null) {
            air = AirQuality.overall(item.components.pm10, item.components.pm25);
        }
        List<WeatherWarning> warnings =
                WeatherAnalyzer.homeWarnings(todaySummary, dayTemp.min, dayTemp.max, air);

        // 5) 예보 변화 (10단계): 오늘 확정한 코디 → 없으면 내일 확정한 코디
        Integer change = dailyWeatherRepository.forecastChange(today, hourly, now);
        if (change == null) {
            change = dailyWeatherRepository.forecastChange(today.plusDays(1), hourly, now);
        }

        return new Analysis(dayTemp, todaySummary, warnings, yesterdayDiff, change);
    }

    public LiveData<WeatherData> getWeatherData() {
        return repository.getWeatherData();
    }

    public LiveData<LoadStatus> getStatus() {
        return repository.getStatus();
    }

    public LiveData<String> getErrorMessage() {
        return repository.getErrorMessage();
    }

    public LiveData<String> getPlaceName() {
        return placeName;
    }

    public LiveData<LocationHelper.Source> getLocationSource() {
        return locationSource;
    }

    /** 좌표가 정해지면 날씨와 동네 이름을 불러온다. source는 좌표를 어디서 얻었는지(화면 표시용). */
    public void load(double lat, double lon, LocationHelper.Source source, boolean force) {
        locationSource.setValue(source);
        repository.loadWeather(lat, lon, force);

        // 같은 좌표의 동네 이름은 이미 구했으면 다시 구하지 않는다.
        if (lat == placeLat && lon == placeLon && placeName.getValue() != null) {
            return;
        }
        placeLat = lat;
        placeLon = lon;
        executor.execute(() -> {
            // 여기는 백그라운드 스레드: setValue 대신 postValue로 메인 스레드에 값을 넘긴다.
            String name = LocationHelper.findPlaceName(getApplication(), lat, lon);
            placeName.postValue(name);
        });
    }

    @Override
    protected void onCleared() {
        // 화면이 완전히 끝나면 스레드도 정리한다.
        executor.shutdown();
        dbExecutor.shutdown();
    }
}
