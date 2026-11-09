package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/**
 * 착용 기록과 옷을 잇는 표 (PLAN 5.2절).
 * 기록 1개에 옷이 여러 벌이고, 옷 1벌도 여러 기록에 나오므로 따로 표를 둔다.
 *
 * primaryKeys: (기록 id, 옷 id) 두 칸을 합쳐서 한 줄을 구별한다 → 같은 기록에 같은 옷이 두 번 들어가지 않는다.
 * ForeignKey + CASCADE: 기록이나 옷을 지우면 이 표의 연결 줄도 자동으로 같이 지워진다.
 */
@Entity(tableName = "wear_record_item",
        primaryKeys = {"recordId", "itemId"},
        foreignKeys = {
                @ForeignKey(entity = WearRecord.class, parentColumns = "id",
                        childColumns = "recordId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = ClothingItem.class, parentColumns = "id",
                        childColumns = "itemId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index("itemId")})
public class WearRecordItem {

    // 코디 안에서 이 옷의 역할. INNER(받쳐 입은 옷)가 있으면 겉 상의는 "받쳐 입음"으로 본다.
    public static final String ROLE_OUTER = "OUTER";
    public static final String ROLE_MID = "MID";
    public static final String ROLE_TOP = "TOP";
    public static final String ROLE_INNER = "INNER";
    public static final String ROLE_BOTTOM = "BOTTOM";
    /** 바지 안에 받쳐 입은 하의 발열 내의 (INNER와 나눠야 "겉 상의를 받쳐 입음"을 바르게 판단한다) */
    public static final String ROLE_BOTTOM_INNER = "BOTTOM_INNER";
    public static final String ROLE_SHOES = "SHOES";
    public static final String ROLE_ACC = "ACC";

    public long recordId;

    public long itemId;

    @NonNull
    public String role = ROLE_TOP;
}
