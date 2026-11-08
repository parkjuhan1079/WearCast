package com.juhan.wearcast.ui;

import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;

/**
 * 옷 한 벌의 세탁 게이지와 상태 글자.
 *
 * ⚠ 5단계에서는 표시할 자리만 만들었다. 게이지는 8단계(LaundryCalculator)에서
 *   "마지막 세탁 이후 착용 기록"으로 계산하도록 바꾼다. 지금은 항상 0%.
 */
public final class ClothingStatus {

    private ClothingStatus() {
    }

    /** 세탁 관리를 하는 옷인지 (신발·액세서리는 권장 착용 횟수 0 → 관리 안 함) */
    public static boolean isManaged(ClothingItem item) {
        return item.wearLimit > 0;
    }

    /** 세탁 게이지 0~100(%). TODO 8단계: LaundryCalculator로 계산 */
    public static int gaugePercent(ClothingItem item) {
        return 0;
    }

    /** 사용할 수 있는(깨끗한) 옷인지. "깨끗 3" 개수 세기에 쓴다. 8단계에서 게이지 100% 미만 조건이 붙는다. */
    public static boolean isClean(ClothingItem item) {
        return ClothingItem.STATUS_AVAILABLE.equals(item.status);
    }

    /** 상태 글자 리소스 */
    public static int labelRes(ClothingItem item) {
        if (!isManaged(item)) {
            return R.string.status_not_managed;
        }
        switch (item.status) {
            case ClothingItem.STATUS_WASHING:
                return R.string.status_washing;
            case ClothingItem.STATUS_DRY_CLEANING:
                return R.string.status_dry_cleaning;
            case ClothingItem.STATUS_AIRING:
                return R.string.status_airing;
            default:
                return R.string.status_clean;
        }
    }
}
