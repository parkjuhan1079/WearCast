package com.juhan.wearcast.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.databinding.ItemClosetGroupBinding;
import com.juhan.wearcast.domain.BottomGrade;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 옷장 목록 어댑터. 한 줄 = 같은 종류·색·소재 묶음 ("흰 반팔 티 ×5").
 * 누르기 / 길게 누르기는 대화상자와 화면 이동이 필요해서 Fragment에 맡긴다(Listener).
 */
public class ClosetAdapter extends RecyclerView.Adapter<ClosetAdapter.Holder> {

    public interface Listener {
        void onGroupClick(ClothingGroup group);

        void onGroupLongClick(ClothingGroup group);
    }

    private final List<ClothingGroup> groups = new ArrayList<>();
    private final Listener listener;
    private ClothingCatalog catalog;
    /** 옷 id → 세탁 게이지·상태 */
    private Map<Long, LaundryCalculator.Result> states = new HashMap<>();

    public ClosetAdapter(Listener listener) {
        this.listener = listener;
    }

    /** 새 목록으로 바꾸고 전체를 다시 그린다. */
    public void submit(List<ClothingGroup> newGroups, ClothingCatalog newCatalog,
                       Map<Long, LaundryCalculator.Result> newStates) {
        groups.clear();
        groups.addAll(newGroups);
        catalog = newCatalog;
        states = newStates;
        notifyDataSetChanged();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemClosetGroupBinding binding;

        Holder(ItemClosetGroupBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemClosetGroupBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        ClothingGroup group = groups.get(position);
        ClothingItem first = group.first();
        ItemClosetGroupBinding b = holder.binding;
        Context context = b.getRoot().getContext();

        ClothingCatalog.SubType subType = catalog.subType(first.subType);
        ClothingCatalog.Material material = catalog.material(first.subType, first.material);

        // 이름: "흰 반팔 티" 또는 "흰 반팔 티 ×5". 바지는 등급을 붙인다: "연청 청바지 · 사계절"
        String name = catalog.displayName(first.subType, first.color, first.warmthAdj);
        if (subType != null && BottomGrade.isPants(subType)) {
            int grade = BottomGrade.of(subType, first.material, first.warmthAdj); // 저장하지 않고 계산
            name = context.getString(R.string.closet_with_grade, name, BottomGrade.shortName(grade));
        }
        if (group.size() > 1) {
            name = context.getString(R.string.closet_group_name, name, group.size());
        }
        b.nameText.setText(name);

        // 아래 줄: 소재 · 세탁 방법 · 보온 지수(상체 옷만)
        StringBuilder detail = new StringBuilder();
        detail.append(material != null ? material.name : first.material);
        if (ClothingStatus.isManaged(first)) {
            detail.append(" · ").append(catalog.washMethodName(first.washMethod));
        }
        if (subType != null && ClothingCatalog.usesWarmth(subType)) {
            detail.append(" · ").append(context.getString(R.string.closet_warmth,
                    ClothingCatalog.warmth(subType, first.warmthAdj)));
        }
        b.detailText.setText(detail);

        b.colorSwatch.setBackground(
                OnboardingClosetAdapter.makeSwatch(context, catalog.color(first.color)));

        showStatus(b, group, context);
        showGauges(b, group, context);

        b.card.setOnClickListener(v -> listener.onGroupClick(group));
        b.card.setOnLongClickListener(v -> {
            listener.onGroupLongClick(group);
            return true; // true: 길게 누르기를 여기서 처리했다 (짧게 누르기로 넘어가지 않음)
        });
    }

    /** 오른쪽 상태 글자: 한 벌이면 "깨끗함"·"세탁 중" 등, 여러 벌이면 "깨끗 3" */
    private void showStatus(ItemClosetGroupBinding b, ClothingGroup group, Context context) {
        ClothingItem first = group.first();
        if (!ClothingStatus.isManaged(first) || group.size() == 1) {
            b.statusText.setText(ClothingStatus.labelRes(states.get(first.id)));
            return;
        }
        int clean = 0;
        for (ClothingItem item : group.items) {
            if (ClothingStatus.isClean(states.get(item.id))) {
                clean++;
            }
        }
        b.statusText.setText(context.getString(R.string.closet_clean_count, clean));
    }

    /**
     * 한 벌마다 게이지 바를 하나씩 나란히 놓는다 (×5면 바 5개).
     * 줄이 재사용될 수 있으므로 예전 바를 먼저 모두 지운다.
     */
    private void showGauges(ItemClosetGroupBinding b, ClothingGroup group, Context context) {
        b.gaugeContainer.removeAllViews();
        if (!ClothingStatus.isManaged(group.first())) {
            b.gaugeContainer.setVisibility(View.GONE); // 신발·액세서리는 세탁 관리 안 함
            return;
        }
        b.gaugeContainer.setVisibility(View.VISIBLE);
        int gap = Math.round(4 * context.getResources().getDisplayMetrics().density);
        for (int i = 0; i < group.size(); i++) {
            LinearProgressIndicator bar = new LinearProgressIndicator(context);
            bar.setMax(100);
            LaundryCalculator.Result r = states.get(group.items.get(i).id);
            bar.setProgress(ClothingStatus.gaugePercent(r));
            bar.setIndicatorColor(ClothingStatus.gaugeColor(context, r)); // 곧 세탁 주황, 세탁 필요 빨강
            // 가로 폭을 같은 비율(weight 1)로 나눠 갖는다.
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                params.setMarginStart(gap);
            }
            b.gaugeContainer.addView(bar, params);
        }
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }
}
