package com.juhan.wearcast.ui;

/**
 * OpenWeather 아이콘 코드(예: "10d") → 이모지.
 * 이미지 주소를 내려받으려면 별도 라이브러리가 필요해서, 글자(이모지)로 표시한다.
 * 코드 앞 두 자리 = 날씨 종류, 마지막 글자 d/n = 낮/밤.
 */
public final class WeatherIcons {

    private WeatherIcons() {
    }

    public static String emojiFor(String iconCode) {
        if (iconCode == null || iconCode.length() < 2) {
            return "🌡️";
        }
        boolean night = iconCode.endsWith("n");
        switch (iconCode.substring(0, 2)) {
            case "01": return night ? "🌙" : "☀️";   // 맑음
            case "02": return night ? "☁️" : "🌤️";  // 구름 조금
            case "03":                               // 구름 많음
            case "04": return "☁️";                  // 흐림
            case "09": return "🌧️";                 // 소나기
            case "10": return night ? "🌧️" : "🌦️"; // 비
            case "11": return "⛈️";                 // 뇌우
            case "13": return "❄️";                  // 눈
            case "50": return "🌫️";                 // 안개
            default:   return "🌡️";
        }
    }
}
