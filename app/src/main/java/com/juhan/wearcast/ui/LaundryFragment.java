package com.juhan.wearcast.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.databinding.FragmentLaundryBinding;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.util.DayWatcher;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 세탁 탭: 세탁 바구니 (기능 5·7번).
 * - 곧 세탁·세탁 필요인 옷을 세탁 방법(세탁기 / 울·손세탁 / 드라이)별로 묶어 보여준다.
 * - 여러 벌을 골라 "세탁하기" → 세탁 중(드라이는 드라이 맡김). 기간이 지나면 저절로 깨끗함.
 * - 드라이 맡긴 옷은 "찾아옴"을 눌러야 깨끗함.
 * - 위 카드: 빨래 날 추천 (깨끗한 티 부족·세탁기 옷 6벌 이상, 비·습도면 건조하기 좋은 날)
 */
public class LaundryFragment extends Fragment implements LaundryAdapter.Listener {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.washButton 처럼 바로 쓸 수 있다.
    private FragmentLaundryBinding binding;
    private LaundryViewModel viewModel;
    private final LaundryAdapter adapter = new LaundryAdapter(this);

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(LaundryViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLaundryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.laundryList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.laundryList.setAdapter(adapter);

        binding.washButton.setOnClickListener(v -> {
            int count = viewModel.washSelected();
            if (count > 0) {
                Toast.makeText(requireContext(), getString(R.string.laundry_wash_done, count),
                        Toast.LENGTH_SHORT).show();
            }
        });

        viewModel.getScreen().observe(getViewLifecycleOwner(), this::show);
        // 11단계: 화면을 보고 있는 중에 자정이 지나도 세탁 중 → 깨끗함을 새 날짜로 다시 계산
        DayWatcher.getToday().observe(getViewLifecycleOwner(), day -> viewModel.refresh());
    }

    private void show(LaundryViewModel.Screen screen) {
        if (screen == null || viewModel.getCatalog().getValue() == null) {
            return;
        }
        adapter.submit(screen.rows, viewModel.getCatalog().getValue());
        binding.emptyText.setVisibility(screen.rows.isEmpty() ? View.VISIBLE : View.GONE);

        binding.washButton.setEnabled(screen.selectedCount > 0);
        binding.washButton.setText(screen.selectedCount > 0
                ? getString(R.string.laundry_wash_count, screen.selectedCount)
                : getString(R.string.laundry_wash));

        showAdvice(screen);
    }

    /** 빨래 날 추천 카드 */
    private void showAdvice(LaundryViewModel.Screen screen) {
        LaundryCalculator.Advice a = screen.advice;
        StringBuilder text = new StringBuilder();
        for (String reason : a.reasons) {
            appendLine(text, "· " + reason);
        }
        if (a.hardToDry) {
            appendLine(text, getString(R.string.laundry_hard_to_dry));
            if (a.nextDryDay != null) {
                appendLine(text, getString(R.string.laundry_next_dry_day,
                        a.nextDryDay.format(DATE_FORMAT)));
            } else {
                appendLine(text, getString(R.string.laundry_no_dry_day));
            }
        }
        if (screen.humidNow) {
            appendLine(text, getString(R.string.laundry_humid_tip));
        }

        if (a.washToday) {
            binding.adviceTitle.setText(a.hardToDry
                    ? R.string.laundry_advice_wash_but_hard : R.string.laundry_advice_wash);
        } else {
            binding.adviceTitle.setText(R.string.laundry_advice_ok);
        }
        binding.adviceText.setText(text);
        binding.adviceText.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(line);
    }

    // ─────────────────────────── 누르기 ───────────────────────────

    @Override
    public void onRowClick(LaundryViewModel.Row row) {
        if (row.type == LaundryViewModel.Row.BASKET) {
            viewModel.toggle(row.item);
        } else {
            Intent intent = new Intent(requireContext(), ItemEditActivity.class);
            intent.putExtra(ItemEditActivity.EXTRA_ITEM_ID, row.item.id);
            startActivity(intent);
        }
    }

    @Override
    public void onSelectAll(String group) {
        viewModel.toggleGroup(group);
    }

    @Override
    public void onPickUp(ClothingItem item) {
        viewModel.pickUp(item);
        Toast.makeText(requireContext(), R.string.laundry_picked_up, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onResume() {
        super.onResume();
        viewModel.refresh(); // 날짜가 바뀌었으면 세탁 중 → 깨끗함을 다시 계산
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
