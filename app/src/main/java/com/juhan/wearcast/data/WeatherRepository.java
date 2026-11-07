package com.juhan.wearcast.data;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.BuildConfig;
import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;

import java.io.IOException;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * 날씨 데이터를 가져오는 창구.
 * - Current → Forecast → Air Pollution 순서로 하나씩 호출한다 (enqueue = 백그라운드에서 요청).
 * - 결과는 LiveData에 넣고, 화면은 LiveData를 "관찰(observe)"해서 값이 바뀌면 자동으로 다시 그린다.
 * - 같은 위치를 10분 안에 다시 부르면 네트워크를 쓰지 않고 저장해 둔 결과를 그대로 쓴다.
 *
 * 앱 전체에서 하나만 만들어 쓴다(싱글톤). 그래서 홈과 시간별 날씨 화면이 같은 결과를 공유할 수 있다.
 */
public class WeatherRepository {

    /** 위치·캐시 확인용 로그 태그 (LocationHelper와 같은 태그). API 키는 절대 찍지 않는다. */
    private static final String TAG = "WearCastLoc";

    private static final String BASE_URL = "https://api.openweathermap.org/";
    private static final String UNITS = "metric"; // °C, m/s
    private static final String LANG = "kr";      // 날씨 설명을 한국어로

    /** 같은 위치를 다시 호출하지 않는 시간: 10분 */
    private static final long CACHE_MILLIS = 10 * 60 * 1000L;
    /** 위도·경도가 이만큼(약 1km) 안에서 바뀌면 같은 위치로 본다. */
    private static final double SAME_PLACE_DEGREES = 0.01;

    private static WeatherRepository instance;

    /** 어디서든 WeatherRepository.getInstance()로 같은 객체를 받는다. */
    public static synchronized WeatherRepository getInstance() {
        if (instance == null) {
            instance = new WeatherRepository();
        }
        return instance;
    }

    private final WeatherApi api;

    // MutableLiveData: 여기(Repository)에서만 값을 바꾸고, 밖에는 읽기 전용 LiveData로 내보낸다.
    private final MutableLiveData<WeatherData> weatherData = new MutableLiveData<>();
    private final MutableLiveData<LoadStatus> status = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    private boolean isLoading = false;

    private WeatherRepository() {
        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl(BASE_URL)
                .addConverterFactory(GsonConverterFactory.create()) // JSON → Java 객체 자동 변환
                .build();
        api = retrofit.create(WeatherApi.class);
    }

    public LiveData<WeatherData> getWeatherData() {
        return weatherData;
    }

    public LiveData<LoadStatus> getStatus() {
        return status;
    }

    public LiveData<String> getErrorMessage() {
        return errorMessage;
    }

    /**
     * 날씨를 불러온다. 메인 스레드에서 불러야 한다 (setValue 사용).
     *
     * @param force true면 10분 규칙을 무시하고 바로 다시 호출한다 (당겨서 새로고침, 재시도 버튼).
     */
    public void loadWeather(double lat, double lon, boolean force) {
        if (isLoading) {
            Log.d(TAG, "날씨: 이미 불러오는 중이라 건너뜀 (lat=" + lat + ", lon=" + lon + ")");
            return; // 이미 불러오는 중이면 또 부르지 않는다
        }
        if (!force && isFresh(lat, lon)) {
            Log.d(TAG, "날씨: 10분 캐시 사용 (lat=" + lat + ", lon=" + lon + ")");
            status.setValue(LoadStatus.SUCCESS); // 저장해 둔 값을 그대로 쓴다
            return;
        }
        Log.d(TAG, "날씨: API 호출 (force=" + force + ", lat=" + lat + ", lon=" + lon + ")");
        if (BuildConfig.OPENWEATHER_API_KEY.isEmpty()) {
            fail("local.properties에 OPENWEATHER_API_KEY를 넣어 주세요.");
            return;
        }

        isLoading = true;
        status.setValue(LoadStatus.LOADING);
        requestCurrent(lat, lon);
    }

    /** 같은 위치의 결과가 10분 안에 받아 둔 것인지 확인한다. */
    private boolean isFresh(double lat, double lon) {
        WeatherData last = weatherData.getValue();
        if (last == null) {
            return false;
        }
        boolean samePlace = Math.abs(last.lat - lat) < SAME_PLACE_DEGREES
                && Math.abs(last.lon - lon) < SAME_PLACE_DEGREES;
        boolean recent = System.currentTimeMillis() - last.fetchedAtMillis < CACHE_MILLIS;
        return samePlace && recent;
    }

    // 1) 현재 날씨
    private void requestCurrent(double lat, double lon) {
        String key = BuildConfig.OPENWEATHER_API_KEY;
        // enqueue: 요청을 백그라운드에서 보내고, 응답이 오면 아래 콜백(onResponse/onFailure)을
        // 메인 스레드에서 불러준다. 그래서 콜백 안에서 setValue를 써도 된다.
        api.getCurrentWeather(lat, lon, UNITS, LANG, key).enqueue(new Callback<CurrentWeatherResponse>() {
            @Override
            public void onResponse(@NonNull Call<CurrentWeatherResponse> call,
                                   @NonNull Response<CurrentWeatherResponse> response) {
                CurrentWeatherResponse body = response.body();
                if (response.isSuccessful() && body != null && body.main != null) {
                    requestForecast(lat, lon, body); // 성공하면 다음 단계로
                } else {
                    fail(httpErrorMessage(response.code()));
                }
            }

            @Override
            public void onFailure(@NonNull Call<CurrentWeatherResponse> call, @NonNull Throwable t) {
                fail(networkErrorMessage(t));
            }
        });
    }

    // 2) 5일 / 3시간 예보
    private void requestForecast(double lat, double lon, CurrentWeatherResponse current) {
        String key = BuildConfig.OPENWEATHER_API_KEY;
        api.getForecast(lat, lon, UNITS, LANG, key).enqueue(new Callback<ForecastResponse>() {
            @Override
            public void onResponse(@NonNull Call<ForecastResponse> call,
                                   @NonNull Response<ForecastResponse> response) {
                ForecastResponse body = response.body();
                if (response.isSuccessful() && body != null && body.list != null) {
                    requestAir(lat, lon, current, body);
                } else {
                    fail(httpErrorMessage(response.code()));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ForecastResponse> call, @NonNull Throwable t) {
                fail(networkErrorMessage(t));
            }
        });
    }

    // 3) 미세먼지. 이것만 실패하면 날씨는 그대로 보여주고 미세먼지 칸만 비워 둔다.
    private void requestAir(double lat, double lon, CurrentWeatherResponse current,
                            ForecastResponse forecast) {
        String key = BuildConfig.OPENWEATHER_API_KEY;
        api.getAirPollution(lat, lon, key).enqueue(new Callback<AirPollutionResponse>() {
            @Override
            public void onResponse(@NonNull Call<AirPollutionResponse> call,
                                   @NonNull Response<AirPollutionResponse> response) {
                AirPollutionResponse air = response.isSuccessful() ? response.body() : null;
                succeed(new WeatherData(lat, lon, current, forecast, air, System.currentTimeMillis()));
            }

            @Override
            public void onFailure(@NonNull Call<AirPollutionResponse> call, @NonNull Throwable t) {
                succeed(new WeatherData(lat, lon, current, forecast, null, System.currentTimeMillis()));
            }
        });
    }

    private void succeed(WeatherData data) {
        Log.d(TAG, "날씨: 받음 (API 지역 이름=" + data.current.name + ", lat=" + data.lat + ", lon=" + data.lon + ")");
        isLoading = false;
        weatherData.setValue(data);
        status.setValue(LoadStatus.SUCCESS);
    }

    private void fail(String message) {
        Log.d(TAG, "날씨: 실패 - " + message);
        isLoading = false;
        errorMessage.setValue(message);
        status.setValue(LoadStatus.ERROR);
    }

    private String httpErrorMessage(int code) {
        if (code == 401) {
            // 새로 만든 API 키는 활성화까지 몇 시간 걸릴 수 있다.
            return "API 키가 올바르지 않거나 아직 활성화되지 않았어요.";
        }
        if (code == 429) {
            return "요청이 너무 많아요. 잠시 후 다시 시도해 주세요.";
        }
        return "날씨 정보를 불러오지 못했어요. (오류 " + code + ")";
    }

    private String networkErrorMessage(Throwable t) {
        if (t instanceof IOException) {
            return "인터넷 연결을 확인해 주세요.";
        }
        return "날씨 정보를 불러오지 못했어요.";
    }
}
