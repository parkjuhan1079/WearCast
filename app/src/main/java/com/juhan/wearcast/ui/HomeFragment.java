package com.juhan.wearcast.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.LoadStatus;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.model.AirPollutionResponse;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.databinding.FragmentHomeBinding;
import com.juhan.wearcast.domain.AirQuality;
import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.util.LocationHelper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

/**
 * 오늘 탭 1페이지: 홈.
 * 동네 이름, 현재 날씨, 오늘 최저·최고, 미세먼지를 보여준다.
 * 이 화면은 "표시"만 하고, 데이터는 HomeViewModel(→ WeatherRepository)에서 LiveData로 받는다.
 */
public class HomeFragment extends Fragment {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.tempText 처럼 바로 쓸 수 있다.
    private FragmentHomeBinding binding;
    private HomeViewModel viewModel;
    private LocationHelper locationHelper;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 권한 요청 결과를 받는 콜백 등록 때문에 onCreate에서 만들어야 한다.
        locationHelper = new LocationHelper(this);
        // ViewModelProvider: 화면 회전 후에도 같은 ViewModel 객체를 돌려준다.
        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // 아래로 당기면 / 재시도 버튼을 누르면 → 10분 규칙 무시하고 바로 새로 불러온다.
        binding.swipeRefresh.setOnRefreshListener(() -> loadWeather(true));
        binding.retryButton.setOnClickListener(v -> loadWeather(true));

        // observe: LiveData 값이 바뀔 때마다 아래 람다가 불린다.
        // getViewLifecycleOwner()를 넘기면 화면이 사라질 때 자동으로 관찰을 멈춘다.
        viewModel.getStatus().observe(getViewLifecycleOwner(), status -> updateVisibility());
        viewModel.getWeatherData().observe(getViewLifecycleOwner(), data -> {
            showWeather(data);
            updateVisibility();
        });
        viewModel.getErrorMessage().observe(getViewLifecycleOwner(),
                message -> binding.errorText.setText(message));
        viewModel.getPlaceName().observe(getViewLifecycleOwner(), name -> showPlaceName());
        viewModel.getLocationSource().observe(getViewLifecycleOwner(), source -> showUpdatedText());

        // 화면이 열릴 때 불러오기 (같은 위치를 10분 안에 다시 열면 저장해 둔 값을 쓴다)
        loadWeather(false);
    }

    /**
     * 위치를 정한 다음, 그 위치의 날씨를 불러온다.
     * 위치는 매번 새로 요청하고, force=true(당겨서 새로고침·재시도)면 10분 캐시도 무시한다.
     */
    private void loadWeather(boolean force) {
        Log.d(LocationHelper.TAG, force ? "새로고침 시작 (당김/재시도)" : "화면 열림: 불러오기 시작");
        binding.swipeRefresh.setRefreshing(true);
        locationHelper.requestLocation((lat, lon, source) -> {
            // 위치를 받는 사이에 화면이 닫혔으면 아무것도 하지 않는다.
            if (binding == null) {
                return;
            }
            viewModel.load(lat, lon, source, force);
        });
    }

    /** "09:15 업데이트 · 현재 위치" 처럼 업데이트 시각과 위치 출처를 보여준다. */
    private void showUpdatedText() {
        WeatherData data = viewModel.getWeatherData().getValue();
        if (data == null) {
            return;
        }
        String updated = Instant.ofEpochMilli(data.fetchedAtMillis)
                .atZone(DailyTemperature.SEOUL)
                .format(TIME_FORMAT);
        LocationHelper.Source source = viewModel.getLocationSource().getValue();
        if (source != null) {
            binding.updatedText.setText(getString(R.string.home_updated_with_source, updated, source.label));
        } else {
            binding.updatedText.setText(getString(R.string.home_updated, updated));
        }
    }

    /** 상태에 따라 로딩 표시 / 내용 / 오류 안내를 보이거나 숨긴다. */
    private void updateVisibility() {
        LoadStatus status = viewModel.getStatus().getValue();
        WeatherData data = viewModel.getWeatherData().getValue();
        boolean isError = status == LoadStatus.ERROR;

        binding.swipeRefresh.setRefreshing(status == LoadStatus.LOADING);
        binding.errorLayout.setVisibility(isError ? View.VISIBLE : View.GONE);
        binding.contentLayout.setVisibility(!isError && data != null ? View.VISIBLE : View.GONE);
    }

    private void showWeather(WeatherData data) {
        if (data == null) {
            return;
        }
        showPlaceName();
        showUpdatedText();

        showCurrent(data.current);
        showTodayRange(data.current, data.forecast);
        showAir(data.air);
    }

    /** 동네 이름: Geocoder 결과 → 없으면 API의 지역 이름 → 그것도 없으면 "현재 위치". */
    private void showPlaceName() {
        String name = viewModel.getPlaceName().getValue();
        if (name == null) {
            WeatherData data = viewModel.getWeatherData().getValue();
            if (data != null && data.current != null && data.current.name != null
                    && !data.current.name.isEmpty()) {
                name = data.current.name;
            } else {
                name = getString(R.string.home_place_unknown);
            }
        }
        binding.placeText.setText(name);
    }

    private void showCurrent(CurrentWeatherResponse current) {
        binding.tempText.setText(getString(R.string.home_temp, round(current.main.temp)));
        binding.feelsLikeText.setText(getString(R.string.home_feels_like, round(current.main.feelsLike)));
        binding.humidityText.setText(getString(R.string.home_humidity, current.main.humidity));

        WeatherCondition condition = current.firstCondition();
        binding.iconText.setText(WeatherIcons.emojiFor(condition != null ? condition.icon : null));
        binding.descriptionText.setText(condition != null && condition.description != null
                ? condition.description : "");

        // wind나 gust는 응답에 없을 수 있으므로 null을 먼저 확인한다.
        if (current.wind != null) {
            binding.windText.setText(getString(R.string.home_wind, current.wind.speed));
        } else {
            binding.windText.setText(getString(R.string.home_wind, 0.0));
        }
        if (current.wind != null && current.wind.gust != null) {
            binding.gustText.setText(getString(R.string.home_gust, current.wind.gust));
        } else {
            binding.gustText.setText(R.string.home_gust_none);
        }
    }

    /** 현재 기온 + 예보 중 오늘(한국 날짜) 칸으로 최저·최고를 계산한다. */
    private void showTodayRange(CurrentWeatherResponse current, ForecastResponse forecast) {
        List<ForecastResponse.Item> items = forecast.list;
        long[] times = new long[items.size()];
        double[] temps = new double[items.size()];
        int count = 0;
        for (ForecastResponse.Item item : items) {
            if (item != null && item.main != null) {
                times[count] = item.dt;
                temps[count] = item.main.temp;
                count++;
            }
        }
        // null 칸을 건너뛰었을 수 있으므로 실제 개수만큼만 넘긴다.
        long[] validTimes = Arrays.copyOf(times, count);
        double[] validTemps = Arrays.copyOf(temps, count);

        LocalDate today = LocalDate.now(DailyTemperature.SEOUL);
        DailyTemperature.Range range =
                DailyTemperature.todayRange(current.main.temp, validTimes, validTemps, today);
        binding.minMaxText.setText(getString(R.string.home_min_max, round(range.min), round(range.max)));
    }

    /** 미세먼지: PM10·PM2.5 각각의 한국 등급을 구하고, 더 나쁜 쪽을 크게 보여준다. */
    private void showAir(AirPollutionResponse air) {
        AirPollutionResponse.Item item = air != null ? air.firstItem() : null;
        if (item == null || item.components == null) {
            binding.airGradeText.setText(R.string.home_air_unknown);
            binding.airGradeText.setTextColor(binding.airDetailText.getCurrentTextColor());
            binding.airDetailText.setText("");
            return;
        }
        double pm10 = item.components.pm10;
        double pm25 = item.components.pm25;
        AirQuality.Grade grade = AirQuality.overall(pm10, pm25);

        binding.airGradeText.setText(grade.label);
        binding.airGradeText.setTextColor(ContextCompat.getColor(requireContext(), colorOf(grade)));
        binding.airDetailText.setText(getString(R.string.home_air_detail,
                round(pm10), AirQuality.gradePm10(pm10).label,
                round(pm25), AirQuality.gradePm25(pm25).label));
    }

    private int colorOf(AirQuality.Grade grade) {
        switch (grade) {
            case GOOD: return R.color.air_good;
            case NORMAL: return R.color.air_normal;
            case BAD: return R.color.air_bad;
            default: return R.color.air_very_bad;
        }
    }

    /** 소수 → 반올림 정수 (화면에는 14.6° 대신 15°로 보여준다). */
    private static int round(double value) {
        return (int) Math.round(value);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
