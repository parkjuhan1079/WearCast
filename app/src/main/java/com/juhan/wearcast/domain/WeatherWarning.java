package com.juhan.wearcast.domain;

/**
 * 날씨 경고 하나 (PLAN.md 4.6절).
 * badge = 홈 화면 배지에 쓰는 짧은 글자, message = 그 아래에 쓰는 안내 문장.
 */
public class WeatherWarning {

    public enum Type {
        DAILY_RANGE,     // 하루 일교차 10° 이상
        ACTIVITY_RANGE,  // 활동 중 기온 차 8° 이상
        SHARP_DROP,      // 3시간 안에 5° 이상 하강
        RAIN,            // 강수확률 50% 이상
        WIND,            // 풍속 7m/s 이상 또는 돌풍 10m/s 이상
        DUST,            // 미세먼지 나쁨 이상
        HEAT,            // 체감 33° 이상
        COLD             // 체감 −10° 이하
    }

    public final Type type;
    public final String badge;
    public final String message;

    public WeatherWarning(Type type, String badge, String message) {
        this.type = type;
        this.badge = badge;
        this.message = message;
    }

    @Override
    public String toString() {
        return type + ": " + message;
    }
}
