package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 냄새·오염 기록 (PLAN 5.2절, 4.4절). 예) 11월 8일 패딩에 "냄새 뱀".
 * resolved: 다음 날 "냄새 빠졌어?"에서 빠졌다고 하면 true.
 * 세탁하면 따로 바꾸지 않아도 된다: 게이지처럼 "마지막 세탁 이후"의 기록만 계산에 쓰기 때문이다.
 *
 * 착용 기록(WearRecord)과 직접 연결되어 있지 않고 "그날(date) 그 옷(itemId)"으로 찾는다.
 */
@Entity(tableName = "care_event",
        foreignKeys = @ForeignKey(entity = ClothingItem.class, parentColumns = "id",
                childColumns = "itemId", onDelete = ForeignKey.CASCADE),
        indices = {@Index("itemId")})
public class CareEvent {

    public static final String TYPE_SMELL = "SMELL"; // 냄새 뱀
    public static final String TYPE_RAIN = "RAIN";   // 비 맞음
    public static final String TYPE_SWEAT = "SWEAT"; // 땀 많이 흘림
    public static final String TYPE_STAIN = "STAIN"; // 얼룩

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String date = "";

    public long itemId;

    @NonNull
    public String type = TYPE_SMELL;

    public boolean resolved;

    /**
     * 냄새: 마지막으로 "아직 남아"라고 답한 날 (9단계에서 추가한 칸, DB version 2).
     * 냄새 밴 날로부터 2일 넘게 남으면 세탁 필요가 된다. 한 번도 안 답했으면 null.
     */
    public String checkDate;
}
