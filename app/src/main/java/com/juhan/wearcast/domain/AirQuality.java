package com.juhan.wearcast.domain;

/**
 * 미세먼지 한국 예보 등급 계산 (PLAN.md 7장).
 * OpenWeather의 aqi(1~5)는 한국 기준과 달라서 쓰지 않고 수치로 직접 계산한다.
 *
 *            좋음     보통      나쁨       매우 나쁨
 *  PM10      0~30    31~80     81~150     151 이상
 *  PM2.5     0~15    16~35     36~75      76 이상
 *
 * PM10과 PM2.5 중 더 나쁜 등급을 최종 등급으로 쓴다.
 * Android 코드가 없는 순수 Java라서 JUnit으로 테스트할 수 있다.
 */
public final class AirQuality {

    /** 등급. ordinal()이 클수록 나쁘다. */
    public enum Grade {
        GOOD("좋음"),
        NORMAL("보통"),
        BAD("나쁨"),
        VERY_BAD("매우 나쁨");

        public final String label;

        Grade(String label) {
            this.label = label;
        }
    }

    private AirQuality() {
    }

    /** PM10(μg/m³) 등급. 한국 기준은 정수 농도라서 반올림한 뒤 비교한다. */
    public static Grade gradePm10(double pm10) {
        long value = Math.round(pm10);
        if (value <= 30) return Grade.GOOD;
        if (value <= 80) return Grade.NORMAL;
        if (value <= 150) return Grade.BAD;
        return Grade.VERY_BAD;
    }

    /** PM2.5(μg/m³) 등급. */
    public static Grade gradePm25(double pm25) {
        long value = Math.round(pm25);
        if (value <= 15) return Grade.GOOD;
        if (value <= 35) return Grade.NORMAL;
        if (value <= 75) return Grade.BAD;
        return Grade.VERY_BAD;
    }

    /** 둘 중 더 나쁜 등급. */
    public static Grade overall(double pm10, double pm25) {
        Grade a = gradePm10(pm10);
        Grade b = gradePm25(pm25);
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
