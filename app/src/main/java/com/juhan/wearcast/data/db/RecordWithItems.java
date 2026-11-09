package com.juhan.wearcast.data.db;

import androidx.room.Embedded;
import androidx.room.Relation;

import java.util.List;

/**
 * 착용 기록 1개 + 그 기록에 들어간 옷 연결 줄들을 한 번에 읽어 오는 묶음 (표가 아님).
 *
 * @Embedded: WearRecord의 칸들을 그대로 이 객체 안에 담는다.
 * @Relation: 기록의 id와 같은 recordId를 가진 WearRecordItem들을 Room이 자동으로 찾아 items에 넣어 준다.
 * 기록과 옷을 따로 읽으면 둘이 다른 순간의 값이 될 수 있어서, 한 번에 읽는다.
 */
public class RecordWithItems {

    @Embedded
    public WearRecord record;

    @Relation(parentColumn = "id", entityColumn = "recordId")
    public List<WearRecordItem> items;
}
