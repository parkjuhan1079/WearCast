package com.juhan.wearcast.ui;

import android.content.Context;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.databinding.ViewCareButtonsBinding;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 냄새·비·땀·얼룩 기록 창 (PLAN 4.4절, 9단계). 오늘의 코디·옷 상세·홈 아침 카드가 같이 쓴다.
 *
 * 흐름: 버튼 → 그날 입은 옷 중 해당하는 옷이 모두 체크된 창 → 해당 없는 옷 해제 → "기록하기"
 *      → CareRepository에 저장 → 관리법 안내 창.
 * 어떤 옷이 해당하는지는 domain의 LaundryCalculator.careApplies가 정한다.
 */
public final class CareDialogs {

    /** 고른 옷을 돌려주는 콜백 (메인 스레드) */
    public interface OnPicked {
        void onPicked(List<ClothingItem> items);
    }

    /** 버튼에서 기록 종류를 넘겨주는 콜백 */
    public interface OnType {
        void onType(String type);
    }

    private CareDialogs() {
    }

    /** 버튼 4개(view_care_buttons.xml)를 눌렀을 때 종류를 넘겨준다 */
    public static void bindButtons(ViewCareButtonsBinding b, OnType onType) {
        b.careSmellButton.setOnClickListener(v -> onType.onType(LaundryCalculator.CARE_SMELL));
        b.careRainButton.setOnClickListener(v -> onType.onType(LaundryCalculator.CARE_RAIN));
        b.careSweatButton.setOnClickListener(v -> onType.onType(LaundryCalculator.CARE_SWEAT));
        b.careStainButton.setOnClickListener(v -> onType.onType(LaundryCalculator.CARE_STAIN));
    }

    /**
     * date에 입은 옷(그날 착용 기록 전부) 중 이 기록 종류에 해당하는 옷.
     *
     * @param extra 옷 상세에서 누른 경우 그 옷 (그날 안 입었어도 넣는다). 없으면 null
     */
    public static List<ClothingItem> candidates(String type, List<RecordWithItems> records,
                                                LocalDate date, List<ClothingItem> closet,
                                                ClothingCatalog catalog, ClothingItem extra) {
        Map<Long, ClothingItem> byId = new HashMap<>();
        if (closet != null) {
            for (ClothingItem item : closet) {
                byId.put(item.id, item);
            }
        }
        // LinkedHashMap: 같은 옷이 두 기록에 있어도 한 번만, 넣은 순서대로
        Map<Long, String> roles = new LinkedHashMap<>();
        if (records != null) {
            for (RecordWithItems r : records) {
                if (!date.toString().equals(r.record.date) || r.items == null) {
                    continue;
                }
                for (WearRecordItem i : r.items) {
                    if (!roles.containsKey(i.itemId)) {
                        roles.put(i.itemId, i.role);
                    }
                }
            }
        }

        List<ClothingItem> list = new ArrayList<>();
        if (extra != null && extra.wearLimit > 0 && LaundryCalculator.careApplies(type,
                catalog.subType(extra.subType), roles.get(extra.id))) {
            list.add(extra);
        }
        for (Map.Entry<Long, String> e : roles.entrySet()) {
            ClothingItem item = byId.get(e.getKey());
            if (item == null || item.wearLimit <= 0 || (extra != null && item.id == extra.id)) {
                continue; // 지운 옷, 신발·액세서리(세탁 관리 안 함)
            }
            if (LaundryCalculator.careApplies(type, catalog.subType(item.subType), e.getValue())) {
                list.add(item);
            }
        }
        return list;
    }

    /** 직접 고른 옷 목록("어제 뭐 입었어?") 중 이 기록 종류에 해당하는 옷 (역할은 WearRoles로 정한다) */
    public static List<ClothingItem> candidatesFrom(String type, List<ClothingItem> picked,
                                                    ClothingCatalog catalog) {
        List<WearRecordItem> withRoles = OutfitPicker.toRecordItems(picked, catalog);
        List<ClothingItem> list = new ArrayList<>();
        for (int i = 0; i < picked.size(); i++) {
            ClothingItem item = picked.get(i);
            if (item.wearLimit > 0 && LaundryCalculator.careApplies(type,
                    catalog.subType(item.subType), withRoles.get(i).role)) {
                list.add(item);
            }
        }
        return list;
    }

    /**
     * 기록할 옷 고르기 창. 해당하는 옷은 모두 체크된 채로 열리고, 해당 없는 옷은 해제할 수 있다.
     * 해당하는 옷이 없으면 안내만 띄운다.
     */
    public static void pick(Context context, ClothingCatalog catalog, String type,
                            List<ClothingItem> candidates, OnPicked onPicked) {
        if (candidates.isEmpty()) {
            Toast.makeText(context, R.string.care_none, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[candidates.size()];
        boolean[] checked = new boolean[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            ClothingItem item = candidates.get(i);
            names[i] = catalog.displayName(item.subType, item.color, item.warmthAdj)
                    + " (" + catalog.categoryName(item.category) + ")";
            checked[i] = true; // 그날 입은 옷은 자동 선택
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(pickTitleRes(type))
                // 체크를 바꿀 때마다 checked 배열을 고쳐 둔다
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) ->
                        checked[which] = isChecked)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.care_save, (dialog, which) -> {
                    List<ClothingItem> picked = new ArrayList<>();
                    for (int i = 0; i < checked.length; i++) {
                        if (checked[i]) {
                            picked.add(candidates.get(i));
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

    /** 기록한 뒤 관리법 안내 (종류별로 한 문단씩). picked: 종류 → 기록한 옷 */
    public static void showGuide(Context context, ClothingCatalog catalog,
                                 Map<String, List<ClothingItem>> picked) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<ClothingItem>> e : picked.entrySet()) {
            for (int res : guideRes(e.getKey(), e.getValue(), catalog)) {
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append(context.getString(res));
            }
        }
        if (sb.length() == 0) {
            return;
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.care_guide_title)
                .setMessage(sb)
                .setPositiveButton(R.string.ok, null)
                .create());
    }

    /** 종류 하나만 기록했을 때 */
    public static void showGuide(Context context, ClothingCatalog catalog, String type,
                                 List<ClothingItem> items) {
        Map<String, List<ClothingItem>> map = new LinkedHashMap<>();
        map.put(type, items);
        showGuide(context, catalog, map);
    }

    /** 고른 옷의 id 목록 */
    public static List<Long> idsOf(List<ClothingItem> items) {
        List<Long> ids = new ArrayList<>();
        for (ClothingItem item : items) {
            ids.add(item.id);
        }
        return ids;
    }

    private static int pickTitleRes(String type) {
        switch (type) {
            case LaundryCalculator.CARE_RAIN:
                return R.string.care_pick_rain;
            case LaundryCalculator.CARE_SWEAT:
                return R.string.care_pick_sweat;
            case LaundryCalculator.CARE_STAIN:
                return R.string.care_pick_stain;
            default:
                return R.string.care_pick_smell;
        }
    }

    /** 안내 문구 (PLAN 4.4절 "처리" 칸) */
    private static List<Integer> guideRes(String type, List<ClothingItem> items,
                                          ClothingCatalog catalog) {
        boolean anyAiring = false;   // 환기할 옷 (아우터·니트)
        boolean anyWash = false;     // 바로 세탁할 옷 (상의·하의)
        boolean anyPadding = false;
        boolean anyOuter = false;
        for (ClothingItem item : items) {
            ClothingCatalog.SubType s = catalog.subType(item.subType);
            if (LaundryCalculator.airsOut(s)) anyAiring = true;
            else anyWash = true;
            if (s != null && ("padding".equals(s.id) || "long_padding".equals(s.id))) {
                anyPadding = true;
            }
            if (ClothingCatalog.OUTER.equals(item.category)) anyOuter = true;
        }
        List<Integer> list = new ArrayList<>();
        switch (type) {
            case LaundryCalculator.CARE_SMELL:
                if (anyWash) list.add(R.string.care_guide_wash);
                if (anyAiring) list.add(R.string.care_guide_airing);
                break;
            case LaundryCalculator.CARE_RAIN:
                list.add(R.string.care_guide_rain);
                if (anyPadding) list.add(R.string.care_guide_rain_padding);
                break;
            case LaundryCalculator.CARE_SWEAT:
                list.add(R.string.care_guide_sweat);
                break;
            case LaundryCalculator.CARE_STAIN:
                list.add(R.string.care_guide_stain);
                if (anyOuter) list.add(R.string.care_guide_stain_outer);
                break;
            default:
                break;
        }
        return list;
    }
}
