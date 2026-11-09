package com.juhan.wearcast.ui;

import android.app.TimePickerDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 오늘 탭 2페이지: 오늘의 코디 (기능 3번).
 * 활동 시간·상황을 입력하면 그 시간의 날씨로 내 옷장 안에서 코디를 추천한다.
 * 1~3순위, "다시 추천", 옷을 눌러 바꾸기, "이걸로 입을게"(확정) / "다시 고르기"(확정 취소).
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

        // 순위 버튼: 클릭 리스너는 사용자가 누를 때만 불린다 (코드에서 check()로 바꿀 때는 안 불림).
        // 이미 눌린 순위를 다시 눌러도 불리므로, 옷을 바꾼 코디에서 원래 추천으로 돌아갈 수 있다.
        binding.rank1.setOnClickListener(v -> viewModel.selectRank(0));
        binding.rank2.setOnClickListener(v -> viewModel.selectRank(1));
        binding.rank3.setOnClickListener(v -> viewModel.selectRank(2));
        binding.rerollButton.setOnClickListener(v -> viewModel.reroll());
        binding.confirmButton.setOnClickListener(v -> {
            viewModel.confirm();
            Toast.makeText(requireContext(), R.string.outfit_confirmed_toast, Toast.LENGTH_SHORT).show();
        });
        binding.unconfirmButton.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.outfit_unconfirm_title)
                .setMessage(R.string.outfit_unconfirm_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.outfit_unconfirm, (dialog, which) -> viewModel.unconfirm())
                .show());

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
        showTitle(display);

        boolean confirmed = display.state == OutfitViewModel.State.CONFIRMED;
        boolean ready = display.state == OutfitViewModel.State.READY;
        binding.confirmedBadge.setVisibility(confirmed ? View.VISIBLE : View.GONE);
        binding.unconfirmButton.setVisibility(confirmed ? View.VISIBLE : View.GONE);
        binding.actionRow.setVisibility(ready ? View.VISIBLE : View.GONE);
        binding.editHint.setVisibility(ready ? View.VISIBLE : View.GONE);
        binding.resultTitle.setText(confirmed ? R.string.outfit_confirmed_title
                : R.string.outfit_result_title);
        showNotes(display.notes);

        if (!ready && !confirmed) {
            binding.rankGroup.setVisibility(View.GONE);
            binding.weatherText.setVisibility(View.GONE);
            binding.targetText.setVisibility(View.GONE);
            binding.totalText.setVisibility(View.GONE);
            binding.statusText.setVisibility(View.VISIBLE);
            binding.statusText.setText(statusRes(display.state));
            return;
        }

        WeatherAnalyzer.Summary s = display.summary;
        binding.statusText.setVisibility(View.GONE);
        binding.weatherText.setVisibility(View.VISIBLE);
        long range = Math.round(s.maxTemp) - Math.round(s.minTemp);
        binding.weatherText.setText(getString(R.string.outfit_weather,
                Math.round(s.minFeels), Math.round(s.maxFeels), range));

        OutfitRecommender.Targets t = display.targets;
        if (t != null) {
            binding.targetText.setVisibility(View.VISIBLE);
            binding.targetText.setText(getString(R.string.outfit_targets,
                    t.total, t.inner, Math.max(0, t.outer)));
        } else {
            binding.targetText.setVisibility(View.GONE);
        }

        showRanks(display, ready);
        if (display.edited) {
            binding.editHint.setText(R.string.outfit_edited);
        } else {
            binding.editHint.setText(R.string.outfit_tap_to_swap);
        }

        OutfitRecommender.Outfit o = display.outfit;
        // 확정한 코디는 바꾸지 않으므로 누를 수 없게 한다 (바꾸려면 "다시 고르기")
        boolean tappable = ready;
        addRow(R.string.slot_outer, o.outer, warmthText(o.outer), OutfitRecommender.SLOT_OUTER, tappable);
        addRow(R.string.slot_mid, o.mid, warmthText(o.mid), OutfitRecommender.SLOT_MID, tappable);
        addRow(R.string.slot_top, o.top, warmthText(o.top), OutfitRecommender.SLOT_TOP, tappable);
        addRow(R.string.slot_under, o.under, o.under == null ? "" : getString(
                R.string.outfit_warmth_plus, OutfitRecommender.underWarmthOf(o.under)),
                OutfitRecommender.SLOT_UNDER, tappable);
        // 하의는 보온 지수 대신 등급과 적정 체감 범위: "사계절 6° ~ 25°"
        addRow(R.string.slot_bottom, o.bottom, getString(R.string.outfit_bottom_range,
                BottomGrade.shortName(o.bottom.bottomGrade),
                BottomGrade.rangeText(o.bottom.bottomGrade)),
                OutfitRecommender.SLOT_BOTTOM, tappable);
        if (o.bottomUnder != null) {
            addBottomThermalRow(o.bottomUnder, tappable);
        } else if (ready && s.minFeels < 5
                && !viewModel.alternatives(OutfitRecommender.SLOT_BOTTOM_UNDER).isEmpty()) {
            addBottomThermalRow(null, true); // 추운 날엔 하의 발열 내의를 더할 수 있게 "없음" 줄
        }
        addRow(R.string.slot_shoes, o.shoes, "", OutfitRecommender.SLOT_SHOES, tappable);
        if (o.accessories.isEmpty()) {
            addAccessoryRow(null, 0, tappable);
        }
        for (int i = 0; i < o.accessories.size(); i++) {
            addAccessoryRow(o.accessories.get(i), i, tappable);
        }
        binding.totalText.setVisibility(View.VISIBLE);
        binding.totalText.setText(getString(R.string.outfit_total, o.innerWarmth, o.totalWarmth));

        if (display.carry != null) {
            addRow(R.string.slot_carry, display.carry, warmthText(display.carry), null, false);
        }
    }

    /** 제목: 오늘이면 "오늘의 코디", 내일이면 "내일 코디 · 11월 10일 (화)" */
    private void showTitle(OutfitViewModel.Display display) {
        if (display.tomorrow && display.date != null) {
            DateTimeFormatter f = DateTimeFormatter.ofPattern(getString(R.string.outfit_date),
                    Locale.KOREAN);
            binding.titleText.setText(getString(R.string.outfit_tomorrow_title, display.date.format(f)));
            binding.tomorrowText.setVisibility(View.VISIBLE);
        } else {
            binding.titleText.setText(R.string.title_outfit);
            binding.tomorrowText.setVisibility(View.GONE);
        }
    }

    private int statusRes(OutfitViewModel.State state) {
        switch (state) {
            case NO_FORECAST:
                return R.string.outfit_no_forecast;
            case EMPTY:
                return R.string.outfit_empty;
            default:
                return R.string.outfit_loading;
        }
    }

    /** 1~3순위 버튼: 추천 개수만큼 보이고, 지금 보고 있는 순위를 눌린 상태로 */
    private void showRanks(OutfitViewModel.Display display, boolean ready) {
        if (!ready || display.rankCount <= 1) {
            binding.rankGroup.setVisibility(View.GONE);
            return;
        }
        binding.rankGroup.setVisibility(View.VISIBLE);
        binding.rank2.setVisibility(display.rankCount >= 2 ? View.VISIBLE : View.GONE);
        binding.rank3.setVisibility(display.rankCount >= 3 ? View.VISIBLE : View.GONE);
        int id = display.rank == 1 ? R.id.rank2 : display.rank == 2 ? R.id.rank3 : R.id.rank1;
        if (binding.rankGroup.getCheckedButtonId() != id) {
            binding.rankGroup.check(id);
        }
    }

    private void showNotes(List<String> list) {
        // 안내 문구: 한 줄에 하나씩 "• "
        StringBuilder notes = new StringBuilder();
        if (list != null) {
            for (String note : list) {
                if (notes.length() > 0) notes.append('\n');
                notes.append("• ").append(note);
            }
        }
        binding.notesText.setVisibility(notes.length() > 0 ? View.VISIBLE : View.GONE);
        binding.notesText.setText(notes);
    }

    /** "보온 3" (칸이 비었으면 빈 글자) */
    private String warmthText(Garment garment) {
        return garment == null ? "" : getString(R.string.outfit_warmth, garment.warmth);
    }

    /**
     * 바지 줄 아래 "+ 하의 발열 내의" 한 줄. 겉으로 안 보이므로 색 동그라미는 숨긴다.
     * 누르면 빼거나 다른 하의 내의로 바꿀 수 있다.
     */
    private void addBottomThermalRow(Garment thermal, boolean tappable) {
        ItemOutfitRowBinding row = ItemOutfitRowBinding.inflate(
                getLayoutInflater(), binding.outfitRows, true);
        row.swatch.setVisibility(View.INVISIBLE);
        if (thermal != null) {
            row.slotText.setText("");
            row.nameText.setText(R.string.outfit_bottom_thermal);
            row.warmthText.setText(R.string.outfit_bottom_thermal_shift);
        } else {
            row.slotText.setText(R.string.slot_bottom_under);
            row.nameText.setText(R.string.outfit_none);
            row.nameText.setAlpha(0.5f);
            row.warmthText.setText("");
        }
        if (tappable) {
            row.getRoot().setOnClickListener(v -> openSwap(R.string.slot_bottom_under,
                    OutfitRecommender.SLOT_BOTTOM_UNDER, -1));
        }
    }

    /** 추천 코디 한 칸. 비었으면 "없음"으로 보여서, 왜 그 칸이 비었는지(따뜻해서 필요 없음) 알 수 있게 한다. */
    private void addRow(int slotRes, Garment garment, String rightText, String slot, boolean tappable) {
        ItemOutfitRowBinding row = ItemOutfitRowBinding.inflate(
                getLayoutInflater(), binding.outfitRows, true);
        row.slotText.setText(slotRes);
        bindGarment(row, garment, rightText);
        if (tappable && slot != null) {
            row.getRoot().setOnClickListener(v -> openSwap(slotRes, slot, -1));
        }
    }

    /** 액세서리 한 줄 (없으면 "없음" 한 줄을 두고, 누르면 더할 수 있다) */
    private void addAccessoryRow(Garment acc, int index, boolean tappable) {
        ItemOutfitRowBinding row = ItemOutfitRowBinding.inflate(
                getLayoutInflater(), binding.outfitRows, true);
        row.slotText.setText(index == 0 ? getString(R.string.slot_acc) : "");
        bindGarment(row, acc, "");
        if (tappable) {
            row.getRoot().setOnClickListener(v -> openSwap(R.string.slot_acc,
                    OutfitRecommender.SLOT_ACC, acc == null ? -1 : index));
        }
    }

    private void bindGarment(ItemOutfitRowBinding row, Garment garment, String rightText) {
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

    /**
     * "다른 옷으로 바꾸기" 창. 목록에서 고르면 ViewModel이 그 칸만 바꾼 코디를 다시 계산한다.
     * @param accIndex 액세서리 칸이면 몇 번째인지 (−1이면 새로 더하기 또는 액세서리가 아닌 칸)
     */
    private void openSwap(int slotRes, String slot, int accIndex) {
        ClothingCatalog catalog = viewModel.getCatalog().getValue();
        OutfitViewModel.Display d = viewModel.getDisplay().getValue();
        if (catalog == null || d == null || d.outfit == null) {
            return;
        }
        List<Garment> options = viewModel.alternatives(slot);
        // 비워도 되는 칸이고 지금 뭔가 입고 있으면 맨 위에 "없음 (빼기)"
        boolean canRemove = OutfitRecommender.isOptional(slot) && (OutfitRecommender.SLOT_ACC.equals(slot)
                ? accIndex >= 0 : currentOf(d.outfit, slot) != null);
        int offset = canRemove ? 1 : 0;
        if (options.isEmpty() && !canRemove) {
            Toast.makeText(requireContext(), R.string.outfit_swap_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[options.size() + offset];
        if (canRemove) {
            names[0] = getString(R.string.outfit_swap_none);
        }
        for (int i = 0; i < options.size(); i++) {
            names[i + offset] = optionName(catalog, options.get(i));
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.outfit_swap_title, getString(slotRes)))
                .setItems(names, (dialog, which) -> {
                    Garment picked = which < offset ? null : options.get(which - offset);
                    if (OutfitRecommender.SLOT_ACC.equals(slot)) {
                        int index = accIndex >= 0 ? accIndex : d.outfit.accessories.size();
                        viewModel.swapAccessory(index, picked);
                    } else {
                        viewModel.swap(slot, picked);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 바꾸기 목록의 이름: "흰 반팔 티", 환기 중이거나 게이지가 있으면 뒤에 붙인다 */
    private String optionName(ClothingCatalog catalog, Garment g) {
        String name = catalog.displayName(g.subType.id, g.color, g.warmthAdj);
        if (g.state == Garment.State.AIRING) {
            return getString(R.string.outfit_swap_suffix_airing, name);
        }
        if (g.gauge > 0) {
            return getString(R.string.outfit_swap_suffix_gauge, name, g.gauge);
        }
        return name;
    }

    private static Garment currentOf(OutfitRecommender.Outfit o, String slot) {
        switch (slot) {
            case OutfitRecommender.SLOT_OUTER: return o.outer;
            case OutfitRecommender.SLOT_MID: return o.mid;
            case OutfitRecommender.SLOT_UNDER: return o.under;
            case OutfitRecommender.SLOT_BOTTOM_UNDER: return o.bottomUnder;
            case OutfitRecommender.SLOT_SHOES: return o.shoes;
            default: return null;
        }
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
    public void onResume() {
        super.onResume();
        viewModel.refreshLaundry(); // 날짜가 바뀌었으면 세탁 상태를 다시 계산
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
