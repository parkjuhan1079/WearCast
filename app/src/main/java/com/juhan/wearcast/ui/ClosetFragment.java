package com.juhan.wearcast.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.databinding.FragmentClosetBinding;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.util.DayWatcher;

import java.util.List;

/**
 * 옷장 탭: 내 옷장 (기능 4번).
 * 위 탭(아우터·상의·하의·신발·액세서리)을 고르면 그 대분류의 옷을 묶음으로 보여준다.
 * - 누르기: 옷 상세(ItemEditActivity). 여러 벌 묶음이면 몇 번째 옷인지 먼저 고른다.
 * - 길게 누르기: 삭제 확인
 * - + 버튼: 새 옷 등록 (첫 실행 세팅의 "다른 옷 추가"와 같은 순서)
 */
public class ClosetFragment extends Fragment implements ClosetAdapter.Listener {

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.tabs 처럼 바로 쓸 수 있다.
    private FragmentClosetBinding binding;
    private ClosetViewModel viewModel;
    private final ClosetAdapter adapter = new ClosetAdapter(this);

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(ClosetViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentClosetBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.itemList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.itemList.setAdapter(adapter);

        binding.addButton.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ItemEditActivity.class)));

        // 세부 종류 표를 다 읽으면 탭을 만든다 (탭 이름이 표에 있다).
        viewModel.getCatalog().observe(getViewLifecycleOwner(), this::setUpTabs);
        // 옷이 바뀌면 탭의 옷 수("상의 12")를 다시 쓴다.
        viewModel.getItems().observe(getViewLifecycleOwner(), items -> updateTabCounts());
        viewModel.getGroups().observe(getViewLifecycleOwner(), this::showGroups);
        // 11단계: 화면을 보고 있는 중에 자정이 지나도 세탁 상태를 새 날짜로 다시 계산
        DayWatcher.getToday().observe(getViewLifecycleOwner(), day -> viewModel.refreshStates());
    }

    private void setUpTabs(ClothingCatalog catalog) {
        if (catalog == null || binding.tabs.getTabCount() > 0) {
            return; // 아직 표가 없거나 이미 만들었다
        }
        for (ClothingCatalog.Category category : catalog.getCategories()) {
            TabLayout.Tab tab = binding.tabs.newTab().setText(category.name).setTag(category.id);
            // 화면을 돌려도 고르던 탭이 그대로 선택되게 한다.
            binding.tabs.addTab(tab, category.id.equals(viewModel.getCategory()));
        }
        binding.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                viewModel.setCategory((String) tab.getTag());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
        updateTabCounts();
    }

    /** 탭 이름 뒤에 옷 수를 붙인다: "상의 12" */
    private void updateTabCounts() {
        ClothingCatalog catalog = viewModel.getCatalog().getValue();
        List<ClothingItem> items = viewModel.getItems().getValue();
        if (catalog == null || items == null) {
            return;
        }
        for (int i = 0; i < binding.tabs.getTabCount(); i++) {
            TabLayout.Tab tab = binding.tabs.getTabAt(i);
            if (tab == null) {
                continue;
            }
            String categoryId = (String) tab.getTag();
            tab.setText(getString(R.string.closet_tab, catalog.categoryName(categoryId),
                    ClothingGroup.countOf(items, categoryId)));
        }
    }

    private void showGroups(List<ClothingGroup> groups) {
        adapter.submit(groups, viewModel.getCatalog().getValue(), viewModel.getStates());
        binding.emptyText.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ─────────────────────────── 누르기 / 길게 누르기 ───────────────────────────

    @Override
    public void onGroupClick(ClothingGroup group) {
        if (group.size() == 1) {
            openItem(group.first());
            return;
        }
        // 여러 벌이면 몇 번째 옷을 볼지 고른다 (게이지는 한 벌마다 다르다).
        String[] labels = new String[group.size()];
        for (int i = 0; i < labels.length; i++) {
            LaundryCalculator.Result r = viewModel.getStates().get(group.items.get(i).id);
            labels[i] = getString(R.string.closet_pick_one_item, i + 1,
                    getString(ClothingStatus.labelRes(r)), ClothingStatus.gaugePercent(r));
        }
        Dialogs.show(requireContext(), new MaterialAlertDialogBuilder(requireContext())
                .setTitle(groupName(group))
                .setItems(labels, (dialog, which) -> openItem(group.items.get(which)))
                .create());
    }

    @Override
    public void onGroupLongClick(ClothingGroup group) {
        String name = groupName(group);
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(requireContext())
                .setNegativeButton(R.string.cancel, null);
        if (group.size() == 1) {
            dialog.setTitle(getString(R.string.closet_delete_title, name))
                    .setMessage(R.string.closet_delete_message)
                    .setPositiveButton(R.string.delete, (d, w) -> viewModel.deleteGroup(group));
        } else {
            // 여러 벌이면 한 벌만 / 모두 중에서 고른다.
            String[] choices = {
                    getString(R.string.closet_delete_one),
                    getString(R.string.closet_delete_all, group.size())
            };
            dialog.setTitle(getString(R.string.closet_delete_title, name))
                    .setItems(choices, (d, which) -> {
                        if (which == 0) {
                            viewModel.deleteOne(group);
                        } else {
                            viewModel.deleteGroup(group);
                        }
                    });
        }
        Dialogs.show(requireContext(), dialog.create());
    }

    private String groupName(ClothingGroup group) {
        ClothingCatalog catalog = viewModel.getCatalog().getValue();
        ClothingItem first = group.first();
        return catalog != null ? catalog.displayName(first.subType, first.color, first.warmthAdj) : first.subType;
    }

    private void openItem(ClothingItem item) {
        Intent intent = new Intent(requireContext(), ItemEditActivity.class);
        intent.putExtra(ItemEditActivity.EXTRA_ITEM_ID, item.id);
        startActivity(intent);
    }

    @Override
    public void onResume() {
        super.onResume();
        viewModel.refreshStates(); // 날짜가 바뀌었으면 세탁 중 → 깨끗함 등을 다시 계산
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
