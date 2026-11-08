package com.juhan.wearcast.domain;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 세부 종류 표 (assets/clothing_catalog.json) 와 기본 옷장 (assets/default_closet.json) 을 읽는다.
 *
 * Android 코드 없이 "JSON 글자"만 받아서 Gson으로 객체로 바꾼다.
 * 그래서 파일을 읽는 일(Context 필요)은 data 계층(CatalogLoader)이 하고,
 * 여기서는 읽은 글자를 해석하고 찾아 주는 일만 한다 → JUnit으로 테스트할 수 있다.
 *
 * Gson은 JSON의 이름과 같은 이름의 필드에 값을 자동으로 넣어 준다.
 * 예) JSON의 "warmth": 5 → SubType.warmth = 5
 */
public class ClothingCatalog {

    // 대분류 id (DB의 ClothingItem.category 에 이 글자가 저장된다)
    public static final String OUTER = "OUTER";
    public static final String TOP = "TOP";
    public static final String BOTTOM = "BOTTOM";
    public static final String SHOES = "SHOES";
    public static final String ACC = "ACC";

    // 받쳐 입기 규칙 (PLAN 4.1절 4단계)
    public static final String LAYER_ALWAYS = "ALWAYS";       // 니트: 항상 안에 받쳐 입기
    public static final String LAYER_WHEN_COLD = "WHEN_COLD"; // 맨투맨·후드티: 최저 12° 미만일 때만
    public static final String LAYER_NEVER = "NEVER";

    // 색 묶음 (PLAN 4.5절)
    public static final String COLOR_BASE = "BASE";
    public static final String COLOR_POINT = "POINT";
    public static final String COLOR_DENIM = "DENIM";

    /** 대분류 (아우터·상의·하의·신발·액세서리) */
    public static class Category {
        public String id;
        public String name;
    }

    /** 색 하나. hex는 화면의 색 동그라미, shortName은 "흰 반팔 티" 같은 이름에 쓴다. */
    public static class ColorInfo {
        public String id;
        public String name;
        public String shortName;
        public String hex;
        public String group;
    }

    /** 세탁 방법 (MACHINE / WOOL / HAND / DRY / NONE) */
    public static class WashMethod {
        public String id;
        public String name;
    }

    /** 소재 하나. 소재에 따라 권장 착용 횟수와 세탁 방법이 달라진다 (PLAN 4.3절). */
    public static class Material {
        public String id;
        public String name;
        /** 권장 착용 횟수. 0이면 세탁 관리를 하지 않는다 (신발·액세서리). */
        public int wearLimit;
        public String washMethod;
        public String washNote;
        /** 이 소재만 보관법이 다를 때 (예: 울 자켓 → 어깨 넓은 옷걸이). 없으면 null. */
        public String storage;
        /** true면 데님 색(연청·중청·진청·흑청)을 고를 수 있다. */
        public boolean denimColors;
    }

    /** 세부 종류 하나 (예: 패딩, 반팔 티). */
    public static class SubType {
        public String id;
        public String name;
        public String category;
        /** 보온 지수 (PLAN 4.2절). 아우터·상의만 쓴다. 하의는 BottomGrade 범위로 고르므로 JSON에 없다(0). */
        public int warmth;
        /** 바람을 막아 주는 아우터 */
        public boolean windproof;
        /** 다른 아우터 안에 중간 레이어로 입을 수 있음 (가디건·후드집업·플리스) */
        public boolean midLayer;
        /** 다른 상의 안에 받쳐 입을 수 있음 (반팔·긴팔 티, 발열 내의) */
        public boolean underLayer;
        /** 받쳐 입기 전용 (발열 내의: 혼자 상의로 입지 않음) */
        public boolean underOnly;
        /** 이 옷 안에 받쳐 입는 규칙: ALWAYS / WHEN_COLD / NEVER */
        public String layerUnder;
        /** 색을 안 골라도 되는 옷의 기본 색 (하의 발열 내의 → 검정). 없으면 null = 색을 꼭 고른다 */
        public String defaultColor;
        /** 기본 보관법 */
        public String storage;
        public List<Material> materials;

        /** 첫 번째 소재를 기본값으로 쓴다. */
        public Material defaultMaterial() {
            return materials.get(0);
        }

        public Material material(String materialId) {
            for (Material m : materials) {
                if (m.id.equals(materialId)) {
                    return m;
                }
            }
            return null;
        }

        /** 소재별 보관법이 있으면 그것, 없으면 세부 종류의 보관법. */
        public String storageFor(Material material) {
            if (material != null && material.storage != null) {
                return material.storage;
            }
            return storage;
        }
    }

    /** 기본 옷장의 한 줄 (예: 흰 반팔 티 ×2). color가 null이면 세팅 때 사용자가 고른다. */
    public static class DefaultItem {
        public String subType;
        public String color;
        public String material;
        public int count;
    }

    // Gson이 JSON 전체를 담는 모양. (JSON 파일의 가장 바깥 { } )
    private static class CatalogJson {
        List<Category> categories;
        List<ColorInfo> colors;
        List<WashMethod> washMethods;
        List<SubType> subTypes;
    }

    private static class DefaultClosetJson {
        List<DefaultItem> items;
    }

    private final List<Category> categories;
    private final List<ColorInfo> colors;
    private final List<WashMethod> washMethods;
    private final List<SubType> subTypes;

    private ClothingCatalog(CatalogJson json) {
        categories = json.categories;
        colors = json.colors;
        washMethods = json.washMethods;
        subTypes = json.subTypes;
    }

    /** clothing_catalog.json 의 글자 → ClothingCatalog */
    public static ClothingCatalog fromJson(String json) {
        return new ClothingCatalog(new Gson().fromJson(json, CatalogJson.class));
    }

    /** default_closet.json 의 글자 → 기본 옷장 목록 */
    public static List<DefaultItem> parseDefaultCloset(String json) {
        DefaultClosetJson parsed = new Gson().fromJson(json, DefaultClosetJson.class);
        return parsed.items != null ? parsed.items : new ArrayList<>();
    }

    // ─────────────────────────── 찾기 ───────────────────────────

    public List<Category> getCategories() {
        return Collections.unmodifiableList(categories);
    }

    public List<WashMethod> getWashMethods() {
        return Collections.unmodifiableList(washMethods);
    }

    /** 세부 종류가 JSON에 적힌 순서 (옷장 목록 정렬용). 없으면 맨 뒤. */
    public int subTypeOrder(String subTypeId) {
        for (int i = 0; i < subTypes.size(); i++) {
            if (subTypes.get(i).id.equals(subTypeId)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    /** 색이 JSON에 적힌 순서 (옷장 목록 정렬용). 없으면 맨 뒤. */
    public int colorOrder(String colorId) {
        for (int i = 0; i < colors.size(); i++) {
            if (colors.get(i).id.equals(colorId)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    // 두께 (PLAN 4.2절). 화면에서는 "얇음 / 보통 / 두꺼움"으로 고르고, DB에는 보온 조정값으로 저장한다.
    public static final int THIN = -1;
    public static final int NORMAL = 0;
    public static final int THICK = 1;

    /** 이름 앞에 붙이는 두께 표시: 얇음 → "얇은 ", 두꺼움 → "두꺼운 ", 보통 → "" */
    public static String thicknessPrefix(int warmthAdj) {
        int adj = clampWarmthAdj(warmthAdj);
        if (adj == THIN) return "얇은 ";
        if (adj == THICK) return "두꺼운 ";
        return "";
    }

    /**
     * 실제 보온 지수 = 세부 종류의 보온 지수 + 두께 조정값(얇음 −1 / 보통 0 / 두꺼움 +1).
     * 0보다 작아지지는 않는다. (PLAN 4.2절)
     * 하의·신발·액세서리는 보온 합에 넣지 않으므로 늘 0.
     */
    public static int warmth(SubType subType, int warmthAdj) {
        if (!usesWarmth(subType)) {
            return 0;
        }
        return Math.max(0, subType.warmth + clampWarmthAdj(warmthAdj));
    }

    /** 보온 지수 조정값은 −1, 0, +1 셋 중 하나 */
    public static int clampWarmthAdj(int warmthAdj) {
        return Math.max(-1, Math.min(1, warmthAdj));
    }

    public String categoryName(String categoryId) {
        for (Category c : categories) {
            if (c.id.equals(categoryId)) {
                return c.name;
            }
        }
        return categoryId;
    }

    public SubType subType(String subTypeId) {
        for (SubType s : subTypes) {
            if (s.id.equals(subTypeId)) {
                return s;
            }
        }
        return null;
    }

    /** 대분류에 속한 세부 종류들 (JSON에 적힌 순서) */
    public List<SubType> subTypesOf(String categoryId) {
        List<SubType> list = new ArrayList<>();
        for (SubType s : subTypes) {
            if (s.category.equals(categoryId)) {
                list.add(s);
            }
        }
        return list;
    }

    /** 세부 종류 + 소재 → 소재 정보. 없으면 null. */
    public Material material(String subTypeId, String materialId) {
        SubType s = subType(subTypeId);
        return s != null ? s.material(materialId) : null;
    }

    public ColorInfo color(String colorId) {
        if (colorId == null) {
            return null;
        }
        for (ColorInfo c : colors) {
            if (c.id.equals(colorId)) {
                return c;
            }
        }
        return null;
    }

    /**
     * 이 소재로 고를 수 있는 색. 데님 소재면 데님 4색만, 아니면 기본 8색 + 포인트 4색.
     * (PLAN 4.5절: 데님 4색은 청바지·데님 자켓 전용)
     */
    public List<ColorInfo> colorsFor(Material material) {
        boolean denim = material != null && material.denimColors;
        List<ColorInfo> list = new ArrayList<>();
        for (ColorInfo c : colors) {
            if (denim == COLOR_DENIM.equals(c.group)) {
                list.add(c);
            }
        }
        return list;
    }

    /** 색이 이 소재에 맞는지 (소재를 바꾸면 색이 안 맞을 수 있어서 확인용) */
    public boolean isColorAllowed(Material material, String colorId) {
        for (ColorInfo c : colorsFor(material)) {
            if (c.id.equals(colorId)) {
                return true;
            }
        }
        return false;
    }

    public String washMethodName(String washMethodId) {
        for (WashMethod w : washMethods) {
            if (w.id.equals(washMethodId)) {
                return w.name;
            }
        }
        return washMethodId;
    }

    /** "흰 반팔 티" 처럼 색 + 세부 종류 이름. 색을 아직 안 골랐으면 세부 종류 이름만. */
    public String displayName(String subTypeId, String colorId) {
        SubType s = subType(subTypeId);
        String name = s != null ? s.name : subTypeId;
        ColorInfo c = color(colorId);
        return c != null ? c.shortName + " " + name : name;
    }

    /**
     * 두께까지 붙인 이름. 보통이면 그대로, 아니면 "두꺼운 검정 니트", "얇은 베이지 면바지".
     * 신발·액세서리는 두께를 쓰지 않으므로 붙이지 않는다.
     */
    public String displayName(String subTypeId, String colorId, int warmthAdj) {
        SubType s = subType(subTypeId);
        String base = displayName(subTypeId, colorId);
        if (s == null || !usesThickness(s)) {
            return base;
        }
        return thicknessPrefix(warmthAdj) + base;
    }

    /**
     * 두께를 고르는 옷인지. 아우터·상의는 보온 지수 ±1, 하의는 등급(BottomGrade)이 바뀐다.
     * 신발·액세서리와 하의 발열 내의(바지 범위를 6° 내리기만 함)는 두께가 없다.
     */
    public static boolean usesThickness(SubType subType) {
        return usesWarmth(subType) || BottomGrade.isPants(subType);
    }

    /** 보온 지수를 더하는 옷인지: 아우터·상의(상체)만. 하의는 등급의 적정 체감 범위로 고른다. */
    public static boolean usesWarmth(SubType subType) {
        return OUTER.equals(subType.category) || TOP.equals(subType.category);
    }
}
