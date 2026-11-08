package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * 옷 한 벌 (PLAN 5.2절). 같은 옷이 여러 벌이면 한 벌마다 한 줄씩 저장하고, 화면에서 묶어서 보여준다.
 *
 * @Entity: 이 클래스가 DB의 표(테이블) 하나가 된다. 필드 하나 = 칸(column) 하나.
 * 날짜는 "2026-11-08" 같은 글자로 저장한다 (LocalDate.toString() / LocalDate.parse()).
 */
@Entity(tableName = "clothing_item")
public class ClothingItem {

    // 상태 (곧 세탁·세탁 필요는 저장하지 않고 게이지로 계산한다)
    public static final String STATUS_AVAILABLE = "AVAILABLE";   // 사용 가능
    public static final String STATUS_WASHING = "WASHING";       // 세탁 중
    public static final String STATUS_DRY_CLEANING = "DRY_CLEANING"; // 드라이 맡김
    public static final String STATUS_AIRING = "AIRING";         // 환기 중

    /** autoGenerate: 새 옷을 넣을 때 1, 2, 3 … 번호를 DB가 자동으로 붙인다. */
    @PrimaryKey(autoGenerate = true)
    public long id;

    /** 대분류: OUTER / TOP / BOTTOM / SHOES / ACC */
    @NonNull
    public String category = "";

    /** 세부 종류 id (clothing_catalog.json의 subTypes[].id, 예: "padding") */
    @NonNull
    public String subType = "";

    /** 색 id (예: "black", "light_denim") */
    @NonNull
    public String color = "";

    /** 소재 id (예: "cotton", "cashmere") */
    @NonNull
    public String material = "";

    /** 세탁 방법: MACHINE / WOOL / HAND / DRY / NONE. 소재에서 자동으로 정하지만 사용자가 바꿀 수 있다. */
    @NonNull
    public String washMethod = "";

    /** 보온 지수 조정값 (−1, 0, +1). 실제 보온 = 세부 종류 보온 지수 + warmthAdj */
    public int warmthAdj;

    /** 권장 착용 횟수 (0이면 세탁 관리 안 함) */
    public int wearLimit;

    /** 게이지 수동 보정값 (%). "아직 괜찮아"·"게이지 조정"에서 쓴다 (8단계). */
    public double gaugeOffset;

    @NonNull
    public String status = STATUS_AVAILABLE;

    /** status가 바뀐 날 (세탁 중 기간·환기 중 계산용). 없으면 null. */
    public String statusDate;

    /** 마지막으로 세탁한 날. 이날 이후의 착용 기록으로 게이지를 계산한다. 없으면 null. */
    public String lastWashDate;

    public String memo;
}
