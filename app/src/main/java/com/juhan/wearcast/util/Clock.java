package com.juhan.wearcast.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 현재 시각을 알려 주는 곳 (한국 시간).
 * 화면(ViewModel)은 LocalDateTime.now()를 직접 부르지 않고 여기서 시각을 받아 domain 로직에 넘긴다.
 * 10단계 시연 모드에서 "날짜 하루 넘기기"를 여기에 넣으면 추천·세탁 계산이 모두 그 날짜로 바뀐다.
 */
public final class Clock {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private Clock() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(SEOUL);
    }

    public static LocalDate today() {
        return now().toLocalDate();
    }
}
