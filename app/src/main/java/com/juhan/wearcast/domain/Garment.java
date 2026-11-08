package com.juhan.wearcast.domain;

/**
 * 코디 추천에 넣는 옷 한 벌 (순수 Java).
 *
 * DB의 ClothingItem은 Room(Android) 클래스라서 domain에서 바로 쓰지 않고,
 * 화면 쪽에서 필요한 값만 옮겨 담아 넘긴다. 그래서 JUnit으로 추천 로직을 테스트할 수 있다.
 */
public class Garment {

    /** 추천에 쓸 수 있는 상태 */
    public enum State {
        CLEAN,       // 사용 가능
        AIRING,      // 환기 중 (냄새 밴 아우터 등): 아우터는 감점하고 쓸 수 있다
        UNAVAILABLE  // 세탁 중·드라이 맡김: 집에 없으니 절대 추천하지 않는다
    }

    /** 세탁 게이지 기준 (PLAN 4.3절): 80% 곧 세탁, 100% 세탁 필요 */
    public static final int GAUGE_SOON = 80;
    public static final int GAUGE_FULL = 100;

    /** DB의 옷 id (같은 옷인지 구별할 때 쓴다) */
    public final long id;
    public final ClothingCatalog.SubType subType;
    public final String color;
    public final String material;
    /** 두께: 얇음 −1 / 보통 0 / 두꺼움 +1 (이름에 "두꺼운" 등을 붙일 때 쓴다) */
    public final int warmthAdj;
    /** 실제 보온 지수 = 세부 종류 보온 지수 + 두께 조정값 (상체 옷만. 하의는 0) */
    public final int warmth;
    /** 하의 등급 1~5 (BottomGrade). 하의가 아니면 0. 저장하지 않고 종류·소재·두께로 계산한다. */
    public final int bottomGrade;
    /** 세탁 게이지 0~100+ (%) */
    public final int gauge;
    public final State state;

    public Garment(long id, ClothingCatalog.SubType subType, String color, String material,
                   int warmthAdj, int gauge, State state) {
        this.id = id;
        this.subType = subType;
        this.color = color;
        this.material = material;
        this.warmthAdj = ClothingCatalog.clampWarmthAdj(warmthAdj);
        this.warmth = ClothingCatalog.warmth(subType, warmthAdj);
        this.bottomGrade = BottomGrade.of(subType, material, warmthAdj);
        this.gauge = gauge;
        this.state = state;
    }

    public String category() {
        return subType.category;
    }

    /** 같은 종류·색·소재·두께면 입었을 때 차이가 없는 "같은 옷"이다. */
    String sameKindKey() {
        return subType.id + "|" + color + "|" + material + "|" + warmthAdj;
    }

    @Override
    public String toString() {
        return subType.id + "(" + color + ", 보온 " + warmth + ", 게이지 " + gauge + "%)";
    }
}
