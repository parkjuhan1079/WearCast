package com.juhan.wearcast.ui;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.LoadStatus;
import com.juhan.wearcast.data.TemperatureLog;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.domain.AirQuality;
import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherPoint;
import com.juhan.wearcast.domain.WeatherWarning;
import com.juhan.wearcast.util.LocationHelper;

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
    private double placeLat = Double.NaN;
    private double placeLon = Double.NaN;

    /** 오늘 기온 기록 (하루 최저·최고 계산용) */
    private final TemperatureLog temperatureLog;

    /**
     * 날씨를 분석한 결과 (하루 최저·최고, 오늘 남은 시간 요약, 경고).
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

        Analysis(DailyTemperature.Result dayTemp, WeatherAnalyzer.Summary today,
                 List<WeatherWarning> warnings) {
            this.dayTemp = dayTemp;
            this.today = today;
            this.warnings = warnings;
        }
    }

    public HomeViewModel(@NonNull Application application) {
        super(application);
        temperatureLog = new TemperatureLog(application);
        // 날씨 데이터가 새로 들어올 때마다 analyze()를 돌려 결과를 바꾼다.
        analysis.addSource(repository.getWeatherData(), data -> {
            if (data != null) {
                analysis.setValue(analyze(data));
            }
        });
    }

    public LiveData<Analysis> getAnalysis() {
        return analysis;
    }

    /** 기온을 기록하고, 하루 최저·최고와 경고를 계산한다. (계산이 가벼워서 메인 스레드에서 해도 된다) */
    private Analysis analyze(WeatherData data) {
        // 1) 이번에 받은 현재 기온을 오늘 기록에 추가
        temperatureLog.add(data.current.dt, data.current.main.temp, data.lat, data.lon);

        // 2) 1시간 단위 날씨 → 오늘 남은 시간 요약
        LocalDateTime now = LocalDateTime.now(WeatherAnalyzer.SEOUL);
        List<WeatherPoint> hourly = data.hourlyPoints();
        WeatherAnalyzer.Summary today = WeatherAnalyzer.analyzeRestOfToday(hourly, now);

        // 3) 저장 기록 + 남은 예보 → 하루 최저·최고
        DailyTemperature.Result dayTemp = DailyTemperature.calculate(
                temperatureLog.load(now.toLocalDate()), hourly, now.toLocalDate());

        // 4) 경고
        AirQuality.Grade air = null;
        AirPollutionResponse.Item item = data.air != null ? data.air.firstItem() : null;
        if (item != null && item.components != null) {
            air = AirQuality.overall(item.components.pm10, item.components.pm25);
        }
        List<WeatherWarning> warnings =
                WeatherAnalyzer.homeWarnings(today, dayTemp.min, dayTemp.max, air);

        return new Analysis(dayTemp, today, warnings);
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
            Log.d(LocationHelper.TAG, "동네 이름: 같은 좌표라 재사용 → " + placeName.getValue());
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
    }
}
