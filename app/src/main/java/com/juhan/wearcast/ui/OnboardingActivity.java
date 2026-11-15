package com.juhan.wearcast.ui;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.juhan.wearcast.R;
import com.juhan.wearcast.databinding.ActivityOnboardingBinding;
import com.juhan.wearcast.domain.ClosetSetupRule;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.util.LocationHelper;

import java.time.LocalTime;

/**
 * 첫 실행 세팅 (PLAN 3.1절 0번): 1) 위치 권한 → 2) 기본 활동 시간 → 3) 기본 옷장 확인.
 * 세 단계를 한 화면에 두고 지금 단계의 영역만 보이게 바꾼다.
 * 상의 2벌·하의 1벌 이상이고 체크한 옷의 색을 모두 골라야 "완료"를 누를 수 있다.
 */
public class OnboardingActivity extends AppCompatActivity implements OnboardingClosetAdapter.Listener {

    private ActivityOnboardingBinding binding;
    private OnboardingViewModel viewModel;
    private OnboardingClosetAdapter adapter;
    private ClothingCatalog catalog;

    /** 권한 요청 창의 결과를 받는 콜백. 허용이든 거부든 다음 단계로 넘어간다. */
    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            result -> {
                LocationHelper.markPermissionAsked(); // 홈에서 또 묻지 않게
                showPermissionState();
                viewModel.setStep(OnboardingViewModel.STEP_TIME);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityOnboardingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // 상태 표시줄·내비게이션 바에 내용이 가려지지 않게 여백을 준다.
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            int side = getResources().getDimensionPixelSize(R.dimen.screen_padding); // 다른 화면과 같은 가장자리 여백
            v.setPadding(bars.left + side, bars.top + side, bars.right + side, bars.bottom);
            return insets;
        });

        viewModel = new ViewModelProvider(this).get(OnboardingViewModel.class);

        // 1단계 버튼
        binding.allowButton.setOnClickListener(v -> {
            if (hasLocationPermission()) {
                viewModel.setStep(OnboardingViewModel.STEP_TIME);
            } else {
                permissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION});
            }
        });
        binding.skipPermissionButton.setOnClickListener(v ->
                viewModel.setStep(OnboardingViewModel.STEP_TIME));

        // 2단계 버튼
        binding.startButton.setOnClickListener(v -> pickTime(true));
        binding.endButton.setOnClickListener(v -> pickTime(false));
        binding.timeNextButton.setOnClickListener(v ->
                viewModel.setStep(OnboardingViewModel.STEP_CLOSET));

        // 3단계
        binding.closetList.setLayoutManager(new LinearLayoutManager(this));
        binding.addButton.setOnClickListener(v -> pickCategoryToAdd());
        binding.finishButton.setOnClickListener(v -> {
            binding.finishButton.setEnabled(false); // 두 번 눌러 두 번 저장되지 않게
            viewModel.finish();
        });

        // observe: 값이 바뀔 때마다 화면을 다시 그린다.
        viewModel.getStep().observe(this, this::showStep);
        viewModel.getCatalog().observe(this, loaded -> {
            if (loaded == null) {
                return;
            }
            catalog = loaded;
            adapter = new OnboardingClosetAdapter(viewModel.getRows(), catalog, this);
            binding.closetList.setAdapter(adapter);
            updateSummary();
        });
        viewModel.getSaved().observe(this, done -> {
            if (Boolean.TRUE.equals(done)) {
                startActivity(new Intent(this, MainActivity.class));
                finish(); // 뒤로 가기로 세팅 화면에 돌아오지 않게 닫는다
            }
        });

        // 뒤로 가기: 2·3단계에서는 앞 단계로, 1단계에서는 앱 종료
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Integer step = viewModel.getStep().getValue();
                if (step != null && step > OnboardingViewModel.STEP_PERMISSION) {
                    viewModel.setStep(step - 1);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        showPermissionState();
        showTimes();
    }

    // ─────────────────────────── 단계 전환 ───────────────────────────

    private void showStep(int step) {
        binding.permissionLayout.setVisibility(step == OnboardingViewModel.STEP_PERMISSION ? View.VISIBLE : View.GONE);
        binding.timeLayout.setVisibility(step == OnboardingViewModel.STEP_TIME ? View.VISIBLE : View.GONE);
        binding.closetLayout.setVisibility(step == OnboardingViewModel.STEP_CLOSET ? View.VISIBLE : View.GONE);

        binding.stepText.setText(getString(R.string.onboarding_step, step, 3));
        if (step == OnboardingViewModel.STEP_PERMISSION) {
            binding.titleText.setText(R.string.onboarding_permission_title);
            binding.descriptionText.setText(R.string.onboarding_permission_desc);
        } else if (step == OnboardingViewModel.STEP_TIME) {
            binding.titleText.setText(R.string.onboarding_time_title);
            binding.descriptionText.setText(R.string.onboarding_time_desc);
        } else {
            binding.titleText.setText(R.string.onboarding_closet_title);
            binding.descriptionText.setText(R.string.onboarding_closet_desc);
        }
    }

    // ─────────────────────────── 1단계: 위치 권한 ───────────────────────────

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermissionState() {
        boolean granted = hasLocationPermission();
        binding.permissionStateText.setText(granted
                ? R.string.onboarding_permission_granted : R.string.onboarding_permission_not_yet);
        binding.allowButton.setText(granted ? R.string.onboarding_next : R.string.onboarding_allow);
        binding.skipPermissionButton.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    // ─────────────────────────── 2단계: 활동 시간 ───────────────────────────

    private void showTimes() {
        binding.startButton.setText(viewModel.getStartTime().toString());
        binding.endButton.setText(viewModel.getEndTime().toString());
        boolean overnight = !viewModel.getEndTime().isAfter(viewModel.getStartTime());
        binding.timeHintText.setText(overnight
                ? R.string.onboarding_time_overnight : R.string.onboarding_time_hint);
    }

    /** TimePickerDialog: 시계 모양 창에서 시각을 고르면 콜백으로 시·분이 온다. */
    private void pickTime(boolean isStart) {
        LocalTime current = isStart ? viewModel.getStartTime() : viewModel.getEndTime();
        Dialogs.show(this, new TimePickerDialog(this, (view, hour, minute) -> {
            LocalTime picked = LocalTime.of(hour, minute);
            if (isStart) {
                viewModel.setStartTime(picked);
            } else {
                viewModel.setEndTime(picked);
            }
            showTimes();
        }, current.getHour(), current.getMinute(), true));
    }

    // ─────────────────────────── 3단계: 기본 옷장 ───────────────────────────

    /** 체크된 옷으로 상의·하의 수를 세서 안내 문구와 완료 버튼을 바꾼다. */
    private void updateSummary() {
        OnboardingViewModel.Summary s = viewModel.summarize();
        String text = getString(R.string.onboarding_summary, s.tops, s.bottoms);
        if (!ClosetSetupRule.isEnough(s.tops, s.bottoms)) {
            text += "\n" + getString(R.string.onboarding_need_more,
                    ClosetSetupRule.MIN_TOPS, ClosetSetupRule.MIN_BOTTOMS);
        } else if (s.missingColor > 0) {
            text += "\n" + getString(R.string.onboarding_missing_color, s.missingColor);
        }
        binding.summaryText.setText(text);
        binding.finishButton.setEnabled(s.canFinish());
    }

    @Override
    public void onChanged() {
        updateSummary();
    }

    @Override
    public void onPickColor(int position) {
        pickColor(position, null);
    }

    /** 색 고르기. then이 있으면 색을 고른 뒤에 이어서 실행한다 ("다른 옷 추가"의 두께 고르기). */
    private void pickColor(int position, Runnable then) {
        if (position < 0 || catalog == null) {
            return;
        }
        ClosetDraft row = viewModel.getRows().get(position);
        ClothingCatalog.SubType subType = catalog.subType(row.subTypeId);
        if (subType == null) {
            return; // 표에 없는 종류
        }
        ClothingCatalog.Material material = subType.material(row.materialId);
        // 색 고르기 창은 옷 등록 화면과 같은 것을 쓴다 (ClothingPickers)
        ClothingPickers.pickColor(this, catalog, subType, material, color -> {
            row.colorId = color.id;
            row.checked = true;
            adapter.notifyItemChanged(position);
            updateSummary();
            if (then != null) {
                then.run();
            }
        }, null);
    }

    /** 두께 고르기 (얇음 / 보통 / 두꺼움). 옷 등록 화면과 같은 창. */
    private void pickThickness(int position) {
        if (catalog == null || position >= viewModel.getRows().size()) {
            return;
        }
        ClosetDraft row = viewModel.getRows().get(position);
        ClothingCatalog.SubType subType = catalog.subType(row.subTypeId);
        if (subType == null || !ClothingCatalog.usesThickness(subType)) {
            return; // 신발·액세서리·하의 발열 내의는 두께 없음
        }
        ClothingPickers.pickThickness(this, subType, adj -> {
            row.warmthAdj = adj;
            adapter.notifyItemChanged(position);
        }, null);
    }

    @Override
    public void onPickMaterial(int position) {
        if (position < 0 || catalog == null) {
            return;
        }
        ClosetDraft row = viewModel.getRows().get(position);
        ClothingCatalog.SubType subType = catalog.subType(row.subTypeId);
        if (subType == null) {
            return; // 표에 없는 종류
        }
        ClothingPickers.pickMaterial(this, catalog, subType, picked -> {
            row.materialId = picked.id;
            // 예) 데님 자켓 → 울 자켓으로 바꾸면 "연청"은 고를 수 없는 색이 되므로 다시 고르게 한다.
            if (row.colorId != null && !catalog.isColorAllowed(picked, row.colorId)) {
                row.colorId = null;
            }
            adapter.notifyItemChanged(position);
            updateSummary();
        });
    }

    /**
     * "+ 다른 옷 추가": 대분류 → 세부 종류 → 색 → 두께 창을 차례로 연다.
     * 옷장 탭의 + 버튼(ItemEditActivity)도 같은 순서·같은 창(ClothingPickers)을 쓴다.
     */
    private void pickCategoryToAdd() {
        if (catalog == null) {
            return;
        }
        ClothingPickers.pickCategory(this, catalog, categoryId ->
                ClothingPickers.pickSubType(this, catalog, categoryId, subType -> {
                    int position = viewModel.addRow(subType);
                    adapter.notifyItemInserted(position);
                    binding.closetList.scrollToPosition(position);
                    updateSummary();
                    if (subType.defaultColor != null) {
                        return; // 색이 이미 정해진 옷(하의 발열 내의)은 색·두께 창 없이 끝
                    }
                    pickColor(position, () -> pickThickness(position));
                }, null), null);
    }
}
