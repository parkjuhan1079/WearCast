package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 예전에 입은 코디 하나 (착용 기록 1개를 domain에서 쓰기 쉽게 옮긴 것).
 * 신선도 점수(최근에 입은 옷 감점)와 "어제보다 한 단계 두껍게" 안내에 쓴다.
 * 옷이 지워졌거나 그 칸이 비었으면 null.
 */
public class WornOutfit {
    public final LocalDate date;
    public final Garment outer;
    public final Garment mid;
    public final Garment top;
    public final Garment under;
    public final Garment bottom;
    public final Garment bottomUnder;
    public final Garment shoes;
    public final List<Garment> accessories;

    public WornOutfit(LocalDate date, Garment outer, Garment mid, Garment top, Garment under,
                      Garment bottom, Garment bottomUnder, Garment shoes,
                      List<Garment> accessories) {
        this.date = date;
        this.outer = outer;
        this.mid = mid;
        this.top = top;
        this.under = under;
        this.bottom = bottom;
        this.bottomUnder = bottomUnder;
        this.shoes = shoes;
        this.accessories = accessories != null ? accessories : new ArrayList<>();
    }

    /** 상체 보온 합 = 상의 + 받쳐 입기(+1/+2) + 중간 레이어 + 아우터 */
    public int upperWarmth() {
        int sum = OutfitRecommender.underWarmthOf(under);
        if (top != null) sum += top.warmth;
        if (mid != null) sum += mid.warmth;
        if (outer != null) sum += outer.warmth;
        return sum;
    }

    /** 겉으로 보이는 옷(아우터·중간·상의·하의). 신선도 계산에 쓴다. */
    List<Garment> visible() {
        List<Garment> list = new ArrayList<>();
        if (outer != null) list.add(outer);
        if (mid != null) list.add(mid);
        if (top != null) list.add(top);
        if (bottom != null) list.add(bottom);
        return list;
    }

    /** 이 기록에 들어간 모든 옷 (받쳐 입은 옷 포함) */
    List<Garment> all() {
        List<Garment> list = visible();
        if (under != null) list.add(under);
        if (bottomUnder != null) list.add(bottomUnder);
        if (shoes != null) list.add(shoes);
        list.addAll(accessories);
        return list;
    }
}
