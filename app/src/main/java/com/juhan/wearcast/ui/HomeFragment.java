package com.juhan.wearcast.ui;

import android.content.Intent;
import android.os.Bundle;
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
import com.google.android.material.chip.Chip;
import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.databinding.FragmentHomeBinding;
import com.juhan.wearcast.domain.AirQuality;
import com.juhan.wearcast.domain.DailyTemperature;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherWarning;
import com.juhan.wearcast.util.LocationHelper;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 오늘 탭 1페이지: 홈.
 * 동네 이름, 날씨 경고 배지, 현재 날씨, 오늘 최저·최고·비 시작, 미세먼지를 보여준다.
 * 현재 날씨 카드를 누르면 시간별 날씨(ForecastActivity)가 열린다.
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
        viewModel.getAnalysis().observe(getViewLifecycleOwner(), this::showAnalysis);

        // 현재 날씨 카드를 누르면 시간별 날씨 화면을 연다.
        binding.currentCard.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ForecastActivity.class)));

        // 화면이 열릴 때 불러오기 (같은 위치를 10분 안에 다시 열면 저장해 둔 값을 쓴다)
        loadWeather(false);
    }

    /**
     * 위치를 정한 다음, 그 위치의 날씨를 불러온다.
     * 위치는 매번 새로 요청하고, force=true(당겨서 새로고침·재시도)면 10분 캐시도 무시한다.
     */
    private void loadWeather(boolean force) {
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
        showAir(data.air);
        // 최저·최고와 경고는 getAnalysis()를 관찰해서 따로 보여준다 (showAnalysis).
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

    /** 분석 결과(하루 최저·최고, 비 시작, 경고)를 화면에 보여준다. */
    private void showAnalysis(HomeViewModel.Analysis analysis) {
        if (analysis == null) {
            return;
        }
        showTodayRange(analysis);
        showWarnings(analysis.warnings);
        showYesterday(analysis.yesterdayDiff);
    }

    /** "어제보다 4° 추워요" (파란색) / "어제보다 3° 더워요" (주황색). null이면 숨긴다. */
    private void showYesterday(Integer diff) {
        if (diff == null) {
            binding.yesterdayText.setVisibility(View.GONE);
            return;
        }
        if (diff < 0) {
            binding.yesterdayText.setText(getString(R.string.home_yesterday_colder, -diff));
            binding.yesterdayText.setTextColor(ContextCompat.getColor(requireContext(), R.color.colder_text));
        } else {
            binding.yesterdayText.setText(getString(R.string.home_yesterday_warmer, diff));
            binding.yesterdayText.setTextColor(ContextCompat.getColor(requireContext(), R.color.warmer_text));
        }
        binding.yesterdayText.setVisibility(View.VISIBLE);
    }

    /**
     * 오늘 최저·최고. 아침·낮 기록이 모자라면(예: 저녁에 처음 열었을 때)
     * "남은 시간 최저/최고"로 표시해서 지나간 낮 최고기온이 빠졌다는 것을 알린다.
     */
    private void showTodayRange(HomeViewModel.Analysis analysis) {
        DailyTemperature.Result day = analysis.dayTemp;
        int min = round(day.min);
        int max = round(day.max);
        if (day.wholeDay) {
            binding.minMaxText.setText(getString(R.string.home_min_max, min, max));
        } else {
            binding.minMaxText.setText(getString(R.string.home_min_max_rest, min, max));
        }

        // 아래 줄: 일교차 · 비 시작 시각
        String rain;
        WeatherAnalyzer.Summary today = analysis.today;
        if (today != null && today.rainStart != null) {
            int percent = (int) Math.round(today.maxPop * 100);
            if (today.rainStart.getMinute() != 0) {
                rain = getString(R.string.home_rain_now, percent); // 첫 칸(현재 날씨)부터 비
            } else {
                rain = getString(R.string.home_rain_start, today.rainStart.getHour(), percent);
            }
        } else {
            rain = getString(R.string.home_rain_none);
        }
        int rangeText = day.wholeDay ? R.string.home_day_range : R.string.home_day_range_rest;
        binding.dayDetailText.setText(getString(rangeText, max - min) + " · " + rain);
    }

    /** 경고 배지: 경고마다 Chip을 하나씩 만들고, 그 아래에 안내 문장을 줄마다 쓴다. */
    private void showWarnings(List<WeatherWarning> warnings) {
        binding.warningChips.removeAllViews();
        if (warnings.isEmpty()) {
            binding.warningCard.setVisibility(View.GONE);
            return;
        }
        StringBuilder messages = new StringBuilder();
        for (WeatherWarning warning : warnings) {
            Chip chip = new Chip(requireContext());
            chip.setText(warning.badge);
            chip.setClickable(false);   // 눌러도 아무 일 없는 표시용 배지
            chip.setCheckable(false);
            chip.setChipIconResource(R.drawable.ic_warning);
            binding.warningChips.addView(chip);

            if (messages.length() > 0) messages.append('\n');
            messages.append("• ").append(warning.message);
        }
        binding.warningText.setText(messages);
        binding.warningCard.setVisibility(View.VISIBLE);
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
