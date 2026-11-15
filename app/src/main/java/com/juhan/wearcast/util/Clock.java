package com.juhan.wearcast.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 현재 시각을 알려 주는 곳 (한국 시간).
 * 화면(ViewModel)은 LocalDateTime.now()를 직접 부르지 않고 여기서 시각을 받아 domain 로직에 넘긴다.
 *
 * 10단계 시연 모드의 "날짜 하루 넘기기": offsetDays만큼 날짜를 뒤로 민다.
 * 여기 한 곳만 바꾸면 추천·세탁·아침 카드·시간별 날씨가 모두 그 날짜로 동작한다.
 * (오프셋 값은 data/DemoMode가 SharedPreferences에 저장하고, 앱을 켤 때 다시 넣어 준다)
 *
 * ⚠ WeatherRepository의 "10분 안에 다시 부르지 않기"는 실제 시간이어야 하므로
 *   System.currentTimeMillis()를 그대로 쓰고 여기를 거치지 않는다.
 */
public final class Clock {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /**
     * 날짜 오프셋 (일). 0이면 실제 날짜.
     * volatile: 여러 스레드(메인·백그라운드)가 같이 읽어도 항상 최신 값을 보게 한다.
     */
    private static volatile long offsetDays = 0;

    private Clock() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(SEOUL).plusDays(offsetDays);
    }

    public static LocalDate today() {
        return now().toLocalDate();
    }

    public static long getOffsetDays() {
        return offsetDays;
    }

    public static void setOffsetDays(long days) {
        offsetDays = days;
    }
}
