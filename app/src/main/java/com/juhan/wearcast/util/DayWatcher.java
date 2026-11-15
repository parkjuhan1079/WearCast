package com.juhan.wearcast.util;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * "오늘 날짜"를 LiveData로 알려 주는 곳 (11단계).
 * 앱을 켜 둔 채 자정이 지나거나, 다음 날 다시 열거나, 시연 모드에서 날짜를 넘기면 값이 바뀐다.
 * 홈·오늘의 코디·옷장·세탁 화면이 이 값을 관찰하다가 바뀌면 새 날짜 기준으로 다시 계산한다.
 *
 * 날짜를 확인하는 시점(check)은 MainActivity(화면이 다시 보일 때, 자정 타이머)와
 * DemoMode(날짜 넘기기·켜기·끄기)가 정한다.
 * ⚠ check()는 메인 스레드에서 부른다 (setValue 사용).
 */
public final class DayWatcher {

    private static final MutableLiveData<LocalDate> today = new MutableLiveData<>(Clock.today());

    private DayWatcher() {
    }

    public static LiveData<LocalDate> getToday() {
        return today;
    }

    /** 지금 날짜(Clock.today())가 마지막으로 알린 날짜와 다르면 새 날짜를 알린다. */
    public static void check() {
        LocalDate now = Clock.today();
        if (!now.equals(today.getValue())) {
            today.setValue(now);
        }
    }

    /** 다음 자정(Clock 기준)까지 남은 시간(ms). 자정 타이머에 쓴다. */
    public static long millisUntilMidnight() {
        LocalDateTime now = Clock.now();
        LocalDateTime midnight = now.toLocalDate().plusDays(1).atStartOfDay();
        return Duration.between(now, midnight).toMillis();
    }
}
