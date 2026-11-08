package com.juhan.wearcast.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * 간단한 설정값 저장 (SharedPreferences, PLAN 5.3절): 첫 실행 세팅 완료 여부, 기본 활동 시간.
 * 값이 몇 개 안 되고 작아서 Room 대신 SharedPreferences를 쓴다.
 * (LocationHelper의 마지막 위치도 같은 파일 "wearcast_prefs"에 저장된다)
 */
public class AppSettings {

    private static final String PREFS = "wearcast_prefs";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_DEFAULT_START = "default_start";
    private static final String KEY_DEFAULT_END = "default_end";

    /** 기본 활동 시간 기본값 09:00~18:00 (PLAN 3.1절 0번) */
    public static final LocalTime DEFAULT_START = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_END = LocalTime.of(18, 0);

    private final SharedPreferences prefs;

    public AppSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isOnboardingDone() {
        return prefs.getBoolean(KEY_ONBOARDING_DONE, false);
    }

    public void setOnboardingDone() {
        // apply(): 파일 쓰기를 백그라운드에서 해서 화면이 멈추지 않는다.
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply();
    }

    public LocalTime getDefaultStart() {
        return readTime(KEY_DEFAULT_START, DEFAULT_START);
    }

    public LocalTime getDefaultEnd() {
        return readTime(KEY_DEFAULT_END, DEFAULT_END);
    }

    /** 시각은 "09:00" 글자로 저장한다 (LocalTime.toString() 모양). */
    public void setDefaultActivityTime(LocalTime start, LocalTime end) {
        prefs.edit()
                .putString(KEY_DEFAULT_START, start.toString())
                .putString(KEY_DEFAULT_END, end.toString())
                .apply();
    }

    private LocalTime readTime(String key, LocalTime fallback) {
        String text = prefs.getString(key, null);
        if (text == null) {
            return fallback;
        }
        try {
            return LocalTime.parse(text);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
