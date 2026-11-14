package com.juhan.wearcast.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 사용자가 직접 고른 옷 목록("어제 뭐 입었어?", "코디 추가", 착용 기록 수정)에
 * 착용 기록의 역할(OUTER / MID / TOP / INNER / BOTTOM / BOTTOM_INNER / SHOES / ACC)을 붙인다.
 * 역할이 맞아야 세탁 게이지의 "받쳐 입음 ×0.5", "중간 레이어 땀" 계산이 맞게 나온다.
 *
 * 규칙:
 * - 아우터: 중간 레이어가 될 수 있는 옷(가디건·후드집업·플리스)은 다른 아우터와 함께 입으면 MID.
 *   중간 레이어 옷만 여러 벌이면 보온이 가장 높은 것이 OUTER, 나머지는 MID.
 * - 상의: 발열 내의는 항상 INNER. 티(받쳐 입기 가능)는 다른 상의(니트·맨투맨·셔츠 등)와 함께면 INNER.
 * - 하의: 하의 발열 내의는 BOTTOM_INNER, 나머지는 BOTTOM.
 */
public final class WearRoles {

    private WearRoles() {
    }

    /** subTypes와 같은 순서로 역할 목록을 돌려준다 */
    public static List<String> assign(List<ClothingCatalog.SubType> subTypes) {
        // 1) 먼저 어떤 옷이 함께 있는지 센다
        boolean hasRealOuter = false;      // 중간 레이어가 될 수 없는 아우터 (패딩·코트 등)
        int topOuterIndex = -1;            // 중간 레이어 옷만 있을 때 OUTER로 쓸 옷
        boolean hasOuterTop = false;       // 티 위에 입는 상의 (니트·맨투맨·셔츠 등)
        for (int i = 0; i < subTypes.size(); i++) {
            ClothingCatalog.SubType s = subTypes.get(i);
            if (s == null) {
                continue;
            }
            if (ClothingCatalog.OUTER.equals(s.category)) {
                if (!s.midLayer) {
                    hasRealOuter = true;
                } else if (topOuterIndex < 0
                        || s.warmth > subTypes.get(topOuterIndex).warmth) {
                    topOuterIndex = i;
                }
            } else if (ClothingCatalog.TOP.equals(s.category) && !s.underLayer) {
                hasOuterTop = true;
            }
        }

        // 2) 옷마다 역할을 정한다
        List<String> roles = new ArrayList<>();
        for (int i = 0; i < subTypes.size(); i++) {
            ClothingCatalog.SubType s = subTypes.get(i);
            String category = s != null ? s.category : "";
            String role;
            switch (category) {
                case ClothingCatalog.OUTER:
                    if (s.midLayer && (hasRealOuter || i != topOuterIndex)) {
                        role = LaundryCalculator.ROLE_MID;
                    } else {
                        role = LaundryCalculator.ROLE_OUTER;
                    }
                    break;
                case ClothingCatalog.TOP:
                    if (s.underOnly || (s.underLayer && hasOuterTop)) {
                        role = LaundryCalculator.ROLE_INNER;
                    } else {
                        role = LaundryCalculator.ROLE_TOP;
                    }
                    break;
                case ClothingCatalog.BOTTOM:
                    role = s.underOnly ? LaundryCalculator.ROLE_BOTTOM_INNER
                            : LaundryCalculator.ROLE_BOTTOM;
                    break;
                case ClothingCatalog.SHOES:
                    role = LaundryCalculator.ROLE_SHOES;
                    break;
                default:
                    role = LaundryCalculator.ROLE_ACC;
                    break;
            }
            roles.add(role);
        }
        return roles;
    }
}
