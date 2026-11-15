package com.juhan.wearcast.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.DemoMode;
import com.juhan.wearcast.databinding.ActivityMainBinding;
import com.juhan.wearcast.util.DayWatcher;

/**
 * 앱의 첫 화면. 하단 메뉴(오늘·옷장·세탁·설정)를 누르면 위쪽 영역의 Fragment를 바꿔 끼운다.
 */
public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 첫 실행 세팅을 아직 안 마쳤으면 세팅 화면을 열고 이 화면은 닫는다.
        if (!new AppSettings(this).isOnboardingDone()) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // 화면 위쪽 상태 표시줄에 내용이 가려지지 않게 여백을 준다.
        // (아래쪽 여백은 BottomNavigationView가 스스로 처리한다)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            return insets;
        });

        // 하단 메뉴를 눌렀을 때 실행되는 코드 (리스너 = 이벤트가 생기면 불리는 콜백)
        binding.bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_today) {
                showFragment(new TodayFragment());
            } else if (id == R.id.nav_closet) {
                showFragment(new ClosetFragment());
            } else if (id == R.id.nav_laundry) {
                showFragment(new LaundryFragment());
            } else if (id == R.id.nav_settings) {
                showFragment(new SettingsFragment());
            }
            return true; // true: 선택된 메뉴로 표시를 바꾼다
        });

        // 10단계: 시연 모드면 맨 위에 "시연 모드 · 11월 16일 (월)" (날짜를 넘기면 자동으로 바뀐다)
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
        DemoMode.getInstance(this).getState().observe(this, state -> {
            binding.demoBanner.setVisibility(state.enabled ? View.VISIBLE : View.GONE);
            binding.demoBanner.setText(getString(R.string.demo_banner, state.date.format(dateFormat)));
        });

        // 처음 실행할 때만 "오늘" 탭을 보여준다.
        // 화면 회전 등으로 다시 만들어질 때는 시스템이 이전 Fragment를 복원하므로 새로 넣지 않는다.
        if (savedInstanceState == null) {
            showFragment(new TodayFragment());
        }
    }

    // ─────────────────────────── 11단계: 날짜 바뀜 확인 ───────────────────────────

    /** 자정 타이머를 돌리는 Handler (메인 스레드에서 실행) */
    private final Handler midnightHandler = new Handler(Looper.getMainLooper());

    /** 자정이 되면: 새 날짜를 알리고(DayWatcher) 다음 자정 타이머를 다시 건다 */
    private final Runnable midnightTask = new Runnable() {
        @Override
        public void run() {
            DayWatcher.check();
            scheduleMidnight();
        }
    };

    private void scheduleMidnight() {
        midnightHandler.removeCallbacks(midnightTask);
        // 자정 1초 뒤에 확인한다 (딱 자정이면 아직 어제로 계산될 수 있어서)
        midnightHandler.postDelayed(midnightTask, DayWatcher.millisUntilMidnight() + 1000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding == null) {
            return; // 세팅 화면으로 넘어가는 중
        }
        // 다음 날 다시 열었으면 여기서 새 날짜를 알린다 → 화면들이 새 날짜로 다시 계산
        DayWatcher.check();
        // 화면이 보이는 동안 자정이 지나면 타이머가 알린다
        scheduleMidnight();
    }

    @Override
    protected void onPause() {
        super.onPause();
        midnightHandler.removeCallbacks(midnightTask); // 안 보일 때는 타이머를 끈다 (다시 보이면 onResume에서 확인)
    }

    // fragmentContainer 자리에 있던 Fragment를 새 Fragment로 교체한다.
    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
