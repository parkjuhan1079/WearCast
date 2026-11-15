package com.juhan.wearcast.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;

/**
 * 간단한 설정값 저장 (SharedPreferences, PLAN 5.3절): 첫 실행 세팅 완료 여부, 기본 활동 시간,
 * "외출 안 함"한 날짜, 아침 카드에 답한 날.
 * 값이 몇 개 안 되고 작아서 Room 대신 SharedPreferences를 쓴다.
 * (LocationHelper의 마지막 위치도 같은 파일 "wearcast_prefs"에 저장된다)
 */
public class AppSettings {

    /** 설정 파일 이름 (시연 모드 스냅샷·백업 규칙에서도 쓴다) */
    public static final String PREFS = "wearcast_prefs";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_DEFAULT_START = "default_start";
    private static final String KEY_DEFAULT_END = "default_end";

    /** 기본 활동 시간 기본값 09:00~18:00 (PLAN 3.1절 0번) */
    public static final LocalTime DEFAULT_START = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_END = LocalTime.of(18, 0);

    // 9단계: "외출 안 함"한 날짜들, 아침 카드에 답한 날, 앱을 쓰기 시작한 날
    private static final String KEY_STAY_HOME_DATES = "stay_home_dates";
    private static final String KEY_CARD_ANSWERED_FOR = "card_answered_for";
    private static final String KEY_FIRST_USE_DATE = "first_use_date";
    /** "외출 안 함" 날짜는 최근 이만큼만 남긴다 (끝없이 쌓이지 않게) */
    private static final int STAY_HOME_KEEP_DAYS = 30;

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

    // ─────────────────────────── 9단계: 외출 안 함 · 아침 카드 ───────────────────────────

    /** 이날 "외출 안 함"을 눌렀는지 */
    public boolean isStayHome(LocalDate date) {
        return prefs.getStringSet(KEY_STAY_HOME_DATES, new HashSet<>()).contains(date.toString());
    }

    /**
     * "외출 안 함" 켜기/끄기. 날짜를 "2026-11-08" 글자 묶음(StringSet)으로 저장한다.
     * getStringSet이 돌려준 묶음은 직접 고치면 안 되므로 새 HashSet에 복사해서 고친다.
     */
    public void setStayHome(LocalDate date, boolean stayHome) {
        Set<String> dates = new HashSet<>(prefs.getStringSet(KEY_STAY_HOME_DATES, new HashSet<>()));
        if (stayHome) {
            dates.add(date.toString());
        } else {
            dates.remove(date.toString());
        }
        // 오래된 날짜는 지운다 ("yyyy-MM-dd"는 글자 순서 = 날짜 순서)
        String oldest = date.minusDays(STAY_HOME_KEEP_DAYS).toString();
        dates.removeIf(d -> d.compareTo(oldest) < 0);
        prefs.edit().putStringSet(KEY_STAY_HOME_DATES, dates).apply();
    }

    /** 이날에 대한 아침 카드("어제 뭐 입었어?"·"어제 비 맞았어?")에 이미 답했는지 */
    public boolean isCardAnswered(LocalDate day) {
        return day.toString().equals(prefs.getString(KEY_CARD_ANSWERED_FOR, null));
    }

    public void setCardAnswered(LocalDate day) {
        prefs.edit().putString(KEY_CARD_ANSWERED_FOR, day.toString()).apply();
    }

    /** 시연 모드 샘플 기록: 아침 카드를 다시 볼 수 있게 "답함" 표시를 지운다 */
    public void clearCardAnswered() {
        prefs.edit().remove(KEY_CARD_ANSWERED_FOR).apply();
    }

    /** 시연 모드 샘플 기록: 지난 기록이 있는 날부터 앱을 쓴 것으로 바꾼다 */
    public void setFirstUseDate(LocalDate date) {
        prefs.edit().putString(KEY_FIRST_USE_DATE, date.toString()).apply();
    }

    /**
     * 앱을 쓰기 시작한 날. 처음 부를 때 today를 저장한다.
     * (설치한 날 "어제 뭐 입었어?"를 묻지 않기 위해 쓴다)
     */
    public LocalDate getFirstUseDate(LocalDate today) {
        String text = prefs.getString(KEY_FIRST_USE_DATE, null);
        if (text != null) {
            try {
                return LocalDate.parse(text);
            } catch (DateTimeParseException e) {
                // 아래에서 다시 저장
            }
        }
        prefs.edit().putString(KEY_FIRST_USE_DATE, today.toString()).apply();
        return today;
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
