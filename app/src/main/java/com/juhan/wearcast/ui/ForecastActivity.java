package com.juhan.wearcast.ui;

import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.juhan.wearcast.util.Clock;
import com.juhan.wearcast.data.WeatherData;
import com.juhan.wearcast.data.WeatherRepository;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.databinding.ActivityForecastBinding;
import com.juhan.wearcast.domain.WeatherAnalyzer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 시간별 날씨 화면 (기능 2번).
 * 홈에서 받아 둔 Forecast 응답을 다시 써서(새로 호출하지 않음) 3시간 간격 24시간 = 8칸을 보여준다.
 * 홈 화면의 현재 날씨 카드를 누르면 열린다.
 */
public class ForecastActivity extends AppCompatActivity {

    /** 3시간 × 8칸 = 24시간 */
    private static final int SLOT_COUNT = 8;

    private ActivityForecastBinding binding;
    private final ForecastAdapter adapter = new ForecastAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityForecastBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // 상태 표시줄·내비게이션 바에 내용이 가려지지 않게 여백을 준다.
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        // 툴바의 뒤로 화살표 → 이 화면을 닫고 홈으로 돌아간다.
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        // LayoutManager: 칸을 위에서 아래로 한 줄씩 놓는다.
        binding.forecastList.setLayoutManager(new LinearLayoutManager(this));
        binding.forecastList.setAdapter(adapter);

        // 홈과 같은 WeatherRepository(싱글톤)의 LiveData를 관찰한다.
        // 홈에서 새로고침해서 값이 바뀌면 이 화면도 자동으로 바뀐다.
        WeatherRepository.getInstance().getWeatherData().observe(this, this::showForecast);
    }

    private void showForecast(WeatherData data) {
        List<ForecastResponse.Item> slots = new ArrayList<>();
        LocalDateTime now = Clock.now(); // 시연 모드면 날짜 오프셋이 들어간 시각

        if (data != null && data.forecast != null && data.forecast.list != null) {
            for (ForecastResponse.Item item : data.forecast.list) {
                if (slots.size() >= SLOT_COUNT) {
                    break;
                }
                // 값이 빠진 칸, 이미 지난 칸은 건너뛴다.
                if (item == null || item.main == null
                        || WeatherAnalyzer.toSeoulTime(item.dt).isBefore(now)) {
                    continue;
                }
                slots.add(item);
            }
        }

        // 앱이 오래 백그라운드에 있다가 이 화면부터 다시 열리면 데이터가 없을 수 있다.
        boolean empty = slots.isEmpty();
        binding.emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.noteText.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(slots, now.toLocalDate());
    }
}
