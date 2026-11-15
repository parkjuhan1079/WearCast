package com.juhan.wearcast.ui;

import android.content.Context;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.domain.WearRoles;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 입은 옷을 직접 고르는 창 (9단계: "어제 뭐 입었어?", "코디 추가", 착용 기록 수정).
 * 옷장 전체를 대분류 순서로 체크 목록에 보여준다.
 * 같은 옷 여러 벌(흰 반팔 티 ×5)은 한 줄로 묶고, 고르면 그중 게이지가 가장 낮은 한 벌을 기록한다.
 */
public final class OutfitPicker {

    private OutfitPicker() {
    }

    /**
     * @param states      옷 id → 게이지·상태 (묶음 안에서 어느 한 벌을 고를지 정할 때 쓴다). 없으면 null
     * @param preselected 처음부터 체크해 둘 옷 id (기록 수정). 없으면 빈 목록
     */
    public static void show(Context context, int titleRes, ClothingCatalog catalog,
                            List<ClothingItem> closet,
                            Map<Long, LaundryCalculator.Result> states,
                            Collection<Long> preselected, CareDialogs.OnPicked onPicked) {
        if (closet == null || closet.isEmpty()) {
            // 옷장이 비었으면 고를 옷이 없다 → 아무 일도 안 일어난 것처럼 보이지 않게 안내
            Toast.makeText(context, R.string.picker_closet_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        // 1) 대분류 순서대로 묶음을 만들고, 묶음마다 기록할 한 벌을 정한다
        List<ClothingItem> choices = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Boolean> checkedList = new ArrayList<>();
        for (ClothingCatalog.Category category : catalog.getCategories()) {
            for (ClothingGroup group : ClothingGroup.group(closet, category.id, catalog)) {
                ClothingItem chosen = representative(group, states, preselected);
                choices.add(chosen);
                names.add("[" + category.name + "] "
                        + catalog.displayName(chosen.subType, chosen.color, chosen.warmthAdj));
                checkedList.add(preselected.contains(chosen.id));
            }
        }
        boolean[] checked = new boolean[checkedList.size()];
        for (int i = 0; i < checked.length; i++) {
            checked[i] = checkedList.get(i);
        }

        // 2) 체크 목록 창
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setMultiChoiceItems(names.toArray(new String[0]), checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.picker_save, (dialog, which) -> {
                    List<ClothingItem> picked = new ArrayList<>();
                    for (int i = 0; i < checked.length; i++) {
                        if (checked[i]) {
                            picked.add(choices.get(i));
                        }
                    }
                    if (picked.isEmpty()) {
                        Toast.makeText(context, R.string.care_pick_one, Toast.LENGTH_SHORT).show();
                    } else {
                        onPicked.onPicked(picked);
                    }
                })
                .create());
    }

    /**
     * 묶음 안에서 기록할 한 벌: 이미 기록에 있던 옷 → 입을 수 있는 옷 중 게이지가 가장 낮은 옷 → 첫 번째 옷.
     */
    private static ClothingItem representative(ClothingGroup group,
                                               Map<Long, LaundryCalculator.Result> states,
                                               Collection<Long> preselected) {
        for (ClothingItem item : group.items) {
            if (preselected.contains(item.id)) {
                return item;
            }
        }
        ClothingItem best = null;
        int bestGauge = Integer.MAX_VALUE;
        for (ClothingItem item : group.items) {
            LaundryCalculator.Result r = states != null ? states.get(item.id) : null;
            if (!ClothingStatus.isClean(r)) {
                continue; // 세탁 중·세탁 필요인 옷은 되도록 고르지 않는다
            }
            int gauge = ClothingStatus.gaugePercent(r);
            if (gauge < bestGauge) {
                best = item;
                bestGauge = gauge;
            }
        }
        return best != null ? best : group.first();
    }

    /** 고른 옷 → 착용 기록의 옷 연결 줄. 역할(아우터·중간 레이어·받쳐 입기 …)은 domain의 WearRoles가 정한다. */
    public static List<WearRecordItem> toRecordItems(List<ClothingItem> picked,
                                                     ClothingCatalog catalog) {
        List<ClothingCatalog.SubType> subTypes = new ArrayList<>();
        for (ClothingItem item : picked) {
            subTypes.add(catalog.subType(item.subType));
        }
        List<String> roles = WearRoles.assign(subTypes);
        List<WearRecordItem> list = new ArrayList<>();
        for (int i = 0; i < picked.size(); i++) {
            WearRecordItem row = new WearRecordItem();
            row.itemId = picked.get(i).id;
            row.role = roles.get(i);
            list.add(row);
        }
        return list;
    }
}
