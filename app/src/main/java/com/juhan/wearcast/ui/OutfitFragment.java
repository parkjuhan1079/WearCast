package com.juhan.wearcast.ui;

import android.app.TimePickerDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.juhan.wearcast.R;
import com.juhan.wearcast.databinding.FragmentOutfitBinding;
import com.juhan.wearcast.databinding.ItemOutfitRowBinding;
import com.juhan.wearcast.domain.BottomGrade;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.Garment;
import com.juhan.wearcast.domain.OutfitRecommender;
import com.juhan.wearcast.domain.WeatherAnalyzer;
import com.juhan.wearcast.domain.WeatherWarning;

import java.time.LocalTime;
import java.util.List;

/**
 * 오늘 탭 2페이지: 오늘의 코디 (기능 3번).
 * 활동 시간·상황을 입력하면 그 시간의 날씨로 내 옷장 안에서 코디를 추천한다.
 * 계산은 OutfitViewModel → domain/OutfitRecommender가 하고, 이 화면은 표시와 입력만 한다.
 */
public class OutfitFragment extends Fragment {

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.startButton 처럼 바로 쓸 수 있다.
    private FragmentOutfitBinding binding;
    private OutfitViewModel viewModel;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(OutfitViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentOutfitBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.startButton.setOnClickListener(v -> pickTime(true));
        binding.endButton.setOnClickListener(v -> pickTime(false));

        // 체크 상태를 ViewModel에 넘기면 추천이 다시 계산된다.
        binding.indoorCheck.setChecked(viewModel.isIndoor());
        binding.sweatyCheck.setChecked(viewModel.isSweaty());
        binding.smellyCheck.setChecked(viewModel.isSmelly());
        binding.indoorCheck.setOnCheckedChangeListener((b, checked) -> viewModel.setIndoor(checked));
        binding.sweatyCheck.setOnCheckedChangeListener((b, checked) -> viewModel.setSweaty(checked));
        binding.smellyCheck.setOnCheckedChangeListener((b, checked) -> viewModel.setSmelly(checked));

        // 시작이 바뀌어도 "다음 날" 표시가 달라질 수 있으므로 둘 다 showTimes()로 다시 그린다.
        viewModel.getStart().observe(getViewLifecycleOwner(), time -> showTimes());
        viewModel.getEnd().observe(getViewLifecycleOwner(), time -> showTimes());
        viewModel.getDisplay().observe(getViewLifecycleOwner(), this::show);
    }

    /**
     * 활동 시간 버튼 글자. 끝 시각이 시작보다 이르거나 같으면 자정을 넘긴 것이므로
     * 끝 시각 옆에 "다음 날"을 붙인다. 예) 22:00 ~ 02:00 (다음 날)
     */
    private void showTimes() {
        LocalTime from = viewModel.getStart().getValue();
        LocalTime to = viewModel.getEnd().getValue();
        if (from == null || to == null) {
            return;
        }
        binding.startButton.setText(from.toString());
        if (to.isAfter(from)) {
            binding.endButton.setText(to.toString());
        } else {
            binding.endButton.setText(getString(R.string.outfit_next_day, to.toString()));
        }
    }

    /** TimePickerDialog: 시계 모양 창에서 시각을 고르면 콜백으로 시·분이 온다. */
    private void pickTime(boolean isStart) {
        LocalTime current = isStart ? viewModel.getStart().getValue() : viewModel.getEnd().getValue();
        if (current == null) {
            return;
        }
        new TimePickerDialog(requireContext(), (picker, hour, minute) -> {
            LocalTime picked = LocalTime.of(hour, minute);
            if (isStart) {
                viewModel.setStart(picked);
            } else {
                viewModel.setEnd(picked);
            }
        }, current.getHour(), current.getMinute(), true).show();
    }

    // ═════════════════════════════ 결과 표시 ═════════════════════════════

    private void show(OutfitViewModel.Display display) {
        binding.outfitRows.removeAllViews();
        showWarnings(display.warnings);

        if (display.state != OutfitViewModel.State.READY) {
            binding.weatherText.setVisibility(View.GONE);
            binding.targetText.setVisibility(View.GONE);
            binding.totalText.setVisibility(View.GONE);
            binding.notesText.setVisibility(View.GONE);
            binding.statusText.setVisibility(View.VISIBLE);
            binding.statusText.setText(display.state == OutfitViewModel.State.ENDED
                    ? R.string.outfit_ended : R.string.outfit_loading);
            return;
        }

        OutfitRecommender.Result result = display.result;
        WeatherAnalyzer.Summary s = display.summary;
        binding.statusText.setVisibility(View.GONE);
        binding.weatherText.setVisibility(View.VISIBLE);
        binding.targetText.setVisibility(View.VISIBLE);

        long range = Math.round(s.maxTemp) - Math.round(s.minTemp);
        binding.weatherText.setText(getString(R.string.outfit_weather,
                Math.round(s.minFeels), Math.round(s.maxFeels), range));
        OutfitRecommender.Targets t = result.targets;
        binding.targetText.setText(getString(R.string.outfit_targets,
                t.total, t.inner, Math.max(0, t.outer)));

        OutfitRecommender.Outfit best = result.best();
        if (best != null) {
            addRow(R.string.slot_outer, best.outer, warmthText(best.outer));
            addRow(R.string.slot_mid, best.mid, warmthText(best.mid));
            addRow(R.string.slot_top, best.top, warmthText(best.top));
            addRow(R.string.slot_under, best.under, best.under == null ? "" : getString(
                    R.string.outfit_warmth_plus, OutfitRecommender.underWarmthOf(best.under)));
            // 하의는 보온 지수 대신 등급과 적정 체감 범위: "사계절 6° ~ 25°"
            addRow(R.string.slot_bottom, best.bottom, getString(R.string.outfit_bottom_range,
                    BottomGrade.shortName(best.bottom.bottomGrade),
                    BottomGrade.rangeText(best.bottom.bottomGrade)));
            if (best.bottomUnder != null) {
                addBottomThermalRow();
            }
            binding.totalText.setVisibility(View.VISIBLE);
            binding.totalText.setText(getString(R.string.outfit_total,
                    best.innerWarmth, best.totalWarmth));
        } else {
            binding.totalText.setVisibility(View.GONE);
        }
        if (result.carry != null) {
            addRow(R.string.slot_carry, result.carry, warmthText(result.carry));
        }

        // 안내 문구: 한 줄에 하나씩 "• "
        StringBuilder notes = new StringBuilder();
        for (String note : result.notes) {
            if (notes.length() > 0) notes.append('\n');
            notes.append("• ").append(note);
        }
        binding.notesText.setVisibility(notes.length() > 0 ? View.VISIBLE : View.GONE);
        binding.notesText.setText(notes);
    }

    /**
     * 추천 코디 한 칸. 아우터·중간 레이어·받쳐 입기가 없으면 "없음"으로 보여서,
     * 왜 그 칸이 비었는지(따뜻해서 필요 없음) 알 수 있게 한다.
     */
    /** "보온 3" (칸이 비었으면 빈 글자) */
    private String warmthText(Garment garment) {
        return garment == null ? "" : getString(R.string.outfit_warmth, garment.warmth);
    }

    /**
     * 바지 줄 아래 "+ 하의 발열 내의" 한 줄. 겉으로 안 보이므로 색 동그라미는 숨긴다.
     */
    private void addBottomThermalRow() {
        ItemOutfitRowBinding row = ItemOutfitRowBinding.inflate(
                getLayoutInflater(), binding.outfitRows, true);
        row.slotText.setText("");
        row.swatch.setVisibility(View.INVISIBLE);
        row.nameText.setText(R.string.outfit_bottom_thermal);
        row.warmthText.setText(R.string.outfit_bottom_thermal_shift);
    }

    private void addRow(int slotRes, Garment garment, String rightText) {
        ItemOutfitRowBinding row = ItemOutfitRowBinding.inflate(
                getLayoutInflater(), binding.outfitRows, true);
        row.slotText.setText(slotRes);
        ClothingCatalog catalog = viewModel.getCatalog().getValue();
        if (garment == null || catalog == null) {
            row.nameText.setText(R.string.outfit_none);
            row.nameText.setAlpha(0.5f);
            row.swatch.setVisibility(View.INVISIBLE);
            row.warmthText.setText("");
            return;
        }
        row.nameText.setText(catalog.displayName(garment.subType.id, garment.color, garment.warmthAdj));
        row.swatch.setBackground(OnboardingClosetAdapter.makeSwatch(requireContext(),
                catalog.color(garment.color)));
        row.warmthText.setText(rightText);
    }

    private void showWarnings(List<WeatherWarning> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            binding.warningCard.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (WeatherWarning w : warnings) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(w.message);
        }
        binding.warningText.setText(sb);
        binding.warningCard.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
