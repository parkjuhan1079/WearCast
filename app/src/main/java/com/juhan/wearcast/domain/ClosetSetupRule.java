package com.juhan.wearcast.domain;

/**
 * 첫 실행 세팅을 끝낼 수 있는지 정하는 규칙 (PLAN 3.1절 0번).
 * 코디를 하나라도 만들려면 상의 2벌·하의 1벌은 있어야 한다.
 * 발열 내의처럼 "받쳐 입기 전용" 옷은 혼자 상의가 될 수 없어서 상의 수에 넣지 않는다.
 */
public final class ClosetSetupRule {

    public static final int MIN_TOPS = 2;
    public static final int MIN_BOTTOMS = 1;

    private ClosetSetupRule() {
    }

    /** 이 옷이 "상의 2벌" 계산에 들어가는지 */
    public static boolean countsAsTop(ClothingCatalog.SubType subType) {
        return ClothingCatalog.TOP.equals(subType.category) && !subType.underOnly;
    }

    public static boolean countsAsBottom(ClothingCatalog.SubType subType) {
        return BottomGrade.isPants(subType); // 하의 발열 내의는 혼자 못 입으니 빼고 센다
    }

    public static boolean isEnough(int tops, int bottoms) {
        return tops >= MIN_TOPS && bottoms >= MIN_BOTTOMS;
    }
}
