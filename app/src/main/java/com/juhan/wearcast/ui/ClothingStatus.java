package com.juhan.wearcast.ui;

import android.content.Context;

import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;

/**
 * 옷 한 벌의 세탁 게이지·상태를 화면에 보여주기 위한 도우미.
 * 계산은 domain/LaundryCalculator가 하고(LaundryStates가 결과를 모아 둔다), 여기서는 글자·색만 정한다.
 */
public final class ClothingStatus {

    private ClothingStatus() {
    }

    /** 세탁 관리를 하는 옷인지 (신발·액세서리는 권장 착용 횟수 0 → 관리 안 함) */
    public static boolean isManaged(ClothingItem item) {
        return item.wearLimit > 0;
    }

    /** 세탁 게이지 0~100(%). 아직 계산 전이면 0 */
    public static int gaugePercent(LaundryCalculator.Result r) {
        return r != null ? r.gauge : 0;
    }

    /** 지금 입을 수 있는(깨끗함·곧 세탁) 옷인지. "깨끗 3" 개수 세기에 쓴다. */
    public static boolean isClean(LaundryCalculator.Result r) {
        return r == null || r.isWearable() || r.status == LaundryCalculator.Status.NOT_MANAGED;
    }

    /** 상태 글자 리소스 */
    public static int labelRes(LaundryCalculator.Result r) {
        if (r == null) {
            return R.string.status_clean;
        }
        switch (r.status) {
            case NOT_MANAGED:
                return R.string.status_not_managed;
            case SOON:
                return R.string.status_soon;
            case NEEDS_WASH:
                return R.string.status_needs_wash;
            case WASHING:
                return R.string.status_washing;
            case DRY_CLEANING:
                return R.string.status_dry_cleaning;
            case AIRING:
                return R.string.status_airing;
            default:
                return R.string.status_clean;
        }
    }

    /**
     * 세탁 방법 + 소재별 설명. 예) "울코스 — 세탁망에 넣고 울코스", "드라이클리닝 (시즌 1~2회)".
     * 사용자가 세탁 방법을 바꿨으면 소재 설명이 안 맞을 수 있어서 방법 이름만 보여준다.
     */
    public static String washText(ClothingCatalog catalog, ClothingItem item) {
        String wash = catalog.washMethodName(item.washMethod);
        ClothingCatalog.Material material = catalog.material(item.subType, item.material);
        if (material != null && material.washMethod.equals(item.washMethod)
                && material.washNote != null && !material.washNote.isEmpty()) {
            // 설명이 방법 이름으로 시작하면("드라이클리닝 (시즌 1~2회)") 이름을 두 번 쓰지 않는다.
            wash = material.washNote.startsWith(wash) ? material.washNote
                    : wash + " — " + material.washNote;
        }
        return wash;
    }

    /** 게이지 바 색: 깨끗함은 기본 색, 곧 세탁은 주황, 세탁 필요는 빨강 */
    public static int gaugeColor(Context context, LaundryCalculator.Result r) {
        if (r != null && r.status == LaundryCalculator.Status.NEEDS_WASH) {
            return ContextCompat.getColor(context, R.color.gauge_full);
        }
        if (r != null && r.status == LaundryCalculator.Status.SOON) {
            return ContextCompat.getColor(context, R.color.gauge_soon);
        }
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary,
                ContextCompat.getColor(context, R.color.gauge_soon));
    }
}
