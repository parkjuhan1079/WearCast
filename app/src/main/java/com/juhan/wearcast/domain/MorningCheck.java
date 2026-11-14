package com.juhan.wearcast.domain;

import java.time.LocalDate;

/**
 * 다음 날 아침 카드 (기능 8번, PLAN 4.4절 "냄새·비 기록을 깜빡함").
 * 홈에서 어제 기록을 보고, 어떤 카드를 보여줄지 정한다. 순수 Java라서 JUnit으로 테스트한다.
 */
public final class MorningCheck {

    public enum Card {
        NONE,              // 카드 없음
        WHAT_DID_YOU_WEAR, // "어제 뭐 입었어?" (냄새·비 여부도 함께 질문)
        DID_IT_RAIN        // "어제 비 맞았어?" (비 온 날 입은 기록이 있을 때)
    }

    private MorningCheck() {
    }

    /**
     * 어제에 대해 어떤 카드를 보여줄지.
     *
     * @param today          오늘 (util/Clock.today())
     * @param firstUseDate   앱을 쓰기 시작한 날. 어제가 그 전이면 묻지 않는다. 모르면 null
     * @param hasRecords     어제 착용 기록이 있음
     * @param anyRainy       어제 기록 중 rainy(그날 강수확률 50% 이상)가 있음
     * @param stayedHome     어제 "외출 안 함"을 눌렀음
     * @param answered       어제에 대한 카드에 이미 답했음 (기록함·답함·닫음)
     */
    public static Card yesterdayCard(LocalDate today, LocalDate firstUseDate, boolean hasRecords,
                                     boolean anyRainy, boolean stayedHome, boolean answered) {
        if (answered) {
            return Card.NONE;
        }
        LocalDate yesterday = today.minusDays(1);
        if (firstUseDate != null && yesterday.isBefore(firstUseDate)) {
            return Card.NONE; // 앱을 쓰기 전날
        }
        if (!hasRecords) {
            return stayedHome ? Card.NONE : Card.WHAT_DID_YOU_WEAR;
        }
        return anyRainy ? Card.DID_IT_RAIN : Card.NONE;
    }
}
