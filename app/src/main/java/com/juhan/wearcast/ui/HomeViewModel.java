package com.juhan.wearcast.ui;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.LoadStatus;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.util.LocationHelper;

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

    public HomeViewModel(@NonNull Application application) {
        super(application);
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
