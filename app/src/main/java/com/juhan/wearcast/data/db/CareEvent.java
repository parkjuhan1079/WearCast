package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 냄새·오염 기록 (PLAN 5.2절, 4.4절). 예) 11월 8일 패딩에 "냄새 뱀".
 * resolved: 다음 날 "냄새 빠졌어?"에서 빠졌다고 하거나 세탁하면 true.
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
}
