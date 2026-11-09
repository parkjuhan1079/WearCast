package com.juhan.wearcast.domain;

/**
 * 하의 등급 (PLAN 4.2절). 하의는 보온 지수를 더하지 않고, 등급마다 정해진 "적정 체감 범위"로 고른다.
 *
 *   ① 얇은 반바지   25° 이상 (상한 없음)
 *   ② 반바지        23° ~ 30°
 *   ③ 여름 긴바지   17° ~ 30°
 *   ④ 사계절 긴바지  6° ~ 25°
 *   ⑤ 겨울 바지    −10° ~ 14°
 *
 * 등급은 DB에 저장하지 않고 세부 종류 + 소재 + 두께로 그때그때 계산한다.
 * 그래서 이미 등록된 옷도 다시 입력하지 않아도 등급이 나온다.
 */
public final class BottomGrade {

    public static final int THIN_SHORTS = 1;
    public static final int SHORTS = 2;
    public static final int SUMMER_PANTS = 3;
    public static final int ALL_SEASON = 4;
    public static final int WINTER = 5;
    /** 하의가 아닌 옷 (또는 하의 발열 내의처럼 혼자 입지 않는 옷) */
    public static final int NONE = 0;

    /** 하의 발열 내의를 입으면 범위 전체(하한·상한)를 6° 내린다 */
    public static final int THERMAL_SHIFT = 6;

    // 감점: 추움 = (하한 − 최저) ÷ 3 × 1.5, 더움 = (최고 − 상한) ÷ 3
    static final double DEGREES_PER_STEP = 3;
    static final double COLD_FACTOR = 1.5;

    // 등급 번호 → 하한·상한 (0번 칸은 비워 둔다). 상한 없음은 아주 큰 수로 둔다.
    private static final int[] LOWER = {0, 25, 23, 17, 6, -10};
    private static final int[] UPPER = {0, 1000, 30, 30, 25, 14};
    private static final String[] NAME = {"", "얇은 반바지", "반바지", "여름 긴바지", "사계절 긴바지", "겨울 바지"};
    private static final String[] SHORT_NAME = {"", "한여름", "여름", "여름", "사계절", "겨울"};

    private BottomGrade() {
    }

    /**
     * 세부 종류 + 소재 + 두께 → 등급.
     * 두께를 먼저 보고(사용자가 직접 고른 값), 그다음 소재(린넨·나일론은 얇은 소재)를 본다.
     */
    public static int of(ClothingCatalog.SubType subType, String material, int warmthAdj) {
        if (subType == null || !isPants(subType)) {
            return NONE;
        }
        int adj = ClothingCatalog.clampWarmthAdj(warmthAdj);
        boolean thick = adj == ClothingCatalog.THICK;
        boolean thin = adj == ClothingCatalog.THIN;
        switch (subType.id) {
            case "shorts":
                if (thick) return SHORTS;
                if (thin || "linen".equals(material) || "nylon".equals(material)) return THIN_SHORTS;
                return SHORTS;
            case "cotton_pants":
            case "jeans":
            case "slacks":
                if (thick) return WINTER;
                if (thin || "linen".equals(material)) return SUMMER_PANTS;
                return ALL_SEASON;
            case "sweatpants":
                if (thick) return WINTER;
                if (thin) return SUMMER_PANTS;
                return ALL_SEASON;
            case "fleece_pants":
                return thin ? ALL_SEASON : WINTER;
            default:
                return ALL_SEASON; // 표에 없는 새 하의는 사계절로 본다
        }
    }

    /** 혼자 입는 하의인지 (하의 발열 내의는 바지 안에 받쳐 입기만 한다) */
    public static boolean isPants(ClothingCatalog.SubType subType) {
        return ClothingCatalog.BOTTOM.equals(subType.category) && !subType.underOnly;
    }

    /** 적정 체감 하한. 발열 내의를 입으면 6° 내려간다. */
    public static int lower(int grade, boolean thermal) {
        return LOWER[grade] - (thermal ? THERMAL_SHIFT : 0);
    }

    /** 적정 체감 상한. 상한이 없는 등급(얇은 반바지)은 아주 큰 수. */
    public static int upper(int grade, boolean thermal) {
        return UPPER[grade] - (thermal ? THERMAL_SHIFT : 0);
    }

    public static boolean hasUpper(int grade) {
        return grade != THIN_SHORTS;
    }

    /** "사계절 긴바지" */
    public static String name(int grade) {
        return NAME[grade];
    }

    /** 옷장 목록에 붙이는 짧은 이름: "사계절", "겨울" */
    public static String shortName(int grade) {
        return SHORT_NAME[grade];
    }

    /** "6° ~ 25°", 상한 없으면 "25° 이상" */
    public static String rangeText(int grade) {
        if (!hasUpper(grade)) {
            return LOWER[grade] + "° 이상";
        }
        return LOWER[grade] + "° ~ " + UPPER[grade] + "°";
    }

    /**
     * 하의 감점 (0 이상, 클수록 안 맞음). 체감온도는 W 표처럼 반올림한 정수로 비교한다.
     * 범위 안이면 0. 추운 쪽은 1.5배 (추운 것이 더 불편).
     * 예) 사계절(6°~) 바지로 최저 3° → (6 − 3) ÷ 3 × 1.5 = 1.5
     */
    public static double penalty(int grade, boolean thermal, double minFeels, double maxFeels) {
        return coldPenalty(grade, thermal, minFeels) + hotPenalty(grade, thermal, maxFeels);
    }

    /** 추움 감점 = max(0, 하한 − 최저) ÷ 3 × 1.5. "바지가 조금 추울 수 있어요" 안내에도 쓴다. */
    public static double coldPenalty(int grade, boolean thermal, double minFeels) {
        long min = Math.round(minFeels);
        return Math.max(0, lower(grade, thermal) - min) / DEGREES_PER_STEP * COLD_FACTOR;
    }

    /** 더움 감점 = max(0, 최고 − 상한) ÷ 3. "낮엔 바지가 더울 수 있어요" 안내에도 쓴다. */
    public static double hotPenalty(int grade, boolean thermal, double maxFeels) {
        long max = Math.round(maxFeels);
        return Math.max(0, max - upper(grade, thermal)) / DEGREES_PER_STEP;
    }
}
