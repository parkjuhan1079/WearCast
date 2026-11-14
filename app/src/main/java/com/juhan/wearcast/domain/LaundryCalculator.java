package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 세탁 게이지·상태·빨래 날 추천 (PLAN 4.3절). 순수 Java라서 JUnit으로 테스트한다.
 *
 * 게이지는 DB에 저장하지 않는다. "마지막 세탁일 다음 날부터 오늘까지의 착용 기록"을 받아서 매번 계산한다.
 * 그래서 착용 기록을 고치거나 지우면 다시 계산만 하면 게이지가 저절로 맞게 바뀐다.
 * 사용자가 손으로 바꾼 값("아직 괜찮아", "게이지 조정")만 보정값(gaugeOffset)으로 저장해 더한다.
 *
 * 냄새·비·땀·얼룩 기록(CareEvent, PLAN 4.4절)도 "마지막 세탁 이후"의 것만 반영한다 (9단계).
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

    // 냄새·오염 기록 종류 (CareEvent.type과 같은 글자, PLAN 4.4절)
    public static final String CARE_SMELL = "SMELL"; // 냄새 뱀 (고기·기름·담배)
    public static final String CARE_RAIN = "RAIN";   // 비 맞음
    public static final String CARE_SWEAT = "SWEAT"; // 땀 많이 흘림
    public static final String CARE_STAIN = "STAIN"; // 얼룩

    /** "비 맞음"을 기록하면 아우터·하의 게이지 +20% */
    public static final int RAIN_GAUGE = 20;
    /**
     * 환기한 지 이만큼(일) 지났는데도 "아직 남아"라고 하면 세탁 필요.
     * 냄새 밴 날 D → D+1 "남아"(하루 더 환기) → D+2에도 "남아" = 이틀 환기해도 안 빠짐 → 세탁 필요.
     */
    public static final int MAX_AIRING_DAYS = 2;
    /**
     * 나중에 넣는 기록에서 그날 체감을 전혀 모를 때 쓰는 값.
     * 20°는 상의·하의(24° 이하 ×1)와 아우터(10° 이상 ×1) 모두 기온 가중치가 ×1이 되는 온도다.
     */
    public static final double UNKNOWN_FEELS = 20;

    /** 화면에 보여줄 세탁 상태 */
    public enum Status {
        CLEAN,         // 깨끗함 (80% 미만)
        SOON,          // 곧 세탁 (80% 이상)
        NEEDS_WASH,    // 세탁 필요 (100%, 추천에서 뺀다)
        WASHING,       // 세탁 중 (마르는 중)
        DRY_CLEANING,  // 드라이 맡김 ("찾아옴"까지)
        AIRING,        // 환기 중 (냄새 밴 아우터·니트, 9단계)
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

    /**
     * 이 옷에 남긴 냄새·비·땀·얼룩 기록 하나 (DB의 CareEvent에서 필요한 값만 옮긴 것).
     * 착용 기록과 따로 저장되므로, 날짜로 "마지막 세탁 이후"인지 판단한다.
     */
    public static class Care {
        public final LocalDate date;
        /** CARE_SMELL / CARE_RAIN / CARE_SWEAT / CARE_STAIN */
        public final String type;
        /** 냄새: "냄새 빠졌어?"에 "빠졌어"라고 답함 → 더 이상 반영하지 않는다 */
        public final boolean resolved;
        /** 냄새: 마지막으로 "아직 남아"라고 답한 날. 한 번도 안 답했으면 null */
        public final LocalDate checkDate;

        public Care(LocalDate date, String type, boolean resolved, LocalDate checkDate) {
            this.date = date;
            this.type = type;
            this.resolved = resolved;
            this.checkDate = checkDate;
        }
    }

    /** 계산 결과: 게이지(0~100)와 상태 */
    public static class Result {
        public final Item item;
        public final int gauge;
        public final Status status;
        /** 세탁 중이면 깨끗해지는 날. 아니면 null */
        public final LocalDate readyDate;
        /** 환기 중인 옷에 오늘 "냄새 빠졌어?"를 물어봐야 하는지 */
        public final boolean askSmellCheck;

        public Result(Item item, int gauge, Status status, LocalDate readyDate) {
            this(item, gauge, status, readyDate, false);
        }

        public Result(Item item, int gauge, Status status, LocalDate readyDate,
                      boolean askSmellCheck) {
            this.item = item;
            this.gauge = gauge;
            this.status = status;
            this.readyDate = readyDate;
            this.askSmellCheck = askSmellCheck;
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
     *
     * 냄새·오염 기록(cares)도 같은 기간의 것만 반영한다 (PLAN 4.4절):
     * - 땀 많이 흘림: 그날 입은 기록을 "땀 많이" 체크한 것과 똑같이 계산한다
     * - 비 맞음: 아우터·하의 +20%
     * - 냄새(상의·하의) / 얼룩 / 이틀 환기해도 남은 냄새: 바로 100%
     */
    public static double rawGauge(Item item, List<Wear> wears, List<Care> cares,
                                  LocalDate today) {
        if (item.wearLimit <= 0) {
            return 0;
        }
        List<Care> active = activeCares(item, cares, today);
        // 땀 기록이 있는 날짜들
        Set<LocalDate> sweatDays = new HashSet<>();
        for (Care c : active) {
            if (CARE_SWEAT.equals(c.type)) {
                sweatDays.add(c.date);
            }
        }

        double sum = 0;
        Set<LocalDate> wornDays = new HashSet<>();
        if (wears != null) {
            for (Wear w : wears) {
                if (!counts(item, w, today)) {
                    continue;
                }
                wornDays.add(w.date);
                // 나중에 "땀 많이 흘림"을 기록한 날이면, 그 착용을 "땀 많이" 체크한 것으로 바꿔서 계산
                if (!w.sweaty && sweatDays.contains(w.date)) {
                    w = new Wear(w.date, w.role, w.maxFeels, true, w.withInner, w.withBottomInner);
                }
                if (needsWashAtOnce(item, w)) {
                    // 폭염·땀: 한 번에 세탁 필요. 지금까지 쌓인 값과 상관없이 최소 100%
                    sum = Math.max(sum + 100.0 / item.wearLimit, GAUGE_FULL);
                } else {
                    sum += 100.0 / item.wearLimit * weight(item, w);
                }
            }
        }

        boolean washNow = false; // 바로 세탁 필요
        for (Care c : active) {
            switch (c.type) {
                case CARE_RAIN:
                    if (careApplies(CARE_RAIN, item.subType, null)) {
                        sum += RAIN_GAUGE;
                    }
                    break;
                case CARE_SMELL:
                    // 상의·하의는 바로 세탁, 아우터·니트는 환기 (이틀 넘게 남으면 세탁)
                    if (!airsOut(item.subType) || smellStaysTooLong(c)) {
                        washNow = true;
                    }
                    break;
                case CARE_STAIN:
                    washNow = true;
                    break;
                case CARE_SWEAT:
                    // 그날 착용 기록이 있으면 위에서 이미 계산했다. 기록 없이 옷 상세에서 남긴 경우만
                    if (!wornDays.contains(c.date) && careApplies(CARE_SWEAT, item.subType, null)) {
                        washNow = true;
                    }
                    break;
                default:
                    break;
            }
        }
        if (washNow) {
            sum = Math.max(sum, GAUGE_FULL);
        }
        return sum;
    }

    /** 냄새·오염 기록 없이 계산 (8단계 테스트와 같은 방식) */
    public static double rawGauge(Item item, List<Wear> wears, LocalDate today) {
        return rawGauge(item, wears, null, today);
    }

    /** 이 착용 기록을 게이지에 세는지: 마지막 세탁일 다음 날부터 오늘까지 */
    private static boolean counts(Item item, Wear w, LocalDate today) {
        if (w == null || w.date == null) {
            return false;
        }
        if (item.lastWashDate != null && !w.date.isAfter(item.lastWashDate)) {
            return false; // 세탁 전에 입음
        }
        return !w.date.isAfter(today); // 앞날 기록은 아직 안 입음
    }

    /**
     * 반영할 냄새·오염 기록만 골라낸다: 마지막 세탁일 다음 날부터 오늘까지, "냄새 빠졌어"로 해결된 것은 뺀다.
     * (세탁한 날의 기록은 착용 기록처럼 세탁 전에 생긴 것으로 본다)
     */
    private static List<Care> activeCares(Item item, List<Care> cares, LocalDate today) {
        List<Care> list = new ArrayList<>();
        if (cares == null) {
            return list;
        }
        for (Care c : cares) {
            if (c == null || c.date == null || c.type == null || c.resolved) {
                continue;
            }
            if (item.lastWashDate != null && !c.date.isAfter(item.lastWashDate)) {
                continue;
            }
            if (c.date.isAfter(today)) {
                continue;
            }
            list.add(c);
        }
        return list;
    }

    /** 이틀 환기했는데도 "아직 남아"라고 답한 냄새 */
    private static boolean smellStaysTooLong(Care c) {
        return c.checkDate != null
                && ChronoUnit.DAYS.between(c.date, c.checkDate) >= MAX_AIRING_DAYS;
    }

    /** 화면에 보여줄 게이지 0~100 (%) = 착용 기록 + 냄새·오염 기록 + 보정값 */
    public static int gauge(Item item, List<Wear> wears, List<Care> cares, LocalDate today) {
        if (item.wearLimit <= 0) {
            return 0;
        }
        double value = rawGauge(item, wears, cares, today) + item.gaugeOffset;
        // 1e-6을 더하는 이유: 100/3 × 0.5 × 6 같은 계산이 소수 오차로 99.9999…가 되는 것을 막는다.
        int percent = (int) Math.floor(value + 1e-6);
        return Math.max(0, Math.min(GAUGE_FULL, percent));
    }

    public static int gauge(Item item, List<Wear> wears, LocalDate today) {
        return gauge(item, wears, null, today);
    }

    /**
     * 게이지를 target(%)으로 만들려면 보정값을 얼마로 저장해야 하는지.
     * "아직 괜찮아"(70%)와 "게이지 조정"(사용자가 고른 값)에 쓴다.
     */
    public static double offsetFor(int target, Item item, List<Wear> wears, List<Care> cares,
                                   LocalDate today) {
        return target - rawGauge(item, wears, cares, today);
    }

    public static double offsetFor(int target, Item item, List<Wear> wears, LocalDate today) {
        return offsetFor(target, item, wears, null, today);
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

    // ═════════════════════════════ 냄새·오염 (PLAN 4.4절) ═════════════════════════════

    /**
     * 이 기록 종류가 이 옷에 해당하는지 (기록 창에서 자동으로 고를 옷, 게이지 반영 여부).
     * - 냄새·얼룩: 아우터·상의·하의 (신발·액세서리는 세탁 관리 안 함)
     * - 비 맞음: 아우터·하의
     * - 땀 많이: 상의·하의·중간 레이어
     *
     * @param role 그날 착용 기록에서의 역할. 모르면 null (중간 레이어가 될 수 있는 옷이면 해당으로 본다)
     */
    public static boolean careApplies(String type, ClothingCatalog.SubType subType, String role) {
        if (subType == null || type == null) {
            return false;
        }
        String category = subType.category;
        boolean outer = ClothingCatalog.OUTER.equals(category);
        boolean skin = ClothingCatalog.TOP.equals(category)
                || ClothingCatalog.BOTTOM.equals(category);
        switch (type) {
            case CARE_SMELL:
            case CARE_STAIN:
                return outer || skin;
            case CARE_RAIN:
                return outer || ClothingCatalog.BOTTOM.equals(category);
            case CARE_SWEAT:
                return skin || ROLE_MID.equals(role) || (role == null && subType.midLayer);
            default:
                return false;
        }
    }

    /**
     * 냄새가 배면 바로 빨지 않고 먼저 환기하는 옷: 아우터(중간 레이어 포함)·니트.
     * 부피가 크거나 자주 빨기 어려운 옷이다. 그 밖의 상의·하의는 바로 세탁 필요.
     */
    public static boolean airsOut(ClothingCatalog.SubType subType) {
        if (subType == null) {
            return false;
        }
        return ClothingCatalog.OUTER.equals(subType.category)
                || ClothingCatalog.LAYER_ALWAYS.equals(subType.layerUnder); // 니트·두꺼운 니트
    }

    /**
     * 착용 기록을 지우거나 고칠 때, 같은 날짜의 냄새·오염 기록을 지울 옷 id.
     * CareEvent는 착용 기록과 직접 연결되어 있지 않아서 "그날 그 옷"으로 찾는다.
     * 그날 다른 착용 기록에 그 옷이 아직 있으면 기록을 남긴다.
     *
     * @param removed          지운(또는 기록에서 뺀) 옷 id
     * @param stillWornThatDay 그날 남은 착용 기록들에 들어 있는 옷 id
     */
    public static Set<Long> careItemsToRemove(Collection<Long> removed,
                                              Collection<Long> stillWornThatDay) {
        Set<Long> result = new HashSet<>(removed);
        result.removeAll(stillWornThatDay);
        return result;
    }

    /**
     * "어제 뭐 입었어?"처럼 나중에 넣는 기록의 최고 체감.
     * 그날 DailyWeather의 활동 중 최고 체감(actMax) → 시간별 체감 중 최댓값 → 하루 최고기온(dayMax) 순서로 쓰고,
     * 모두 없으면 UNKNOWN_FEELS(기온 가중치 ×1)를 쓴다.
     */
    public static double feelsForLateRecord(Double actMax, Double[] hourlyFeels, Double dayMax) {
        if (actMax != null) {
            return actMax;
        }
        Double max = null;
        if (hourlyFeels != null) {
            for (Double v : hourlyFeels) {
                if (v != null && (max == null || v > max)) {
                    max = v;
                }
            }
        }
        if (max != null) {
            return max;
        }
        if (dayMax != null) {
            return dayMax;
        }
        return UNKNOWN_FEELS;
    }

    /** 체감은 W(T) 표처럼 반올림한 정수로 구간을 정한다 (32.6° → 33° → 폭염) */
    private static int feels(Wear w) {
        return (int) Math.round(w.maxFeels);
    }

    // ═════════════════════════════ 상태 ═════════════════════════════

    /**
     * 게이지와 상태를 함께 계산한다.
     *
     * @param cares 이 옷의 냄새·비·땀·얼룩 기록 (없으면 null 또는 빈 목록)
     * @param washDayHumidity "세탁하기"를 누른 날(statusDate)의 습도. 모르면 null (+1일 하지 않음)
     */
    public static Result evaluate(Item item, List<Wear> wears, List<Care> cares,
                                  LocalDate today, Integer washDayHumidity) {
        if (item.wearLimit <= 0) {
            return new Result(item, 0, Status.NOT_MANAGED, null);
        }
        int gauge = gauge(item, wears, cares, today);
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

        Status status = statusOf(gauge);
        // 냄새 밴 아우터·니트: 세탁 필요(100%)가 아니면 "환기 중"
        if (status != Status.NEEDS_WASH && airsOut(item.subType)) {
            boolean airing = false;
            boolean ask = false;
            for (Care c : activeCares(item, cares, today)) {
                if (CARE_SMELL.equals(c.type) && !smellStaysTooLong(c)) {
                    airing = true;
                    // 냄새 밴 다음 날부터, 오늘 아직 답하지 않았으면 "냄새 빠졌어?"
                    if (today.isAfter(c.date)
                            && (c.checkDate == null || today.isAfter(c.checkDate))) {
                        ask = true;
                    }
                }
            }
            if (airing) {
                return new Result(item, gauge, Status.AIRING, null, ask);
            }
        }
        return new Result(item, gauge, status, null);
    }

    /** 냄새·오염 기록 없이 계산 (8단계 테스트와 같은 방식) */
    public static Result evaluate(Item item, List<Wear> wears, LocalDate today,
                                  Integer washDayHumidity) {
        return evaluate(item, wears, null, today, washDayHumidity);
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
