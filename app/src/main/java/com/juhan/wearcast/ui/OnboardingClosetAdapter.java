package com.juhan.wearcast.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.juhan.wearcast.R;
import com.juhan.wearcast.databinding.ItemOnboardingClosetBinding;
import com.juhan.wearcast.domain.ClothingCatalog;

import java.util.List;

/**
 * 첫 실행 세팅의 옷 목록 (RecyclerView 어댑터).
 * 어댑터는 "목록의 i번째 줄을 어떻게 그릴지"를 정한다. 화면에 보이는 줄만 만들고 스크롤하면 재사용한다.
 *
 * 체크·수량은 여기서 바로 고치고, 색·소재 고르기는 대화상자가 필요해서 Activity에 맡긴다(Listener).
 */
public class OnboardingClosetAdapter extends RecyclerView.Adapter<OnboardingClosetAdapter.Holder> {

    /** 줄에서 일어난 일을 Activity에 알리는 콜백 */
    public interface Listener {
        void onPickColor(int position);

        void onPickMaterial(int position);

        /** 체크·수량이 바뀌어서 상의·하의 수를 다시 세야 할 때 */
        void onChanged();
    }

    private final List<ClosetDraft> rows;
    private final ClothingCatalog catalog;
    private final Listener listener;

    public OnboardingClosetAdapter(List<ClosetDraft> rows, ClothingCatalog catalog, Listener listener) {
        this.rows = rows;
        this.catalog = catalog;
        this.listener = listener;
    }

    /** ViewHolder: 줄 하나의 뷰들을 들고 있는 상자. ViewBinding으로 뷰를 찾는다. */
    static class Holder extends RecyclerView.ViewHolder {
        final ItemOnboardingClosetBinding binding;

        Holder(ItemOnboardingClosetBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemOnboardingClosetBinding binding = ItemOnboardingClosetBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new Holder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        ClosetDraft row = rows.get(position);
        ItemOnboardingClosetBinding b = holder.binding;
        Context context = b.getRoot().getContext();
        ClothingCatalog.SubType subType = catalog.subType(row.subTypeId);
        ClothingCatalog.Material material = subType.material(row.materialId);

        // 재사용된 줄이면 예전 리스너가 남아 있으므로, 체크 표시를 바꾸기 전에 리스너를 먼저 뗀다.
        b.checkBox.setOnCheckedChangeListener(null);
        b.checkBox.setChecked(row.checked);
        b.checkBox.setOnCheckedChangeListener((button, isChecked) -> {
            row.checked = isChecked;
            notifyItemChanged(holder.getBindingAdapterPosition());
            listener.onChanged();
        });

        // 두께가 보통이 아니면 "두꺼운 검정 니트"처럼 앞에 붙는다.
        b.nameText.setText(catalog.displayName(row.subTypeId, row.colorId, row.warmthAdj));
        String categoryName = catalog.categoryName(subType.category);
        if (row.colorId == null) {
            b.detailText.setText(context.getString(R.string.onboarding_need_color, categoryName));
            b.detailText.setTextColor(MaterialColors.getColor(b.detailText,
                    androidx.appcompat.R.attr.colorError));
        } else {
            b.detailText.setText(context.getString(R.string.onboarding_row_detail, categoryName));
            b.detailText.setTextColor(MaterialColors.getColor(b.detailText,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
        }
        b.colorSwatch.setBackground(makeSwatch(context, catalog.color(row.colorId)));

        b.materialButton.setText(material != null ? material.name : row.materialId);
        // 소재가 하나뿐이면 고를 것이 없으므로 누를 수 없게 한다.
        b.materialButton.setEnabled(subType.materials.size() > 1);

        b.countText.setText(String.valueOf(row.count));
        b.minusButton.setEnabled(row.count > 1);
        b.plusButton.setEnabled(row.count < OnboardingViewModel.MAX_COUNT);

        // 체크 해제한 줄은 흐리게
        b.rowLayout.setAlpha(row.checked ? 1f : 0.45f);

        b.nameArea.setOnClickListener(v -> listener.onPickColor(holder.getBindingAdapterPosition()));
        b.colorSwatch.setOnClickListener(v -> listener.onPickColor(holder.getBindingAdapterPosition()));
        b.materialButton.setOnClickListener(v ->
                listener.onPickMaterial(holder.getBindingAdapterPosition()));
        b.minusButton.setOnClickListener(v -> changeCount(holder, -1));
        b.plusButton.setOnClickListener(v -> changeCount(holder, +1));
    }

    private void changeCount(Holder holder, int delta) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return;
        }
        ClosetDraft row = rows.get(position);
        int next = row.count + delta;
        if (next < 1 || next > OnboardingViewModel.MAX_COUNT) {
            return;
        }
        row.count = next;
        notifyItemChanged(position);
        listener.onChanged();
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    /** 색 동그라미 그림. 색을 아직 안 골랐으면 테두리만 있는 빈 동그라미. */
    static GradientDrawable makeSwatch(Context context, ClothingCatalog.ColorInfo color) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        if (color != null) {
            circle.setColor(Color.parseColor(color.hex));
            circle.setStroke(Math.round(1 * density), Color.GRAY);
        } else {
            circle.setColor(Color.TRANSPARENT);
            circle.setStroke(Math.round(2 * density), Color.GRAY, 4 * density, 3 * density); // 점선
        }
        return circle;
    }
}
