package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;

/** 다음 날 아침 "어제 뭐 입었어?" / "어제 비 맞았어?" 카드 테스트 (기능 8번, 9단계) */
public class MorningCheckTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 10);
    /** 앱을 쓰기 시작한 날 (어제보다 전) */
    private static final LocalDate FIRST_USE = TODAY.minusDays(5);

    @Test
    public void 어제_기록이_없으면_어제_뭐_입었어_카드() {
        assertEquals(MorningCheck.Card.WHAT_DID_YOU_WEAR,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, false, false, false, false));
    }

    @Test
    public void 외출_안_함이면_카드_숨김() {
        assertEquals(MorningCheck.Card.NONE,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, false, false, true, false));
    }

    @Test
    public void 어제_비_온_날_기록이_있으면_비_맞았어_카드() {
        assertEquals(MorningCheck.Card.DID_IT_RAIN,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, true, true, false, false));
    }

    @Test
    public void 어제_맑은_날_기록이_있으면_카드_없음() {
        assertEquals(MorningCheck.Card.NONE,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, true, false, false, false));
    }

    @Test
    public void 이미_답했으면_카드_숨김() {
        assertEquals(MorningCheck.Card.NONE,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, false, false, false, true));
        assertEquals(MorningCheck.Card.NONE,
                MorningCheck.yesterdayCard(TODAY, FIRST_USE, true, true, false, true));
    }

    @Test
    public void 앱을_쓰기_전날은_묻지_않는다() {
        // 오늘 처음 설치했으면 어제는 앱을 안 쓴 날이다
        assertEquals(MorningCheck.Card.NONE,
                MorningCheck.yesterdayCard(TODAY, TODAY, false, false, false, false));
    }
}
