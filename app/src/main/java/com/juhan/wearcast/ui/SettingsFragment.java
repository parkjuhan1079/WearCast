package com.juhan.wearcast.ui;

import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.juhan.wearcast.BuildConfig;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.DemoMode;
import com.juhan.wearcast.data.DemoWeather;
import com.juhan.wearcast.databinding.FragmentSettingsBinding;
import com.juhan.wearcast.util.Clock;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 설정 탭 (10단계).
 * - 기본 활동 시간 (TimePickerDialog → AppSettings에 저장)
 * - 맨 아래 앱 버전: 5번 연속으로 누르면 시연 모드를 켠다 (숨김 기능)
 * - 시연 모드가 켜져 있으면: 날씨 직접 입력 / 날짜 하루 넘기기 / 샘플 착용 기록 / 시연 모드 끄기
 * 실제 일은 data/DemoMode가 하고, 이 화면은 입력과 표시만 한다.
 */
public class SettingsFragment extends Fragment {

    /** 버전 글자를 이만큼 누르면 시연 모드 */
    private static final int TAPS_TO_DEMO = 5;
    /** 이 시간(ms) 안에 이어서 눌러야 "연속"으로 센다 */
    private static final long TAP_GAP_MILLIS = 1500;

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.startButton 처럼 바로 쓸 수 있다.
    private FragmentSettingsBinding binding;
    private AppSettings settings;
    private DemoMode demoMode;

    private int tapCount = 0;
    private long lastTapMillis = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        settings = new AppSettings(requireContext());
        demoMode = DemoMode.getInstance(requireContext());

        // ───── 기본 활동 시간 ─────
        showTimes();
        binding.startButton.setOnClickListener(v -> pickTime(true));
        binding.endButton.setOnClickListener(v -> pickTime(false));

        // ───── 버전 (5번 누르면 시연 모드) ─────
        binding.versionText.setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));
        binding.versionText.setOnClickListener(v -> onVersionTapped());

        // ───── 시연 모드 도구 ─────
        fillDemoInput(demoMode.getInput());
        binding.demoApplyButton.setOnClickListener(v -> applyDemoWeather());
        binding.demoNextDayButton.setOnClickListener(v -> {
            demoMode.nextDay();
            Toast.makeText(requireContext(), getString(R.string.demo_moved,
                    Clock.today().format(DATE_FORMAT)), Toast.LENGTH_SHORT).show();
        });
        binding.demoSampleButton.setOnClickListener(v -> demoMode.makeSampleRecords(count -> {
            if (binding == null) {
                return; // 만드는 사이에 화면이 닫혔다
            }
            Toast.makeText(requireContext(), count > 0
                    ? getString(R.string.demo_sample_done, count)
                    : getString(R.string.demo_sample_none), Toast.LENGTH_LONG).show();
        }));
        binding.demoStopButton.setOnClickListener(v -> confirmStop());

        // 시연 모드가 켜지거나 날짜가 바뀌면 도구 카드와 날짜 글자를 다시 그린다
        demoMode.getState().observe(getViewLifecycleOwner(), state -> {
            binding.demoCard.setVisibility(state.enabled ? View.VISIBLE : View.GONE);
            binding.demoNextDayButton.setText(getString(R.string.demo_next_day,
                    state.date.format(DATE_FORMAT)));
        });
    }

    // ═════════════════════════════ 기본 활동 시간 ═════════════════════════════

    private void showTimes() {
        LocalTime start = settings.getDefaultStart();
        LocalTime end = settings.getDefaultEnd();
        binding.startButton.setText(start.toString());
        // 끝이 시작보다 이르거나 같으면 자정을 넘긴 것 → "다음 날 02:00"
        binding.endButton.setText(end.isAfter(start) ? end.toString()
                : getString(R.string.outfit_next_day, end.toString()));
    }

    /** TimePickerDialog: 시계 모양 창에서 시각을 고르면 콜백으로 시·분이 온다. */
    private void pickTime(boolean isStart) {
        LocalTime current = isStart ? settings.getDefaultStart() : settings.getDefaultEnd();
        Dialogs.show(requireContext(), new TimePickerDialog(requireContext(), (picker, hour, minute) -> {
            LocalTime picked = LocalTime.of(hour, minute);
            LocalTime start = isStart ? picked : settings.getDefaultStart();
            LocalTime end = isStart ? settings.getDefaultEnd() : picked;
            settings.setDefaultActivityTime(start, end);
            showTimes();
            Toast.makeText(requireContext(), getString(R.string.settings_time_saved,
                    start.toString(), end.toString()), Toast.LENGTH_SHORT).show();
        }, current.getHour(), current.getMinute(), true));
    }

    // ═════════════════════════════ 시연 모드 켜기·끄기 ═════════════════════════════

    /** 버전 글자를 1.5초 안에 이어서 5번 누르면 시연 모드를 켤지 묻는다 */
    private void onVersionTapped() {
        long now = System.currentTimeMillis(); // 누른 간격은 실제 시간으로 잰다
        tapCount = now - lastTapMillis <= TAP_GAP_MILLIS ? tapCount + 1 : 1;
        lastTapMillis = now;
        if (demoMode.isEnabled()) {
            if (tapCount == TAPS_TO_DEMO) {
                Toast.makeText(requireContext(), R.string.demo_already_on, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (tapCount >= TAPS_TO_DEMO) {
            tapCount = 0;
            confirmStart();
        } else if (tapCount >= 2) {
            Toast.makeText(requireContext(), getString(R.string.demo_tap_more,
                    TAPS_TO_DEMO - tapCount), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmStart() {
        Dialogs.show(requireContext(), new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.demo_start_title)
                .setMessage(R.string.demo_start_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.demo_start, (d, w) -> demoMode.start(error -> {
                    Context context = getContext();
                    if (context == null) {
                        return; // 스냅샷을 찍는 사이에 화면이 닫혔다
                    }
                    Toast.makeText(context, error == null ? context.getString(R.string.demo_started)
                            : context.getString(R.string.demo_failed, error), Toast.LENGTH_LONG).show();
                }))
                .create());
    }

    private void confirmStop() {
        Dialogs.show(requireContext(), new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.demo_stop_title)
                .setMessage(R.string.demo_stop_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.demo_stop_confirm, (d, w) -> {
                    // 되돌리는 사이에 화면을 돌리면 이 Fragment는 사라지므로, 앱 전체의 Context를 미리 받아 둔다.
                    // (그래야 회전한 뒤에도 아래의 "처음부터 다시 열기"가 꼭 실행된다)
                    Context app = requireContext().getApplicationContext();
                    demoMode.stop(error -> {
                        Toast.makeText(app, error == null ? app.getString(R.string.demo_stopped)
                                : app.getString(R.string.demo_failed, error), Toast.LENGTH_LONG).show();
                        // DB를 닫았다가 새로 열었으므로, 예전 DB를 붙잡고 있던 화면들을 모두 닫고 처음부터 다시 연다.
                        // CLEAR_TASK: 지금 열린 화면(Activity)을 전부 닫는다 / NEW_TASK: 새로 시작한다
                        Intent intent = new Intent(app, MainActivity.class);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        app.startActivity(intent);
                    });
                })
                .create());
    }

    // ═════════════════════════════ 시연 날씨 입력 ═════════════════════════════

    private void fillDemoInput(DemoWeather.Input in) {
        binding.demoTempEdit.setText(format(in.temp));
        binding.demoFeelsEdit.setText(format(in.feelsLike));
        binding.demoPopEdit.setText(String.valueOf(in.popPercent));
        binding.demoWindEdit.setText(format(in.wind));
        binding.demoHumidityEdit.setText(String.valueOf(in.humidity));
    }

    /**
     * 입력 칸 5개를 읽어 적용한다.
     * 빈 칸·숫자가 아닌 값·범위 밖의 값(습도 150, 강수확률 −10 등)이 있으면 그 칸에 안내를 띄우고 적용하지 않는다.
     */
    private void applyDemoWeather() {
        Double temp = readNumber(binding.demoTempEdit, DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX);
        Double feels = readNumber(binding.demoFeelsEdit, DemoWeather.TEMP_MIN, DemoWeather.TEMP_MAX);
        Double pop = readNumber(binding.demoPopEdit, DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX);
        Double wind = readNumber(binding.demoWindEdit, DemoWeather.WIND_MIN, DemoWeather.WIND_MAX);
        Double humidity = readNumber(binding.demoHumidityEdit,
                DemoWeather.PERCENT_MIN, DemoWeather.PERCENT_MAX);
        if (temp == null || feels == null || pop == null || wind == null || humidity == null) {
            Toast.makeText(requireContext(), R.string.demo_invalid, Toast.LENGTH_SHORT).show();
            return; // 잘못된 칸에는 setError로 빨간 안내가 떠 있다
        }
        DemoWeather.Input input = new DemoWeather.Input(temp, feels,
                (int) Math.round(pop), wind, (int) Math.round(humidity));
        demoMode.setInput(input);
        fillDemoInput(input);
        Toast.makeText(requireContext(), R.string.demo_applied, Toast.LENGTH_SHORT).show();
    }

    /**
     * 칸의 숫자를 읽는다. 비었거나 숫자가 아니거나 min~max 밖이면 그 칸에 안내(setError)를 띄우고 null.
     * (Double: 대문자라서 "값 없음(null)"을 돌려줄 수 있다)
     */
    private Double readNumber(EditText edit, double min, double max) {
        String text = edit.getText() != null ? edit.getText().toString().trim() : "";
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException e) {
            edit.setError(getString(R.string.demo_need_number)); // 빈 칸이거나 "-"만 넣었다
            return null;
        }
        if (!DemoWeather.inRange(value, min, max)) {
            edit.setError(getString(R.string.demo_out_of_range, format(min), format(max)));
            return null;
        }
        edit.setError(null);
        return value;
    }

    /** 15.0 → "15", 2.5 → "2.5" */
    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
