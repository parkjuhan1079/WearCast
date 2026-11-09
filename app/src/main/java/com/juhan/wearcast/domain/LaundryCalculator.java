package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 세탁 게이지·상태·빨래 날 추천 (PLAN 4.3절). 순수 Java라서 JUnit으로 테스트한다.
 *
 * 게이지는 DB에 저장하지 않는다. "마지막 세탁일 다음 날부터 오늘까지의 착용 기록"을 받아서 매번 계산한다.
 * 그래서 착용 기록을 고치거나 지우면 다시 계산만 하면 게이지가 저절로 맞게 바뀐다.
 * 사용자가 손으로 바꾼 값("아직 괜찮아", "게이지 조정")만 보정값(gaugeOffset)으로 저장해 더한다.
 *
 * 오늘 날짜는 기기 시계를 직접 읽지 않고 파라미터로 받는다 (화면에서는 util/Clock.today()를 넘긴다).
 */
public final class LaundryCalculator {

    // DB(ClothingItem.status)에 저장되는 상태 글자. 곧 세탁·세탁 필요는 저장하지 않고 게이지로 계산한다.
    public static final String STORED_AVAILABLE = "AVAILABLE";
    public static final String STORED_WASHING = "WASHING";
    public static final String STORED_DRY_CLEANING = "DRY_CLEANING";
    public static final String STORED_AIRING = "AIRING";

    // 착용 기록에서 이 옷의 역할 (WearRecordItem.role과 같은 글자)
    public static final String ROLE_OUTER = "OUTER";
    public static final String ROLE_MID = "MID";
    public static final String ROLE_TOP = "TOP";
    public static final String ROLE_INNER = "INNER";
    public static final String ROLE_BOTTOM = "BOTTOM";
    public static final String ROLE_BOTTOM_INNER = "BOTTOM_INNER";
    public static final String ROLE_SHOES = "SHOES";
    public static final String ROLE_ACC = "ACC";

    // 세탁 방법 (clothing_catalog.json의 washMethods)
    public static final String WASH_MACHINE = "MACHINE";
    public static final String WASH_WOOL = "WOOL";
    public static final String WASH_HAND = "HAND";
    public static final String WASH_DRY = "DRY";

    /** 곧 세탁 80%, 세탁 필요 100% */
    public static final int GAUGE_SOON = Garment.GAUGE_SOON;
    public static final int GAUGE_FULL = Garment.GAUGE_FULL;
    /** "아직 괜찮아"를 누르면 게이지를 70%로 */
    public static final int STILL_OK_GAUGE = 70;
    /** 습도가 이 이상이면 잘 안 마른다 (세탁 중 +1일, 빨래 날 "건조가 어려워요") */
    public static final int HUMID = 80;
    /** 강수확률이 이 이상이면 비 오는 날로 본다 */
    public static final double RAINY_POP = 0.5;

    /** 화면에 보여줄 세탁 상태 */
    public enum Status {
        CLEAN,         // 깨끗함 (80% 미만)
        SOON,          // 곧 세탁 (80% 이상)
        NEEDS_WASH,    // 세탁 필요 (100%, 추천에서 뺀다)
        WASHING,       // 세탁 중 (마르는 중)
        DRY_CLEANING,  // 드라이 맡김 ("찾아옴"까지)
        AIRING,        // 환기 중 (9단계)
        NOT_MANAGED    // 신발·액세서리: 세탁 관리 안 함
    }

    /** 계산에 필요한 옷 정보 (DB의 ClothingItem에서 필요한 값만 옮긴 것) */
    public static class Item {
        public final ClothingCatalog.SubType subType;
        /** 권장 착용 횟수 (소재별). 0이면 세탁 관리 안 함 */
        public final int wearLimit;
        public final String washMethod;
        /** 수동 보정값 (%) */
        public final double gaugeOffset;
        /** 저장된 상태 STORED_* */
        public final String storedStatus;
        /** 상태가 바뀐 날 ("세탁하기"를 누른 날). 없으면 null */
        public final LocalDate statusDate;
        /** 마지막 세탁일. 없으면 null (= 처음부터 모든 기록을 센다) */
        public final LocalDate lastWashDate;

        public Item(ClothingCatalog.SubType subType, int wearLimit, String washMethod,
                    double gaugeOffset, String storedStatus, LocalDate statusDate,
                    LocalDate lastWashDate) {
            this.subType = subType;
            this.wearLimit = wearLimit;
            this.washMethod = washMethod;
            this.gaugeOffset = gaugeOffset;
            this.storedStatus = storedStatus != null ? storedStatus : STORED_AVAILABLE;
            this.statusDate = statusDate;
            this.lastWashDate = lastWashDate;
        }

        String category() {
            return subType != null ? subType.category : "";
        }
    }

    /**
     * 이 옷을 한 번 입은 기록 (착용 기록 1개에서 이 옷에 해당하는 부분).
     * withInner / withBottomInner는 "그 기록에 받쳐 입은 옷이 있었는지"로, 화면 쪽에서 채워 준다.
     */
    public static class Wear {
        public final LocalDate date;
        public final String role;
        /** 그날 활동 중 최고 체감 */
        public final double maxFeels;
        /** "땀 많이 흘림" */
        public final boolean sweaty;
        /** 같은 기록에 받쳐 입은 상의(티·발열 내의, role INNER)가 있었음 */
        public final boolean withInner;
        /** 같은 기록에 하의 발열 내의(role BOTTOM_INNER)가 있었음 */
        public final boolean withBottomInner;

        public Wear(LocalDate date, String role, double maxFeels, boolean sweaty,
                    boolean withInner, boolean withBottomInner) {
            this.date = date;
            this.role = role;
            this.maxFeels = maxFeels;
            this.sweaty = sweaty;
            this.withInner = withInner;
            this.withBottomInner = withBottomInner;
        }
    }

    /** 계산 결과: 게이지(0~100)와 상태 */
    public static class Result {
        public final Item item;
        public final int gauge;
        public final Status status;
        /** 세탁 중이면 깨끗해지는 날. 아니면 null */
        public final LocalDate readyDate;

        public Result(Item item, int gauge, Status status, LocalDate readyDate) {
            this.item = item;
            this.gauge = gauge;
            this.status = status;
            this.readyDate = readyDate;
        }

        /** 지금 입을 수 있는지 (깨끗함·곧 세탁) */
        public boolean isWearable() {
            return status == Status.CLEAN || status == Status.SOON;
        }
    }

    /** 빨래 날 추천에 쓰는 하루 날씨 (예보) */
    public static class DayWeather {
        public final LocalDate date;
        /** 그날 최대 강수확률 0~1 */
        public final double maxPop;
        /** 그날 평균 습도 % */
        public final int humidity;

        public DayWeather(LocalDate date, double maxPop, int humidity) {
            this.date = date;
            this.maxPop = maxPop;
            this.humidity = humidity;
        }
    }

    /** 빨래 날 추천 결과 */
    public static class Advice {
        /** "오늘 빨래 추천" */
        public final boolean washToday;
        /** 왜 추천하는지 (화면에 한 줄씩) */
        public final List<String> reasons;
        /** 비·습도 때문에 오늘은 잘 안 마름 */
        public final boolean hardToDry;
        /** 건조가 어려울 때, 예보에서 찾은 건조하기 좋은 다음 날. 못 찾으면 null */
        public final LocalDate nextDryDay;

        public Advice(boolean washToday, List<String> reasons, boolean hardToDry,
                      LocalDate nextDryDay) {
            this.washToday = washToday;
            this.reasons = reasons;
            this.hardToDry = hardToDry;
            this.nextDryDay = nextDryDay;
        }
    }

    private LaundryCalculator() {
    }

    // ═════════════════════════════ 게이지 ═════════════════════════════

    /**
     * 보정값을 더하기 전의 게이지 (%). 100을 넘을 수 있다.
     * 마지막 세탁일 "다음 날"부터 오늘까지의 기록만 센다.
     * (세탁하기를 누른 날 입은 기록은 세탁 전에 입은 것으로 본다. 내일 코디처럼 앞날의 기록은 아직 안 입었으므로 뺀다)
     */
    public static double rawGauge(Item item, List<Wear> wears, LocalDate today) {
        if (item.wearLimit <= 0 || wears == null) {
            return 0;
        }
        double sum = 0;
        for (Wear w : wears) {
            if (w == null || w.date == null) {
                continue;
            }
            if (item.lastWashDate != null && !w.date.isAfter(item.lastWashDate)) {
                continue; // 세탁 전에 입음
            }
            if (w.date.isAfter(today)) {
                continue; // 아직 안 입음
            }
            if (needsWashAtOnce(item, w)) {
                // 폭염·땀: 한 번에 세탁 필요. 지금까지 쌓인 값과 상관없이 최소 100%
                sum = Math.max(sum + 100.0 / item.wearLimit, GAUGE_FULL);
            } else {
                sum += 100.0 / item.wearLimit * weight(item, w);
            }
        }
        return sum;
    }

    /** 화면에 보여줄 게이지 0~100 (%) = 착용 기록 + 보정값 */
    public static int gauge(Item item, List<Wear> wears, LocalDate today) {
        if (item.wearLimit <= 0) {
            return 0;
        }
        double value = rawGauge(item, wears, today) + item.gaugeOffset;
        // 1e-6을 더하는 이유: 100/3 × 0.5 × 6 같은 계산이 소수 오차로 99.9999…가 되는 것을 막는다.
        int percent = (int) Math.floor(value + 1e-6);
        return Math.max(0, Math.min(GAUGE_FULL, percent));
    }

    /**
     * 게이지를 target(%)으로 만들려면 보정값을 얼마로 저장해야 하는지.
     * "아직 괜찮아"(70%)와 "게이지 조정"(사용자가 고른 값)에 쓴다.
     */
    public static double offsetFor(int target, Item item, List<Wear> wears, LocalDate today) {
        return target - rawGauge(item, wears, today);
    }

    /** 한 번 입으면 바로 세탁 필요한 경우: 상의·하의 33° 이상, 땀 많이(상의·하의·중간 레이어) */
    private static boolean needsWashAtOnce(Item item, Wear w) {
        boolean skin = touchesSkin(item);
        if (w.sweaty && (skin || ROLE_MID.equals(w.role))) {
            return true;
        }
        return skin && feels(w) >= 33;
    }

    /**
     * 한 번 입을 때의 가중치 (PLAN 4.3절 가중치 표).
     * - 상의·하의: 25~32° ×2, 24° 이하 ×1
     * - 아우터·중간 레이어: 10° 미만 ×0.7
     * - 받쳐 입음 ×0.5: 안에 티·발열 내의를 입은 겉 상의(맨투맨·후드티·니트),
     *   하의 발열 내의를 받쳐 입은 날의 바지
     */
    static double weight(Item item, Wear w) {
        double weight = 1;
        int feels = feels(w);
        if (touchesSkin(item)) {
            if (feels >= 25) {
                weight *= 2;
            }
        } else if (ClothingCatalog.OUTER.equals(item.category())) {
            if (feels < 10) {
                weight *= 0.7;
            }
        }
        if (ROLE_TOP.equals(w.role) && w.withInner && isLayerableTop(item)) {
            weight *= 0.5;
        }
        if (ROLE_BOTTOM.equals(w.role) && w.withBottomInner) {
            weight *= 0.5;
        }
        return weight;
    }

    /** 피부에 바로 닿는 옷: 상의·하의 (받쳐 입는 티·발열 내의 포함) */
    private static boolean touchesSkin(Item item) {
        String category = item.category();
        return ClothingCatalog.TOP.equals(category) || ClothingCatalog.BOTTOM.equals(category);
    }

    /** 안에 받쳐 입을 수 있는 겉 상의: 맨투맨·후드티(WHEN_COLD), 니트(ALWAYS) */
    private static boolean isLayerableTop(Item item) {
        return item.subType != null && item.subType.layerUnder != null
                && !ClothingCatalog.LAYER_NEVER.equals(item.subType.layerUnder);
    }

    /** 체감은 W(T) 표처럼 반올림한 정수로 구간을 정한다 (32.6° → 33° → 폭염) */
    private static int feels(Wear w) {
        return (int) Math.round(w.maxFeels);
    }

    // ═════════════════════════════ 상태 ═════════════════════════════

    /**
     * 게이지와 상태를 함께 계산한다.
     *
     * @param washDayHumidity "세탁하기"를 누른 날(statusDate)의 습도. 모르면 null (+1일 하지 않음)
     */
    public static Result evaluate(Item item, List<Wear> wears, LocalDate today,
                                  Integer washDayHumidity) {
        if (item.wearLimit <= 0) {
            return new Result(item, 0, Status.NOT_MANAGED, null);
        }
        int gauge = gauge(item, wears, today);
        switch (item.storedStatus) {
            case STORED_DRY_CLEANING:
                return new Result(item, gauge, Status.DRY_CLEANING, null);
            case STORED_AIRING:
                return new Result(item, gauge, Status.AIRING, null);
            case STORED_WASHING:
                LocalDate ready = readyDate(item, washDayHumidity);
                if (ready != null && today.isBefore(ready)) {
                    return new Result(item, gauge, Status.WASHING, ready);
                }
                break; // 다 말랐다 → 게이지로 상태를 정한다 (DB 값은 그대로 두고 계산만 한다)
            default:
                break;
        }
        return new Result(item, gauge, statusOf(gauge), null);
    }

    /** 게이지 → 깨끗함 / 곧 세탁 / 세탁 필요 */
    public static Status statusOf(int gauge) {
        if (gauge >= GAUGE_FULL) return Status.NEEDS_WASH;
        if (gauge >= GAUGE_SOON) return Status.SOON;
        return Status.CLEAN;
    }

    /** 세탁 중인 옷이 깨끗해지는 날. 세탁일을 모르면 null (바로 깨끗한 것으로 본다) */
    public static LocalDate readyDate(Item item, Integer washDayHumidity) {
        if (item.statusDate == null) {
            return null;
        }
        return item.statusDate.plusDays(dryingDays(item, washDayHumidity));
    }

    /**
     * 세탁 중 기간 (일): 세탁기 1일, 울·손세탁·패딩 2일, 습도 80% 이상이면 +1일.
     * 드라이는 "찾아옴"을 누를 때까지라서 여기서 계산하지 않는다(0).
     */
    public static int dryingDays(Item item, Integer humidity) {
        int days;
        if (WASH_DRY.equals(item.washMethod)) {
            return 0;
        } else if (isPadding(item) || WASH_WOOL.equals(item.washMethod)
                || WASH_HAND.equals(item.washMethod)) {
            days = 2;
        } else {
            days = 1;
        }
        if (humidity != null && humidity >= HUMID) {
            days++;
        }
        return days;
    }

    private static boolean isPadding(Item item) {
        return item.subType != null
                && ("padding".equals(item.subType.id) || "long_padding".equals(item.subType.id));
    }

    /** "세탁하기"를 누르면 저장할 상태: 드라이면 드라이 맡김, 아니면 세탁 중 */
    public static String storedStatusAfterWash(String washMethod) {
        return WASH_DRY.equals(washMethod) ? STORED_DRY_CLEANING : STORED_WASHING;
    }

    // ═════════════════════════════ 빨래 날 추천 ═════════════════════════════

    /**
     * 빨래 날 추천 (PLAN 4.3절).
     * - 깨끗한 티 2장 이하(빨 티가 있을 때) 또는 세탁기로 빨 옷 6벌 이상 → "오늘 빨래 추천"
     * - 오늘 비가 오거나 습도 80% 이상 → "건조가 어려워요" + 예보에서 건조하기 좋은 다음 날
     *
     * @param results  옷장 전체의 계산 결과
     * @param rainToday 오늘 비 (현재 비가 오거나 오늘 강수확률 50% 이상)
     * @param humidityToday 오늘 습도. 모르면 null
     * @param upcoming 내일부터의 날씨 (예보)
     */
    public static Advice adviseLaundryDay(List<Result> results, LocalDate today,
                                          boolean rainToday, Integer humidityToday,
                                          List<DayWeather> upcoming) {
        int cleanTees = 0;
        int dirtyTees = 0;
        int machineLoad = 0;
        for (Result r : results) {
            if (isTee(r.item)) {
                if (r.isWearable()) cleanTees++;
                if (r.status == Status.NEEDS_WASH) dirtyTees++;
            }
            if (r.status == Status.NEEDS_WASH && WASH_MACHINE.equals(r.item.washMethod)) {
                machineLoad++;
            }
        }

        List<String> reasons = new ArrayList<>();
        if (dirtyTees > 0 && cleanTees <= 2) {
            reasons.add("깨끗한 티가 " + cleanTees + "장 남았어요");
        }
        if (machineLoad >= 6) {
            reasons.add("세탁기로 빨 옷이 " + machineLoad + "벌 쌓였어요");
        }

        boolean hardToDry = rainToday || (humidityToday != null && humidityToday >= HUMID);
        LocalDate nextDryDay = null;
        if (hardToDry && upcoming != null) {
            for (DayWeather d : upcoming) {
                if (d.date.isAfter(today) && d.maxPop < RAINY_POP && d.humidity < HUMID) {
                    nextDryDay = d.date;
                    break;
                }
            }
        }
        return new Advice(!reasons.isEmpty(), reasons, hardToDry, nextDryDay);
    }

    /** 티: 반팔·긴팔 티 */
    private static boolean isTee(Item item) {
        return item.subType != null
                && ("short_tee".equals(item.subType.id) || "long_tee".equals(item.subType.id));
    }
}
