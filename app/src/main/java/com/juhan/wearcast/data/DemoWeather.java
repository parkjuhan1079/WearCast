package com.juhan.wearcast.data;

import com.juhan.wearcast.data.model.CurrentWeatherResponse;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.data.model.WeatherMain;
import com.juhan.wearcast.data.model.Wind;
import com.juhan.wearcast.util.Clock;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 시연 모드의 "날씨 직접 입력" (기능 11번, 10단계).
 * 입력한 기온·체감·강수확률·풍속·습도로 API 응답과 똑같은 모양(CurrentWeatherResponse + ForecastResponse)을
 * 만든다. 그래서 홈·시간별 날씨·추천·경고 코드는 바꾸지 않고 그대로 이 값으로 동작한다.
 * (12월에도 체감 35°를 넣어 폭염 추천을 보여줄 수 있다)
 *
 * Android 코드가 없어서 JUnit으로 테스트한다. 모든 시간 칸에 같은 값을 넣는다(시연할 때 결과를 예측하기 쉽게).
 */
public final class DemoWeather {

    /** 예보 칸 수: 3시간 × 20칸 = 60시간 → 내일 밤(자정을 넘는 활동 시간 포함)까지 */
    private static final int FORECAST_SLOTS = 20;

    /** 입력값 묶음 */
    public static class Input {
        public final double temp;       // 기온 °C
        public final double feelsLike;  // 체감 °C
        public final int popPercent;    // 강수확률 0~100 %
        public final double wind;       // 풍속 m/s
        public final int humidity;      // 습도 %

        public Input(double temp, double feelsLike, int popPercent, double wind, int humidity) {
            this.temp = temp;
            this.feelsLike = feelsLike;
            this.popPercent = Math.max(0, Math.min(100, popPercent));
            this.wind = Math.max(0, wind);
            this.humidity = Math.max(0, Math.min(100, humidity));
        }

        /** 처음 켰을 때 기본값: 선선한 가을 날씨 */
        public static Input defaults() {
            return new Input(15, 14, 20, 2, 50);
        }
    }

    // ───── 11단계: 입력 칸마다 넣을 수 있는 범위 (화면에서 범위 밖이면 그 칸에 안내를 띄운다) ─────
    // 시연용 입력 검사일 뿐 추천·경고 기준(PLAN 4장)과는 관계없다. 폭염(35°)·한파(−12°) 시연이 들어가도록 넉넉하게 잡았다.
    public static final double TEMP_MIN = -40;
    public static final double TEMP_MAX = 50;
    public static final double PERCENT_MIN = 0;
    public static final double PERCENT_MAX = 100;
    public static final double WIND_MIN = 0;
    public static final double WIND_MAX = 60;

    /** 값이 min~max 안의 보통 숫자인지 (NaN·무한대도 거른다: "NaN"도 Double.parseDouble로 읽히기 때문) */
    public static boolean inRange(double value, double min, double max) {
        return !Double.isNaN(value) && !Double.isInfinite(value) && value >= min && value <= max;
    }

    private DemoWeather() {
    }

    /**
     * @param now  시연 날짜의 지금 시각 (Clock.now(), 날짜 오프셋이 들어간 시각)
     * @param fetchedAtMillis 만든 실제 시각 (10분 캐시 계산은 실제 시간을 쓴다)
     */
    public static WeatherData build(Input input, LocalDateTime now, double lat, double lon,
                                    long fetchedAtMillis) {
        double pop = input.popPercent / 100.0;

        CurrentWeatherResponse current = new CurrentWeatherResponse();
        current.dt = toEpoch(now);
        current.name = "";
        current.main = main(input);
        current.wind = wind(input);
        current.weather = Collections.singletonList(condition(pop));

        // 3시간 예보: 지금 다음의 3시간 단위 정각(0·3·6…시)부터
        ForecastResponse forecast = new ForecastResponse();
        forecast.list = new ArrayList<>();
        LocalDateTime slot = now.truncatedTo(ChronoUnit.HOURS);
        slot = slot.plusHours(3 - slot.getHour() % 3);
        for (int i = 0; i < FORECAST_SLOTS; i++) {
            ForecastResponse.Item item = new ForecastResponse.Item();
            item.dt = toEpoch(slot);
            item.main = main(input);
            item.wind = wind(input);
            item.pop = pop;
            item.weather = Collections.singletonList(condition(pop));
            forecast.list.add(item);
            slot = slot.plusHours(3);
        }
        // 미세먼지(air)는 시연 모드에서 쓰지 않는다 → null (홈에서 미세먼지 카드를 숨긴다)
        return new WeatherData(lat, lon, current, forecast, null, fetchedAtMillis, true);
    }

    /** 한국 시간 → API처럼 UTC 기준 초 */
    private static long toEpoch(LocalDateTime time) {
        return time.atZone(Clock.SEOUL).toEpochSecond();
    }

    private static WeatherMain main(Input input) {
        WeatherMain m = new WeatherMain();
        m.temp = input.temp;
        m.feelsLike = input.feelsLike;
        m.tempMin = input.temp;
        m.tempMax = input.temp;
        m.humidity = input.humidity;
        return m;
    }

    private static Wind wind(Input input) {
        Wind w = new Wind();
        w.speed = input.wind;
        w.gust = null; // 돌풍은 입력받지 않는다 (실제 API에서도 없을 때가 많다)
        return w;
    }

    /** 강수확률 50% 이상: 비(id 500), 30% 이상: 구름 많음(803), 그 밖: 맑음(800) — OpenWeather 날씨 코드 */
    private static WeatherCondition condition(double pop) {
        WeatherCondition c = new WeatherCondition();
        if (pop >= 0.5) {
            c.id = 500;
            c.main = "Rain";
            c.description = "비 (시연)";
            c.icon = "10d";
        } else if (pop >= 0.3) {
            c.id = 803;
            c.main = "Clouds";
            c.description = "구름 많음 (시연)";
            c.icon = "04d";
        } else {
            c.id = 800;
            c.main = "Clear";
            c.description = "맑음 (시연)";
            c.icon = "01d";
        }
        return c;
    }
}
