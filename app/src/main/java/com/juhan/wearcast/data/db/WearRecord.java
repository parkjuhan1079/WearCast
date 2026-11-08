package com.juhan.wearcast.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 착용 기록 하나 = "이날 이 시간에 이 코디를 입었다" (PLAN 5.2절).
 * 어떤 옷을 입었는지는 WearRecordItem에 따로 저장한다 (한 기록에 옷 여러 벌).
 * 하루에 여러 번 갈아입으면 seq(하루 순번)를 1, 2 … 로 늘려 기록을 여러 개 만든다.
 */
@Entity(tableName = "wear_record",
        indices = {@Index(value = {"date", "seq"}, unique = true)})
public class WearRecord {

    @PrimaryKey(autoGenerate = true)
    public long id;

    /** 입은 날 "2026-11-08" */
    @NonNull
    public String date = "";

    /** 하루 순번 (1부터) */
    public int seq = 1;

    /** 활동 시작·끝 "09:00" */
    public String startTime;
    public String endTime;

    /** 그날 활동 중 최고 체감온도 (세탁 게이지 기온 가중치에 쓴다) */
    public double maxFeels;

    /** "땀 많이 흘림" */
    public boolean sweaty;

    /** 비 온 날 */
    public boolean rainy;
}
