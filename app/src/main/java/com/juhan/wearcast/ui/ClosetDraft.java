package com.juhan.wearcast.ui;

/**
 * 첫 실행 세팅 화면의 옷 한 줄 (아직 DB에 저장하기 전의 임시 값).
 * 예) 흰 반팔 티 ×2, 체크됨. 완료를 누르면 count 벌만큼 ClothingItem으로 바꿔 저장한다.
 */
public class ClosetDraft {
    public final String subTypeId;
    /** 색 id. 아직 안 골랐으면 null (MA-1, 가디건, 새로 추가한 옷) */
    public String colorId;
    public String materialId;
    public int count;
    public boolean checked;
    /** 두께: 얇음 −1 / 보통 0 / 두꺼움 +1 (기본 보통) */
    public int warmthAdj = 0;

    public ClosetDraft(String subTypeId, String colorId, String materialId, int count,
                       boolean checked) {
        this.subTypeId = subTypeId;
        this.colorId = colorId;
        this.materialId = materialId;
        this.count = count;
        this.checked = checked;
    }
}
