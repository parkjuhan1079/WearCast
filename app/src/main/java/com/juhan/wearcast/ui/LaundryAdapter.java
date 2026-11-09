package com.juhan.wearcast.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.databinding.ItemLaundryBinding;
import com.juhan.wearcast.databinding.ItemLaundryHeaderBinding;
import com.juhan.wearcast.domain.ClothingCatalog;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 세탁 탭 목록 어댑터. 줄이 두 가지 모양이라 getItemViewType으로 나눈다.
 * - 머리글 (세탁기 / 울·손세탁 / 드라이 / 세탁 중 / 드라이 맡김)
 * - 옷 한 벌 (바구니: 체크 상자 / 세탁 중: 깨끗해지는 날 / 드라이 맡김: "찾아옴" 버튼)
 */
public class LaundryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        /** 바구니 옷을 누름 → 고르기/풀기. 세탁 중·드라이 옷을 누름 → 옷 상세 */
        void onRowClick(LaundryViewModel.Row row);

        void onSelectAll(String group);

        void onPickUp(ClothingItem item);
    }

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    private final List<LaundryViewModel.Row> rows = new ArrayList<>();
    private final Listener listener;
    private ClothingCatalog catalog;

    public LaundryAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<LaundryViewModel.Row> newRows, ClothingCatalog newCatalog) {
        rows.clear();
        rows.addAll(newRows);
        catalog = newCatalog;
        notifyDataSetChanged();
    }

    static class HeaderHolder extends RecyclerView.ViewHolder {
        final ItemLaundryHeaderBinding binding;

        HeaderHolder(ItemLaundryHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static class ItemHolder extends RecyclerView.ViewHolder {
        final ItemLaundryBinding binding;

        ItemHolder(ItemLaundryBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    /** 이 줄이 머리글인지 옷인지 → onCreateViewHolder에서 다른 레이아웃을 만든다 */
    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type == LaundryViewModel.Row.HEADER ? 0 : 1;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == 0) {
            return new HeaderHolder(ItemLaundryHeaderBinding.inflate(inflater, parent, false));
        }
        return new ItemHolder(ItemLaundryBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        LaundryViewModel.Row row = rows.get(position);
        if (holder instanceof HeaderHolder) {
            bindHeader(((HeaderHolder) holder).binding, row, position);
        } else {
            bindItem(((ItemHolder) holder).binding, row);
        }
    }

    private void bindHeader(ItemLaundryHeaderBinding b, LaundryViewModel.Row row, int position) {
        Context context = b.getRoot().getContext();
        // 머리글 아래에 이어지는 옷 수를 센다
        int count = 0;
        for (int i = position + 1; i < rows.size() && rows.get(i).type != LaundryViewModel.Row.HEADER; i++) {
            count++;
        }
        b.headerTitle.setText(context.getString(R.string.laundry_header,
                context.getString(row.titleRes), count));
        // 바구니 묶음에만 "모두 선택"
        if (row.group != null) {
            b.selectAllButton.setVisibility(View.VISIBLE);
            b.selectAllButton.setOnClickListener(v -> listener.onSelectAll(row.group));
        } else {
            b.selectAllButton.setVisibility(View.GONE);
        }
    }

    private void bindItem(ItemLaundryBinding b, LaundryViewModel.Row row) {
        Context context = b.getRoot().getContext();
        ClothingItem item = row.item;
        b.nameText.setText(catalog.displayName(item.subType, item.color, item.warmthAdj));
        b.colorSwatch.setBackground(
                OnboardingClosetAdapter.makeSwatch(context, catalog.color(item.color)));
        b.careText.setText(ClothingStatus.washText(catalog, item));

        String status = context.getString(ClothingStatus.labelRes(row.result));
        boolean basket = row.type == LaundryViewModel.Row.BASKET;
        if (basket) {
            status = context.getString(R.string.laundry_status_gauge, status, row.result.gauge);
        } else if (row.type == LaundryViewModel.Row.WASHING && row.result.readyDate != null) {
            status = context.getString(R.string.laundry_status_ready, status,
                    row.result.readyDate.format(DATE_FORMAT));
        }
        b.statusText.setText(status);
        b.statusText.setTextColor(ClothingStatus.gaugeColor(context, row.result));

        b.checkBox.setVisibility(basket ? View.VISIBLE : View.INVISIBLE);
        b.checkBox.setChecked(row.checked);

        boolean dry = row.type == LaundryViewModel.Row.DRY_CLEANING;
        b.pickUpButton.setVisibility(dry ? View.VISIBLE : View.GONE);
        b.pickUpButton.setOnClickListener(v -> listener.onPickUp(item));

        b.card.setOnClickListener(v -> listener.onRowClick(row));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }
}
