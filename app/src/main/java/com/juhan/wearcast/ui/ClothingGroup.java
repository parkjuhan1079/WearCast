package com.juhan.wearcast.ui;

import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 옷장 목록의 한 줄 = 세부 종류·색·소재·두께가 같은 옷 묶음. 예) "흰 반팔 티 ×5".
 * DB에는 한 벌마다 한 줄씩 저장되어 있어서, 화면에 보여주기 전에 여기서 묶는다.
 */
public class ClothingGroup {

    /** 묶음 안의 옷들 (id 순서) */
    public final List<ClothingItem> items = new ArrayList<>();

    public ClothingItem first() {
        return items.get(0);
    }

    public int size() {
        return items.size();
    }

    /** 세부 종류·색·소재·두께가 같으면 같은 묶음 ("두꺼운 검정 니트"와 "검정 니트"는 따로) */
    static String keyOf(ClothingItem item) {
        return item.subType + "|" + item.color + "|" + item.material + "|" + item.warmthAdj;
    }

    /**
     * category 대분류의 옷만 골라 묶고, 세부 종류 순서(JSON 순) → 색 순서로 정렬한다.
     * (세탁 방법·메모가 달라도 같은 종류·색·소재·두께면 한 묶음으로 보여준다)
     */
    public static List<ClothingGroup> group(List<ClothingItem> all, String category,
                                            ClothingCatalog catalog) {
        // LinkedHashMap: 넣은 순서를 기억하는 Map. 키(종류|색|소재|두께)마다 묶음을 하나씩 만든다.
        Map<String, ClothingGroup> map = new LinkedHashMap<>();
        for (ClothingItem item : all) {
            if (!item.category.equals(category)) {
                continue;
            }
            String key = keyOf(item);
            ClothingGroup group = map.get(key);
            if (group == null) {
                group = new ClothingGroup();
                map.put(key, group);
            }
            group.items.add(item);
        }

        List<ClothingGroup> groups = new ArrayList<>(map.values());
        groups.sort((a, b) -> {
            int bySubType = Integer.compare(catalog.subTypeOrder(a.first().subType),
                    catalog.subTypeOrder(b.first().subType));
            if (bySubType != 0) {
                return bySubType;
            }
            int byColor = Integer.compare(catalog.colorOrder(a.first().color),
                    catalog.colorOrder(b.first().color));
            if (byColor != 0) {
                return byColor;
            }
            int byMaterial = a.first().material.compareTo(b.first().material);
            if (byMaterial != 0) {
                return byMaterial;
            }
            return Integer.compare(a.first().warmthAdj, b.first().warmthAdj); // 얇은 → 보통 → 두꺼운
        });
        return groups;
    }

    /** 대분류별 옷 수 (탭 이름 "상의 12"에 쓴다) */
    public static int countOf(List<ClothingItem> all, String category) {
        int count = 0;
        for (ClothingItem item : all) {
            if (item.category.equals(category)) {
                count++;
            }
        }
        return count;
    }
}
