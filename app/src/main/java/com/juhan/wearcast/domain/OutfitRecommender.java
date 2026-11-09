package com.juhan.wearcast.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 코디 추천 (PLAN 4.1절).
 *   보온은 "상체는 보온 합, 하의는 등급별 적정 체감 범위"로 나눠서 본다.
 *   (아우터는 다리를 거의 덮지 않으므로 하의를 보온 합에 섞으면 추운 날 바지가 얇게 나온다)
 *   2단계 목표 보온: 상체 W(T) 표 → 상체 전체·이너·아우터 목표, 실내 규칙, 아우터 부족분을 이너로, 폭염·한파
 *   3단계 후보 고르기: 깨끗한 옷부터, 없으면 곧 세탁 → 세탁 필요 순으로 단계적 완화
 *   4단계 몸통 조합: 칸별 상위 8벌만 남겨 아우터 × 중간 × 상의 × 받쳐 입기 × 하의 × 하의 발열 내의를 조합하고
 *          온도 적합(×3) + 색(×2) + 신선도(×2) + 날씨·상황 보정 + 무작위(0~0.5)로 점수를 매긴다
 *   5단계 신발·액세서리: 몸통이 정해진 뒤 규칙으로 고른다
 *   6단계 안내 문구: 시간대별 상체 W(T)와 비교한 "아우터 벗어도 됨", 하의 더움·추움, 어제보다, 비·냄새
 *
 * 날짜(오늘)는 Conditions로 받는다. 기기 시계를 직접 읽지 않으므로 테스트·시연 모드에서 날짜를 바꿔 넣을 수 있다.
 */
public final class OutfitRecommender {

    // 칸(슬롯) 이름: 완화 단계 기록과 "다른 옷으로 바꾸기"에서 쓴다
    public static final String SLOT_OUTER = "OUTER";
    public static final String SLOT_MID = "MID";
    public static final String SLOT_TOP = "TOP";
    public static final String SLOT_UNDER = "UNDER";
    public static final String SLOT_BOTTOM = "BOTTOM";
    public static final String SLOT_BOTTOM_UNDER = "BOTTOM_UNDER";
    public static final String SLOT_SHOES = "SHOES";
    public static final String SLOT_ACC = "ACC";

    // ───── PLAN 4.1절 숫자 (보온) ─────
    // 이너 = 상체 이너 (상의 + 받쳐 입기). 하의는 보온 합에서 빠지고 BottomGrade 범위로 고른다.
    static final int INNER_MAX = 4;            // 상체 이너 목표 최대 4
    static final int INNER_INDOOR_MAX = 2;     // 실내에 오래 있음 + 바깥 최저 12° 미만 → 상체 이너 최대 2
    static final int INDOOR_COLD = 12;
    static final int INNER_RAISED_MAX = 6;     // 아우터 부족분을 넘겨도 상체 이너는 최대 6
    static final int RANGE_FOR_MID = 8;        // 활동 중 기온 차 8° 이상 → 중간 레이어
    static final int SUMMER_MAX = 23;          // 여름(최고 23° 이상) + 실내 → 얇은 겉옷 챙기기
    static final int HEAT_MAX = 33;            // 폭염: 최고 체감 33° 이상
    static final int COLD_MIN = -10;           // 한파: 최저 체감 −10° 이하
    static final double LONG_ACTIVITY_HOURS = 8; // 폭염 + 8시간 이상 → 여벌 티
    static final int UNDER_WHEN_COLD = 12;     // 맨투맨·후드티는 최저 12° 미만일 때만 받쳐 입기
    static final int THERMAL_BELOW = 5;        // 발열 내의는 최저 5° 미만일 때만 (상의·하의 둘 다)
    static final int UNDER_TEE = 1;            // 받쳐 입은 티 +1
    static final int UNDER_THERMAL = 2;        // 받쳐 입은 발열 내의 +2

    // ───── 점수 (PLAN 4.1절 4단계 표) ─────
    static final double FIT_WEIGHT = 3;        // 온도 적합 ×3
    static final double COLOR_WEIGHT = 2;      // 색 ×2
    static final double FRESH_WEIGHT = 2;      // 신선도 ×2
    static final double SHORT_FACTOR = 1.5;    // 모자라면 1.5배 감점
    static final double AIRING_PENALTY = -3;   // 환기 중 아우터 −3
    static final double NO_BOTTOM_THERMAL_BONUS = 0.3; // 하의 감점이 같으면 하의 발열 내의 없는 쪽 (덜 껴입기)
    // 신선도: 옷별 어제 −3, 2일 전 −2, 3일 전 −1 / 같은 종류·색을 어제 입음 −1 / 같은 조합을 7일 안에 −5
    static final double[] FRESH_DAYS = {0, -3, -2, -1};
    static final double FRESH_SAME_KIND = -1;
    static final double FRESH_SAME_COMBO = -5;
    static final int COMBO_DAYS = 7;
    // 날씨·상황 보정
    static final double WINDPROOF_BONUS = 1;   // 강풍 → 방풍 아우터 +1
    static final double RAIN_LIGHT_BOTTOM = -1; // 비 → 화이트·베이지·연청 하의 −1
    static final double SMELLY_DRY = -2;       // 냄새 배는 곳 → 드라이·울 소재 −2
    static final double SMELLY_WASHABLE = 1;   // 냄새 배는 곳 → 물세탁 가능한 옷 +1
    static final double RANDOM_MAX = 0.5;      // 무작위 0~0.5
    // 폭염·한파 가산·감점 (PLAN에 숫자가 없어 정한 값. 온도 적합 1칸 차이(3점)보다 작게 했다)
    static final double HEAT_SHORTS = 2;       // 폭염: 반바지 +2
    static final double HEAT_LINEN = 1;        // 폭염: 린넨 +1
    static final double HEAT_BRIGHT_TOP = 1;   // 폭염: 밝은 색 상의 +1
    static final double HEAT_DARK_TOP = -2;    // 폭염: 검정·네이비 상의 −2 (열 흡수)
    static final double COLD_PRIORITY = 1;     // 한파: 롱패딩·발열 내의·겨울 바지·하의 발열 내의 +1

    // ───── 5단계 신발·액세서리 (PLAN에 숫자가 없어 정한 값: 색 점수 +2/−2와 비슷한 크기) ─────
    static final double RAIN_WHITE_SHOES = -2; // 비 → 흰 신발 감점
    static final double RAIN_DARK_SHOES = 1;   // 비 → 검정 우선
    static final double RAIN_BOOTS = 1;        // 비 → 방수(부츠) 우선
    static final double SNOW_BOOTS = 3;        // 눈·영하 → 부츠
    static final int SANDAL_MIN = 25;          // 25° 이상 → 샌들 가능
    static final int SCARF_FEELS = 5;          // 목도리: 체감 5° 이하
    static final int GLOVES_FEELS = 0;         // 장갑: 0° 이하
    static final int BEANIE_FEELS = -3;        // 비니: −3° 이하 또는 강풍

    static final int SLOT_LIMIT = 8;           // 칸별 상위 8벌만 조합 (계산량을 수천 개 이내로)
    static final int RESULT_COUNT = 3;         // 1~3순위

    private OutfitRecommender() {
    }

    // ═════════════════════════════ 입력·출력 ═════════════════════════════

    /** 추천 조건: 활동 시간의 날씨 요약 + 사용자가 체크한 상황 + 날짜·시드·착용 기록 */
    public static class Conditions {
        public final WeatherAnalyzer.Summary weather;
        /** 활동 시간 길이 (시간) */
        public final double activityHours;
        /** "실내에 오래 있음" */
        public final boolean indoor;
        /** "땀 많이 흘릴 예정" (8단계 세탁 게이지에서 쓴다) */
        public final boolean sweaty;
        /** "냄새 배는 곳 갈 예정" */
        public final boolean smelly;
        /** 코디를 입을 날 (오늘 또는 내일). 신선도·난수 시드의 기준 */
        public final LocalDate date;
        /** "다시 추천"을 누른 횟수. 0이면 날짜만으로 시드를 정한다 */
        public final int seed;
        /** 최근 착용 기록 (date 이전 날짜만 쓴다) */
        public final List<WornOutfit> history;

        public Conditions(WeatherAnalyzer.Summary weather, double activityHours, boolean indoor,
                          boolean sweaty, boolean smelly, LocalDate date) {
            this(weather, activityHours, indoor, sweaty, smelly, date, 0, new ArrayList<>());
        }

        public Conditions(WeatherAnalyzer.Summary weather, double activityHours, boolean indoor,
                          boolean sweaty, boolean smelly, LocalDate date, int seed,
                          List<WornOutfit> history) {
            this.weather = weather;
            this.activityHours = activityHours;
            this.indoor = indoor;
            this.sweaty = sweaty;
            this.smelly = smelly;
            this.date = date;
            this.seed = seed;
            this.history = history != null ? history : new ArrayList<>();
        }

        /** 강풍: 풍속 7m/s 이상 또는 돌풍 10m/s 이상 (4.6절) */
        boolean windy() {
            return weather.maxWind >= WeatherAnalyzer.WIND_LIMIT
                    || weather.maxGust != null && weather.maxGust >= WeatherAnalyzer.GUST_LIMIT;
        }

        /** 비: 활동 시간 강수확률 50% 이상 */
        boolean rainy() {
            return weather.maxPop >= WeatherAnalyzer.RAIN_POP_LIMIT;
        }

        /** 어제(date − 1일) 입은 코디. 여러 번이면 마지막 것. 없으면 null */
        public WornOutfit yesterday() {
            WornOutfit found = null;
            for (WornOutfit w : history) {
                if (w.date.equals(date.minusDays(1))) {
                    found = w; // 기록은 순번 순서라 마지막 것이 남는다
                }
            }
            return found;
        }
    }

    /** 목표 보온 (상체만. 하의는 BottomGrade 범위로 따로 고른다) */
    public static class Targets {
        /** 상체 전체 목표 = 상체 W(활동 중 최저 체감) */
        public final int total;
        /** 상체 이너 목표 (상의 + 받쳐 입기). 실내 규칙·아우터 부족분이 반영된 최종 값 */
        public final int inner;
        /** 아우터 목표 = 전체 − 원래 이너 목표. 0 이하면 아우터 없음 */
        public final int outer;
        /** 아우터가 모자라서 이너로 넘긴 만큼 */
        public final int innerRaised;

        Targets(int total, int inner, int outer, int innerRaised) {
            this.total = total;
            this.inner = inner;
            this.outer = outer;
            this.innerRaised = innerRaised;
        }
    }

    /** 코디 하나. 없는 칸은 null. */
    public static class Outfit {
        public final Garment outer;
        public final Garment mid;
        public final Garment top;
        public final Garment under;
        public final Garment bottom;
        /** 바지 안에 받쳐 입은 하의 발열 내의. 없으면 null */
        public final Garment bottomUnder;
        /** 5단계에서 규칙으로 고른 신발. 없으면 null */
        public final Garment shoes;
        /** 5단계에서 규칙으로 고른 액세서리 (없으면 빈 목록) */
        public final List<Garment> accessories;
        /** 상체 이너 보온 = 상의 + 받쳐 입기(+1/+2) */
        public final int innerWarmth;
        /** 상체 전체 보온 = 이너 + 아우터 + 중간 레이어 */
        public final int totalWarmth;
        /** 하의 감점 (0이면 활동 중 체감이 그 바지의 적정 범위 안) */
        public final double bottomPenalty;
        public final double score;
        /** 이 코디에 대한 안내 문구 (시간대별 벗기, 하의, 어제보다, 비·냄새 등) */
        public final List<String> notes = new ArrayList<>();

        Outfit(Garment outer, Garment mid, Garment top, Garment under, Garment bottom,
               Garment bottomUnder, Garment shoes, List<Garment> accessories,
               int innerWarmth, int totalWarmth, double bottomPenalty, double score) {
            this.outer = outer;
            this.mid = mid;
            this.top = top;
            this.under = under;
            this.bottom = bottom;
            this.bottomUnder = bottomUnder;
            this.shoes = shoes;
            this.accessories = accessories != null ? accessories : new ArrayList<>();
            this.innerWarmth = innerWarmth;
            this.totalWarmth = totalWarmth;
            this.bottomPenalty = bottomPenalty;
            this.score = score;
        }

        int gaugeSum() {
            int sum = top.gauge + bottom.gauge;
            if (outer != null) sum += outer.gauge;
            if (mid != null) sum += mid.gauge;
            if (under != null) sum += under.gauge;
            if (bottomUnder != null) sum += bottomUnder.gauge;
            return sum;
        }

        /** 같은 조합인지 볼 때 쓰는 열쇠: 아우터·상의·하의의 종류·색·소재·두께 */
        public String comboKey() {
            return OutfitRecommender.comboKey(outer, top, bottom);
        }

        /** 정렬이 늘 같은 결과가 나오도록 쓰는 고정 순서 (점수·게이지가 같을 때) */
        String key() {
            return idOf(outer) + "/" + idOf(mid) + "/" + top.id + "/" + idOf(under) + "/" + bottom.id
                    + "/" + idOf(bottomUnder);
        }

        private static long idOf(Garment g) {
            return g == null ? 0 : g.id;
        }
    }

    /** 추천 결과 */
    public static class Result {
        public final Targets targets;
        /** 점수 높은 순 1~3순위. 상의나 하의가 없으면 빈 목록 */
        public final List<Outfit> outfits;
        /** 여름 + 실내: 냉방 대비 "챙겨가기" 얇은 겉옷 (보온 계산 제외). 없으면 null */
        public final Garment carry;
        /** 코디와 상관없는 공통 안내 (실내, 빨래 권유, 폭염·한파 등). 코디별 안내는 Outfit.notes */
        public final List<String> notes;
        public final boolean heat;
        public final boolean cold;
        private final Map<String, Integer> relaxLevels;

        Result(Targets targets, List<Outfit> outfits, Garment carry, List<String> notes,
               boolean heat, boolean cold, Map<String, Integer> relaxLevels) {
            this.targets = targets;
            this.outfits = outfits;
            this.carry = carry;
            this.notes = notes;
            this.heat = heat;
            this.cold = cold;
            this.relaxLevels = relaxLevels;
        }

        /** 1순위. 추천이 없으면 null */
        public Outfit best() {
            return outfits.isEmpty() ? null : outfits.get(0);
        }

        /** 그 칸에서 조건을 얼마나 풀었는지: 0 깨끗한 옷 / 1 곧 세탁까지 / 2 세탁 필요까지 */
        public int relaxLevelOf(String slot) {
            Integer level = relaxLevels.get(slot);
            return level != null ? level : 0;
        }
    }

    // ═════════════════════════════ 2단계: 목표 보온 ═════════════════════════════

    /**
     * 상체 W(T): 체감온도별로 상체(상의·받쳐 입기·중간 레이어·아우터)에 필요한 보온 합 (PLAN 4.1절 표).
     * 원래 옷차림표에서 하의 몫을 뺀 값이다. 체감온도는 반올림한 정수로 구간을 찾는다.
     * 예) 12~16°: 자켓 2 + 긴팔 티 2 = 4
     */
    public static int upperWarmthNeeded(double feels) {
        long t = Math.round(feels);
        if (t >= 23) return 1;
        if (t >= 20) return 2;
        if (t >= 17) return 3;
        if (t >= 12) return 4;
        if (t >= 9) return 6;
        if (t >= 5) return 7;
        if (t >= 0) return 8;
        if (t >= -5) return 9;
        if (t >= -10) return 10;
        return 11;
    }

    /**
     * 온도 적합 감점: 목표보다 넘치면 넘친 만큼, 모자라면 모자란 만큼 × 1.5 (추운 것이 더 불편).
     * 항상 0 이하. 예) 목표 5에 4 → −1.5, 6 → −1
     */
    static double fitPenalty(int actual, int target) {
        int diff = actual - target;
        return diff < 0 ? diff * SHORT_FACTOR : -diff;
    }

    // ═════════════════════════════ 추천 ═════════════════════════════

    public static Result recommend(List<Garment> closet, Conditions c) {
        WeatherAnalyzer.Summary w = c.weather;
        List<String> notes = new ArrayList<>();
        Map<String, Integer> relax = new HashMap<>();
        double minFeels = w.minFeels;
        boolean heat = Math.round(w.maxFeels) >= HEAT_MAX;
        boolean cold = Math.round(w.minFeels) <= COLD_MIN;
        Freshness fresh = new Freshness(c.date, c.history);

        // ───── 2단계: 상체 목표 보온 (하의는 4단계에서 범위로 따로 본다) ─────
        int total = upperWarmthNeeded(w.minFeels);                       // 가장 추울 때 아우터까지 다 입은 상태
        int inner = Math.min(upperWarmthNeeded(w.maxFeels), INNER_MAX);  // 가장 따뜻할 때 아우터를 벗고 지낼 정도
        if (c.indoor && minFeels < INDOOR_COLD && inner > INNER_INDOOR_MAX) {
            inner = INNER_INDOOR_MAX; // 실내(20° 기준)에서는 아우터만 벗으면 되게 안을 가볍게
            notes.add("실내에 오래 있으니 안은 가볍게 입고, 실내에서는 아우터를 벗으세요.");
        }
        int outerTarget = total - inner;

        // ───── 3단계: 칸별 후보 (깨끗한 옷이 없으면 단계적으로 완화) ─────
        List<Garment> tops = pickWithRelax(closet,
                g -> ClothingCatalog.TOP.equals(g.category()) && !g.subType.underOnly,
                false, SLOT_TOP, relax, fresh);
        List<Garment> bottoms = pickWithRelax(closet,
                g -> BottomGrade.isPants(g.subType), // 하의 발열 내의는 혼자 입지 않으니 뺀다
                false, SLOT_BOTTOM, relax, fresh);
        addRelaxNote(notes, relax, SLOT_TOP, "상의");
        addRelaxNote(notes, relax, SLOT_BOTTOM, "하의");

        // 받쳐 입는 옷: 거의 안 보이므로 색과 상관없이 깨끗한 것 중 게이지 낮은 것 (세탁 필요는 제외)
        boolean thermalDay = minFeels < THERMAL_BELOW;
        List<Garment> tees = underPool(closet, ClothingCatalog.TOP, false, fresh);
        List<Garment> thermals = thermalDay
                ? underPool(closet, ClothingCatalog.TOP, true, fresh) : new ArrayList<>();
        List<Garment> bottomThermals = thermalDay
                ? underPool(closet, ClothingCatalog.BOTTOM, true, fresh) : new ArrayList<>();

        // ───── 아우터·중간 레이어 ─────
        List<Garment> outers = new ArrayList<>();
        List<Garment> mids = new ArrayList<>();
        boolean midAllowed = false;
        boolean midRequired = false;
        int innerBase = inner;
        Garment carry = null;

        if (outerTarget > 0) {
            outers = pickWithRelax(closet, g -> ClothingCatalog.OUTER.equals(g.category()),
                    true, SLOT_OUTER, relax, fresh);
            addRelaxNote(notes, relax, SLOT_OUTER, "아우터");
            if (outers.isEmpty()) {
                notes.add("입을 수 있는 아우터가 없어요. 오늘은 보온 " + outerTarget
                        + " 정도의 아우터가 필요해요.");
                inner = Math.min(INNER_RAISED_MAX, inner + outerTarget);
            } else {
                for (Garment g : outers) {
                    if (g.subType.midLayer) {
                        mids.add(g);
                    }
                }
                int bestSingle = 0;
                for (Garment g : outers) {
                    bestSingle = Math.max(bestSingle, g.warmth);
                }
                int best = Math.max(bestSingle, bestOuterWithMid(outers, mids));
                // 아우터 + 중간 레이어를 합쳐도 모자라면, 남는 만큼 상체 이너 목표를 올린다 (최대 6)
                if (best < outerTarget) {
                    inner = Math.min(INNER_RAISED_MAX, inner + (outerTarget - best));
                    notes.add("맞는 아우터가 없어요: 필요한 아우터 보온은 " + outerTarget
                            + "인데 가진 옷으로는 " + best + "까지예요. 안에 더 따뜻하게 입으세요.");
                }
                // 중간 레이어: ① 기온 차 8° 이상이면 단계적으로 벗기 위해(꼭 넣음)
                //             ② 아우터 하나로 목표를 못 채우면 보온 보충용(넣어도 됨)
                boolean bigRange = Math.round(w.maxTemp) - Math.round(w.minTemp) >= RANGE_FOR_MID;
                midAllowed = !mids.isEmpty() && hasNonMidOuter(outers)
                        && (bigRange || bestSingle < outerTarget);
                midRequired = midAllowed && bigRange;
            }
        } else if (c.indoor && Math.round(w.maxFeels) >= SUMMER_MAX) {
            // 여름 + 실내: 냉방 대비 보온 1짜리 얇은 겉옷을 따로 "챙겨가기" (보온 계산 제외)
            carry = pickCarry(closet);
            if (carry != null) {
                notes.add("실내 냉방에 대비해 얇은 겉옷(" + carry.subType.name + ")을 챙겨 가세요.");
            }
        }
        Targets targets = new Targets(total, inner, outerTarget, inner - innerBase);

        // 폭염·한파 안내
        if (heat) {
            notes.add("폭염: 밝은 색·통풍 잘 되는 옷을 입고 모자와 물을 챙기세요.");
            if (c.activityHours >= LONG_ACTIVITY_HOURS) {
                notes.add("활동이 8시간 이상이라 여벌 티를 챙기세요.");
            }
        }
        if (cold) {
            notes.add("한파: 노출 부위를 가리고 목도리·장갑·비니와 귀마개·핫팩을 챙기세요.");
            if (!hasBottomThermal(closet)) {
                notes.add("하의 발열 내의가 있으면 더 따뜻해요.");
            }
        }

        if (tops.isEmpty() || bottoms.isEmpty()) {
            if (tops.isEmpty()) notes.add("입을 수 있는 상의가 없어요. 빨래하거나 옷장에 상의를 등록해 주세요.");
            if (bottoms.isEmpty()) notes.add("입을 수 있는 하의가 없어요. 빨래하거나 옷장에 하의를 등록해 주세요.");
            return new Result(targets, new ArrayList<>(), carry, notes, heat, cold, relax);
        }

        // ───── 칸별 상위 8벌만 남기기 (온도에 맞는 순, 같으면 최근에 덜 입은 순) ─────
        final int innerTarget = inner;
        tops = keepTop(tops, g -> bestTopFit(g, tees, thermals, minFeels, innerTarget), fresh);
        bottoms = keepTop(bottoms, g -> -bestBottomPenalty(g, bottomThermals, w), fresh);
        final int outerGoal = outerTarget;
        outers = keepTop(outers, g -> fitPenalty(g.warmth, outerGoal)
                + (g.state == Garment.State.AIRING ? AIRING_PENALTY / FIT_WEIGHT : 0), fresh);
        mids = keepTop(mids, g -> 0, fresh);

        // ───── 4단계: 몸통 조합을 모두 만들어 점수 매기기 ─────
        List<Garment> outerOptions = new ArrayList<>();
        outerOptions.add(null); // 아우터 없이 입는 경우
        if (outerTarget > 0) {
            outerOptions.addAll(outers);
        }

        // 날짜 시드 난수: 같은 날짜·같은 시드면 늘 같은 순서의 난수가 나온다 → 같은 날은 같은 결과
        Random random = new Random(seedOf(c.date, c.seed));
        List<Outfit> all = new ArrayList<>();
        for (Garment outer : outerOptions) {
            for (Garment mid : midOptions(outer, mids, midAllowed, midRequired)) {
                for (Garment top : tops) {
                    for (Garment under : underOptions(top, tees, thermals, minFeels)) {
                        for (Garment bottom : bottoms) {
                            // 하의 칸 = 바지 × (발열 내의 없음 / 하의 발열 내의)
                            for (Garment bottomUnder : bottomUnderOptions(bottomThermals)) {
                                double r = random.nextDouble() * RANDOM_MAX;
                                all.add(score(outer, mid, top, under, bottom, bottomUnder,
                                        targets, c, heat, cold, fresh, r));
                            }
                        }
                    }
                }
            }
        }

        // 점수 높은 순. 같으면 게이지 합이 낮은(덜 입은) 쪽, 그래도 같으면 id 순서로 늘 같은 결과.
        Collections.sort(all, Comparator
                .comparingDouble((Outfit o) -> -o.score)
                .thenComparingInt(Outfit::gaugeSum)
                .thenComparing(Outfit::key));

        // 1~3순위: 위 순위와 아우터·상의·하의 조합이 다른 것으로 (받쳐 입기만 다른 비슷한 코디가 줄줄이 나오지 않게)
        List<Outfit> ranked = new ArrayList<>();
        Set<String> usedCombos = new HashSet<>();
        for (Outfit o : all) {
            if (ranked.size() >= RESULT_COUNT) break;
            if (usedCombos.add(o.comboKey())) {
                ranked.add(o);
            }
        }

        // ───── 5·6단계: 신발·액세서리 + 코디별 안내 ─────
        List<Outfit> finished = new ArrayList<>();
        for (Outfit o : ranked) {
            Garment shoes = pickShoes(closet, o.bottom, c);
            List<Garment> accs = pickAccessories(closet, o.outer != null ? o.outer : o.top, c);
            Outfit full = new Outfit(o.outer, o.mid, o.top, o.under, o.bottom, o.bottomUnder,
                    shoes, accs, o.innerWarmth, o.totalWarmth, o.bottomPenalty, o.score);
            full.notes.addAll(outfitNotes(full, c, targets));
            finished.add(full);
        }
        return new Result(targets, finished, carry, notes, heat, cold, relax);
    }

    /** 날짜 + "다시 추천" 횟수 → 난수 시드 */
    static long seedOf(LocalDate date, int seed) {
        return date.toEpochDay() * 1000L + seed;
    }

    // ═════════════════════════════ 신선도 ═════════════════════════════

    /**
     * 신선도 계산용으로 착용 기록을 미리 정리해 둔 것.
     * (조합 수천 개마다 기록을 다시 훑지 않도록 한 번만 계산한다)
     */
    static class Freshness {
        /** 옷 id → 마지막으로 입은 지 며칠 (1 = 어제) */
        private final Map<Long, Integer> daysAgo = new HashMap<>();
        /** 어제 입은 옷의 "종류·색" → 그 옷 id들 */
        private final Map<String, Set<Long>> yesterdayKinds = new HashMap<>();
        /** 7일 안에 입은 조합(아우터·상의·하의) */
        private final Set<String> recentCombos = new HashSet<>();

        Freshness(LocalDate date, List<WornOutfit> history) {
            for (WornOutfit worn : history) {
                long days = ChronoUnit.DAYS.between(worn.date, date);
                if (days < 1) {
                    continue; // 오늘·미래 기록은 "최근에 입은 옷"으로 보지 않는다
                }
                for (Garment g : worn.all()) {
                    Integer old = daysAgo.get(g.id);
                    if (old == null || days < old) {
                        daysAgo.put(g.id, (int) days);
                    }
                }
                if (days == 1) {
                    for (Garment g : worn.visible()) {
                        Set<Long> ids = yesterdayKinds.get(g.kindColorKey());
                        if (ids == null) {
                            ids = new HashSet<>();
                            yesterdayKinds.put(g.kindColorKey(), ids);
                        }
                        ids.add(g.id);
                    }
                }
                if (days <= COMBO_DAYS && worn.top != null && worn.bottom != null) {
                    recentCombos.add(comboKey(worn.outer, worn.top, worn.bottom));
                }
            }
        }

        /** 옷 한 벌의 신선도: 어제 −3, 2일 전 −2, 3일 전 −1 / 같은 종류·색을 어제 입음 −1 */
        double item(Garment g) {
            if (g == null) {
                return 0;
            }
            double s = 0;
            Integer days = daysAgo.get(g.id);
            if (days != null && days < FRESH_DAYS.length) {
                s += FRESH_DAYS[days];
            }
            Set<Long> ids = yesterdayKinds.get(g.kindColorKey());
            if (ids != null && !ids.contains(g.id)) {
                s += FRESH_SAME_KIND; // 같은 흰 티의 다른 한 벌을 어제 입었다
            }
            return s;
        }

        /** 같은 조합을 7일 안에 입었으면 −5 */
        double combo(Garment outer, Garment top, Garment bottom) {
            return recentCombos.contains(comboKey(outer, top, bottom)) ? FRESH_SAME_COMBO : 0;
        }

        /** 마지막으로 입은 지 며칠. 한 번도 안 입었으면 아주 큰 수 (돌려 입기 순서에 쓴다) */
        int daysSince(Garment g) {
            Integer days = daysAgo.get(g.id);
            return days != null ? days : Integer.MAX_VALUE;
        }
    }

    /** 아우터·상의·하의의 "같은 옷" 열쇠를 이은 글자. 아우터가 없으면 "-" */
    static String comboKey(Garment outer, Garment top, Garment bottom) {
        return (outer != null ? outer.sameKindKey() : "-") + " / "
                + (top != null ? top.sameKindKey() : "-") + " / "
                + (bottom != null ? bottom.sameKindKey() : "-");
    }

    // ═════════════════════════════ 후보 고르기 ═════════════════════════════

    /**
     * 칸 하나의 후보. 0단계(깨끗함, 게이지 80% 미만)에서 없으면
     * 1단계(곧 세탁, 100% 미만) → 2단계(세탁 필요까지) 순으로 조건을 푼다.
     * 세탁 중·드라이 맡김(UNAVAILABLE)은 어느 단계에서도 쓰지 않는다.
     *
     * @param allowAiring 아우터 칸이면 true: 환기 중인 옷도 감점하고 후보에 넣는다
     */
    private static List<Garment> pickWithRelax(List<Garment> closet, Predicate<Garment> inSlot,
                                               boolean allowAiring, String slot,
                                               Map<String, Integer> relax, Freshness fresh) {
        for (int level = 0; level <= 2; level++) {
            List<Garment> list = new ArrayList<>();
            for (Garment g : closet) {
                if (inSlot.test(g) && usable(g, level, allowAiring)) {
                    list.add(g);
                }
            }
            if (!list.isEmpty()) {
                relax.put(slot, level);
                return dedupe(list, fresh);
            }
        }
        return new ArrayList<>();
    }

    private static boolean usable(Garment g, int level, boolean allowAiring) {
        if (g.state == Garment.State.UNAVAILABLE) {
            return false;
        }
        if (g.state == Garment.State.AIRING && !allowAiring && level < 2) {
            return false; // 환기 중인 니트 등은 마지막 단계에서만
        }
        if (level == 0) return g.gauge < Garment.GAUGE_SOON;
        if (level == 1) return g.gauge < Garment.GAUGE_FULL;
        return true;
    }

    /**
     * 같은 종류·색·소재·두께의 옷이 여러 벌이면 하나만 남긴다 (조합 수를 줄이기 위해).
     * 남기는 옷 = 돌려 입기 순서: 환기 중이 아닌 것 → 게이지가 낮은 것 → 오래전에 입은 것 → id가 작은 것.
     * (8단계 전에는 게이지가 모두 0이라 "오래전에 입은 것"으로 돌려 입게 된다)
     */
    private static List<Garment> dedupe(List<Garment> list, Freshness fresh) {
        List<Garment> sorted = new ArrayList<>(list);
        Collections.sort(sorted, rotationOrder(fresh));
        Map<String, Garment> byKind = new LinkedHashMap<>();
        for (Garment g : sorted) {
            if (!byKind.containsKey(g.sameKindKey())) {
                byKind.put(g.sameKindKey(), g);
            }
        }
        return new ArrayList<>(byKind.values());
    }

    /** 돌려 입기 순서: 환기 중 아님 → 게이지 낮음 → 오래전에 입음 → id 작음 */
    private static Comparator<Garment> rotationOrder(Freshness fresh) {
        return Comparator
                .comparingInt((Garment g) -> g.state == Garment.State.AIRING ? 1 : 0)
                .thenComparingInt(g -> g.gauge)
                .thenComparingInt(g -> -fresh.daysSince(g))
                .thenComparingLong(g -> g.id);
    }

    /** 점수를 매기는 함수 모양 (Predicate처럼 람다로 넘긴다) */
    private interface SlotScore {
        double of(Garment g);
    }

    /**
     * 칸별 상위 8벌만 남긴다. 순서 = 온도 적합(×3) + 그 옷의 신선도(×2) 높은 순, 같으면 돌려 입기 순서.
     * 8벌 이하면 그대로 둔다.
     */
    private static List<Garment> keepTop(List<Garment> list, SlotScore fit, Freshness fresh) {
        if (list.size() <= SLOT_LIMIT) {
            return list;
        }
        List<Garment> sorted = new ArrayList<>(list);
        Comparator<Garment> byScore = Comparator.comparingDouble(
                (Garment g) -> -(FIT_WEIGHT * fit.of(g) + FRESH_WEIGHT * fresh.item(g)));
        Collections.sort(sorted, byScore.thenComparing(rotationOrder(fresh)));
        return new ArrayList<>(sorted.subList(0, SLOT_LIMIT));
    }

    /** 상의 하나로 상체 이너 목표에 얼마나 가까워질 수 있는지 (받쳐 입기 포함, 가장 좋은 경우) */
    private static double bestTopFit(Garment top, List<Garment> tees, List<Garment> thermals,
                                     double minFeels, int innerTarget) {
        double best = -Double.MAX_VALUE;
        for (Garment under : underOptions(top, tees, thermals, minFeels)) {
            best = Math.max(best, fitPenalty(top.warmth + underWarmthOf(under), innerTarget));
        }
        return best;
    }

    /** 바지 하나의 하의 감점 (하의 발열 내의를 받쳐 입는 경우까지 보고 가장 작은 값) */
    private static double bestBottomPenalty(Garment bottom, List<Garment> bottomThermals,
                                            WeatherAnalyzer.Summary w) {
        double best = Double.MAX_VALUE;
        for (Garment bu : bottomUnderOptions(bottomThermals)) {
            best = Math.min(best, BottomGrade.penalty(bottom.bottomGrade, bu != null,
                    w.minFeels, w.maxFeels));
        }
        return best;
    }

    /**
     * 받쳐 입을 옷 후보: 깨끗하고 세탁 필요(100%)가 아닌 것, 돌려 입기 순서(게이지 낮은 순).
     * @param category TOP이면 상의 안(티·발열 내의), BOTTOM이면 바지 안(하의 발열 내의)
     * @param thermal  true면 받쳐 입기 전용(발열 내의)만, false면 혼자도 입는 티만
     */
    private static List<Garment> underPool(List<Garment> closet, String category, boolean thermal,
                                           Freshness fresh) {
        List<Garment> list = new ArrayList<>();
        for (Garment g : closet) {
            boolean kind = category.equals(g.category()) && (thermal
                    ? g.subType.underOnly
                    : g.subType.underLayer && !g.subType.underOnly);
            if (kind && g.state == Garment.State.CLEAN && g.gauge < Garment.GAUGE_FULL) {
                list.add(g);
            }
        }
        Collections.sort(list, rotationOrder(fresh));
        return list;
    }

    /** 여름 실내용 얇은 겉옷: 보온 1짜리 깨끗한 아우터 중 게이지가 가장 낮은 것 */
    private static Garment pickCarry(List<Garment> closet) {
        Garment best = null;
        for (Garment g : closet) {
            if (ClothingCatalog.OUTER.equals(g.category()) && g.warmth == 1
                    && g.state == Garment.State.CLEAN && g.gauge < Garment.GAUGE_FULL
                    && (best == null || g.gauge < best.gauge)) {
                best = g;
            }
        }
        return best;
    }

    /** 옷장에 하의 발열 내의가 한 벌이라도 있는지 (세탁 중이어도 "가지고는 있음") */
    private static boolean hasBottomThermal(List<Garment> closet) {
        for (Garment g : closet) {
            if (ClothingCatalog.BOTTOM.equals(g.category()) && g.subType.underOnly) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNonMidOuter(List<Garment> outers) {
        for (Garment g : outers) {
            if (!g.subType.midLayer) {
                return true;
            }
        }
        return false;
    }

    /** 중간 레이어가 아닌 아우터 + 중간 레이어 조합의 최대 보온 */
    private static int bestOuterWithMid(List<Garment> outers, List<Garment> mids) {
        int best = 0;
        for (Garment outer : outers) {
            if (outer.subType.midLayer) {
                continue;
            }
            for (Garment mid : mids) {
                best = Math.max(best, outer.warmth + mid.warmth);
            }
        }
        return best;
    }

    // ═════════════════════════════ 조합 만들기 ═════════════════════════════

    /** 이 아우터 안에 입을 중간 레이어 후보 (없이 입는 경우는 null) */
    private static List<Garment> midOptions(Garment outer, List<Garment> mids, boolean allowed,
                                            boolean required) {
        List<Garment> options = new ArrayList<>();
        // 아우터가 없거나, 아우터 자체가 가디건 같은 중간 레이어면 그 안에 또 입지 않는다.
        if (!allowed || outer == null || outer.subType.midLayer) {
            options.add(null);
            return options;
        }
        for (Garment mid : mids) {
            if (mid.id != outer.id) {
                options.add(mid);
            }
        }
        if (!required || options.isEmpty()) {
            options.add(null);
        }
        return options;
    }

    /**
     * 이 상의 안에 받쳐 입을 옷 후보 (PLAN 4.1절 4단계).
     * - 니트(ALWAYS): 항상 받쳐 입는다. 받쳐 입을 옷이 모두 세탁 필요면 단독 허용
     * - 맨투맨·후드티(WHEN_COLD): 최저 12° 미만일 때만 티를 받쳐 입을 수 있다
     * - 발열 내의: 최저 5° 미만일 때만 (어느 상의든)
     */
    private static List<Garment> underOptions(Garment top, List<Garment> tees,
                                              List<Garment> thermals, double minFeels) {
        Garment tee = null;
        for (Garment t : tees) {
            if (t.id != top.id) { // 상의로 입은 그 티를 또 받쳐 입을 수는 없다
                tee = t;
                break;
            }
        }
        Garment thermal = thermals.isEmpty() ? null : thermals.get(0);

        List<Garment> options = new ArrayList<>();
        if (ClothingCatalog.LAYER_ALWAYS.equals(top.subType.layerUnder)) {
            if (tee != null) options.add(tee);
            if (thermal != null) options.add(thermal);
            if (options.isEmpty()) options.add(null); // 단독 허용
            return options;
        }
        options.add(null);
        boolean whenCold = ClothingCatalog.LAYER_WHEN_COLD.equals(top.subType.layerUnder)
                && minFeels < UNDER_WHEN_COLD;
        if (whenCold && tee != null) options.add(tee);
        if (thermal != null) options.add(thermal);
        return options;
    }

    /** 받쳐 입기 보온: 티 +1, 발열 내의 +2, 없음 0 */
    public static int underWarmthOf(Garment under) {
        if (under == null) return 0;
        return under.subType.underOnly ? UNDER_THERMAL : UNDER_TEE;
    }

    /** 바지 안에 입을 것: 없음(null) + 하의 발열 내의 1벌(게이지 가장 낮은 것, 최저 5° 미만일 때만) */
    private static List<Garment> bottomUnderOptions(List<Garment> bottomThermals) {
        List<Garment> options = new ArrayList<>();
        options.add(null);
        if (!bottomThermals.isEmpty()) {
            options.add(bottomThermals.get(0));
        }
        return options;
    }

    private static Outfit score(Garment outer, Garment mid, Garment top, Garment under,
                                Garment bottom, Garment bottomUnder, Targets t, Conditions c,
                                boolean heat, boolean cold, Freshness fresh, double random) {
        WeatherAnalyzer.Summary w = c.weather;
        // 상체 보온 합 (하의는 넣지 않는다)
        int inner = top.warmth + underWarmthOf(under);
        int total = inner + (outer != null ? outer.warmth : 0) + (mid != null ? mid.warmth : 0);

        // 하의: 활동 중 최저·최고 체감이 그 바지(+내의)의 적정 범위에서 얼마나 벗어나는지
        double bottomPenalty = BottomGrade.penalty(bottom.bottomGrade, bottomUnder != null,
                w.minFeels, w.maxFeels);

        // 온도 적합 (×3): 상체 이너·전체가 목표에 얼마나 맞는지 + 하의 감점
        double s = FIT_WEIGHT * (fitPenalty(inner, t.inner) + fitPenalty(total, t.total)
                - bottomPenalty);
        // 하의 감점이 같으면 발열 내의 없이 입는 쪽 (감점 차이는 최소 1점이라 0.3은 동점일 때만 영향)
        if (bottomUnder == null) s += NO_BOTTOM_THERMAL_BONUS;

        // 색 (×2): 겉으로 보이는 옷만. 받쳐 입기·하의 발열 내의는 거의 안 보여서 뺀다.
        List<String> colors = new ArrayList<>();
        if (outer != null) colors.add(outer.color);
        if (mid != null) colors.add(mid.color);
        colors.add(top.color);
        colors.add(bottom.color);
        s += COLOR_WEIGHT * ColorRules.outfitScore(colors);

        // 신선도 (×2): 최근에 입은 옷·같은 조합 감점
        double f = fresh.item(outer) + fresh.item(mid) + fresh.item(top) + fresh.item(bottom)
                + fresh.combo(outer, top, bottom);
        s += FRESH_WEIGHT * f;

        // 환기 중인 아우터는 감점
        if (outer != null && outer.state == Garment.State.AIRING) s += AIRING_PENALTY;
        if (mid != null && mid.state == Garment.State.AIRING) s += AIRING_PENALTY;

        // 날씨·상황 보정
        if (c.windy() && outer != null && outer.subType.windproof) s += WINDPROOF_BONUS;
        if (c.rainy() && isLightBottom(bottom.color)) s += RAIN_LIGHT_BOTTOM;
        if (c.smelly) {
            s += smellyAdjust(outer) + smellyAdjust(mid) + smellyAdjust(top);
        }
        if (heat) {
            if ("shorts".equals(bottom.subType.id)) s += HEAT_SHORTS;
            if ("linen".equals(top.material)) s += HEAT_LINEN;
            if ("linen".equals(bottom.material)) s += HEAT_LINEN;
            if (isBright(top.color)) s += HEAT_BRIGHT_TOP;
            if ("black".equals(top.color) || "navy".equals(top.color)) s += HEAT_DARK_TOP;
        }
        if (cold) {
            if (outer != null && "long_padding".equals(outer.subType.id)) s += COLD_PRIORITY;
            if (under != null && under.subType.underOnly) s += COLD_PRIORITY;
            if (bottom.bottomGrade == BottomGrade.WINTER) s += COLD_PRIORITY;
            if (bottomUnder != null) s += COLD_PRIORITY;
        }

        // 무작위 0~0.5 (점수가 비슷한 코디끼리 날마다 순서가 바뀐다)
        s += random;
        return new Outfit(outer, mid, top, under, bottom, bottomUnder, null, null,
                inner, total, bottomPenalty, s);
    }

    /** 냄새 배는 곳: 드라이·울 소재(코트, 울 니트·자켓 등) −2, 물세탁(세탁기) 가능한 옷 +1 */
    private static double smellyAdjust(Garment g) {
        if (g == null) return 0;
        boolean wool = "wool".equals(g.material) || "cashmere".equals(g.material)
                || "angora".equals(g.material);
        if ("DRY".equals(g.washMethod) || wool) return SMELLY_DRY;
        if ("MACHINE".equals(g.washMethod)) return SMELLY_WASHABLE;
        return 0;
    }

    /** 비 오는 날 피할 밝은 하의: 화이트·베이지·연청 */
    private static boolean isLightBottom(String color) {
        return "white".equals(color) || "beige".equals(color) || "light_denim".equals(color);
    }

    /** 폭염에 가산하는 밝은 색 */
    private static boolean isBright(String color) {
        return "white".equals(color) || "ivory".equals(color) || "beige".equals(color);
    }

    // ═════════════════════════════ 5단계: 신발·액세서리 ═════════════════════════════

    /**
     * 신발: 하의와의 색 점수 + 날씨 규칙. 비 → 흰 신발 감점, 검정·부츠 우선 / 눈·영하 → 부츠 /
     * 샌들은 활동 중 최저 체감 25° 이상일 때만. 신발이 없으면 null.
     */
    static Garment pickShoes(List<Garment> closet, Garment bottom, Conditions c) {
        WeatherAnalyzer.Summary w = c.weather;
        boolean rain = c.rainy();
        // 눈 정보는 API에서 따로 받지 않으므로 "비 + 기온 1° 이하"를 눈으로 본다
        boolean snowOrFreezing = Math.round(w.minTemp) < 0 || rain && Math.round(w.minTemp) <= 1;
        boolean sandalOk = Math.round(w.minFeels) >= SANDAL_MIN;

        Garment best = null;
        double bestScore = -Double.MAX_VALUE;
        for (Garment g : closet) {
            if (!ClothingCatalog.SHOES.equals(g.category()) || g.state == Garment.State.UNAVAILABLE) {
                continue;
            }
            boolean boots = "boots".equals(g.subType.id);
            if ("sandals".equals(g.subType.id) && !sandalOk) {
                continue;
            }
            double s = ColorRules.pairScore(g.color, bottom.color);
            if (rain) {
                if ("white".equals(g.color)) s += RAIN_WHITE_SHOES;
                if ("black".equals(g.color)) s += RAIN_DARK_SHOES;
                if (boots) s += RAIN_BOOTS;
            }
            if (snowOrFreezing && boots) s += SNOW_BOOTS;
            if (s > bestScore) { // 같은 점수면 먼저 나온(id가 작은) 신발
                best = g;
                bestScore = s;
            }
        }
        return best;
    }

    /**
     * 액세서리: 가진 경우에만. 목도리 체감 5° 이하, 장갑 0° 이하, 비니 −3° 이하 또는 강풍.
     * 같은 종류가 여러 개면 겉옷(아우터, 없으면 상의) 색과 어울리는 것.
     */
    static List<Garment> pickAccessories(List<Garment> closet, Garment colorRef, Conditions c) {
        long min = Math.round(c.weather.minFeels);
        List<Garment> result = new ArrayList<>();
        addAccessory(result, closet, "scarf", min <= SCARF_FEELS, colorRef);
        addAccessory(result, closet, "gloves", min <= GLOVES_FEELS, colorRef);
        addAccessory(result, closet, "beanie", min <= BEANIE_FEELS || c.windy(), colorRef);
        return result;
    }

    private static void addAccessory(List<Garment> result, List<Garment> closet, String subTypeId,
                                     boolean needed, Garment colorRef) {
        if (!needed) {
            return;
        }
        Garment best = null;
        double bestScore = -Double.MAX_VALUE;
        for (Garment g : closet) {
            if (!subTypeId.equals(g.subType.id) || g.state == Garment.State.UNAVAILABLE) {
                continue;
            }
            double s = colorRef != null ? ColorRules.pairScore(g.color, colorRef.color) : 0;
            if (s > bestScore) {
                best = g;
                bestScore = s;
            }
        }
        if (best != null) {
            result.add(best);
        }
    }

    // ═════════════════════════════ 6단계: 안내 문구 ═════════════════════════════

    private static void addRelaxNote(List<String> notes, Map<String, Integer> relax, String slot,
                                     String name) {
        Integer level = relax.get(slot);
        if (level == null || level == 0) {
            return;
        }
        if (level == 1) {
            notes.add("깨끗한 " + name + "가 없어요. 곧 세탁할 옷으로 골랐으니 오늘 빨래하세요.");
        } else {
            notes.add("깨끗한 " + name + "가 없어요. 세탁이 필요한 옷까지 골랐으니 오늘 꼭 빨래하세요.");
        }
    }

    /**
     * 코디 하나에 대한 안내 문구 (PLAN 4.1절 6단계).
     * @param t 목표 보온. null이면 "어제보다" 비교를 건너뛴다 (이미 확정한 코디를 다시 보여줄 때)
     */
    public static List<String> outfitNotes(Outfit o, Conditions c, Targets t) {
        List<String> notes = new ArrayList<>();
        WeatherAnalyzer.Summary w = c.weather;
        List<WeatherPoint> points = w.points;

        if (o.outer != null && o.outer.state == Garment.State.AIRING
                || o.mid != null && o.mid.state == Garment.State.AIRING) {
            notes.add("아직 환기 중인 아우터예요. 다른 아우터가 없어서 골랐어요.");
        }
        if (ClothingCatalog.LAYER_ALWAYS.equals(o.top.subType.layerUnder) && o.under == null) {
            notes.add("받쳐 입을 깨끗한 티가 없어서 " + o.top.subType.name
                    + "만 입어요. 티를 빨아 두세요.");
        }

        // ① 시간대별 상체: (이너 + 중간) ≥ W(T)면 아우터 벗어도 됨, 이너 ≥ W(T)면 중간 레이어도 벗어도 됨
        if (o.outer != null && !points.isEmpty()) {
            int midWarmth = o.mid != null ? o.mid.warmth : 0;
            boolean[] outerOff = new boolean[points.size()];
            boolean[] midOff = new boolean[points.size()];
            for (int i = 0; i < points.size(); i++) {
                int need = upperWarmthNeeded(points.get(i).feelsLike);
                outerOff[i] = o.innerWarmth + midWarmth >= need;
                midOff[i] = o.mid != null && o.innerWarmth >= need;
            }
            String outerRanges = hourRanges(points, outerOff);
            if (!outerRanges.isEmpty()) {
                String rest = o.mid != null ? " (" + o.mid.subType.name + "만 입기)" : "";
                notes.add(outerRanges + "엔 아우터(" + o.outer.subType.name + ")를 벗어도 돼요" + rest);
            }
            String midRanges = hourRanges(points, midOff);
            if (!midRanges.isEmpty()) {
                notes.add(midRanges + "엔 중간 레이어(" + o.mid.subType.name + ")도 벗어도 돼요");
            }
        }

        // ② 하의: 더움·추움 감점을 받았으면 그 시간대를 알려 준다
        boolean thermal = o.bottomUnder != null;
        int grade = o.bottom.bottomGrade;
        if (BottomGrade.hotPenalty(grade, thermal, w.maxFeels) > 0) {
            int upper = BottomGrade.upper(grade, thermal);
            boolean[] hot = new boolean[points.size()];
            for (int i = 0; i < points.size(); i++) {
                hot[i] = Math.round(points.get(i).feelsLike) > upper;
            }
            notes.add(prefix(hourRanges(points, hot), "낮") + "엔 바지가 더울 수 있어요"
                    + (thermal ? " (하의 발열 내의를 빼도 돼요)" : ""));
        }
        if (BottomGrade.coldPenalty(grade, thermal, w.minFeels) > 0) {
            int lower = BottomGrade.lower(grade, thermal);
            boolean[] chilly = new boolean[points.size()];
            for (int i = 0; i < points.size(); i++) {
                chilly[i] = Math.round(points.get(i).feelsLike) < lower;
            }
            notes.add(prefix(hourRanges(points, chilly), "아침·저녁") + "엔 바지가 조금 추울 수 있어요");
        }

        // ③ 어제보다: 상체는 어제 입은 보온 합 ↔ 오늘 상체 목표, 하의는 등급이 바뀌었는지
        WornOutfit yesterday = c.yesterday();
        if (t != null && yesterday != null && yesterday.top != null) {
            int before = yesterday.upperWarmth();
            int diff = t.total - before;
            String detail = " (상체 보온 어제 " + before + " → 오늘 필요 " + t.total + ")";
            if (diff >= 3) notes.add("어제보다 훨씬 두껍게 입으세요" + detail);
            else if (diff >= 1) notes.add("어제보다 한 단계 두껍게 입으세요" + detail);
            else if (diff <= -3) notes.add("어제보다 훨씬 얇게 입어도 돼요" + detail);
            else if (diff <= -1) notes.add("어제보다 한 단계 얇게 입어도 돼요" + detail);
        }
        if (yesterday != null && yesterday.bottom != null
                && yesterday.bottom.bottomGrade != BottomGrade.NONE
                && yesterday.bottom.bottomGrade != grade) {
            notes.add(bottomChangeNote(yesterday.bottom.bottomGrade, grade));
        }

        // ④ 비·냄새 상황
        if (w.rainStart != null) {
            String when = w.rainStart.getMinute() != 0 ? "지금" : w.rainStart.getHour() + "시";
            notes.add(when + "부터 비 예보예요. 우산을 챙기세요.");
        }
        if (c.smelly) {
            notes.add("고깃집 가면 겉옷은 가게 비닐 커버에 넣고, 귀가 후 바로 환기하세요.");
        }
        return notes;
    }

    /** "바지는 기모로 (어제 사계절 긴바지 → 오늘 겨울 바지)" */
    static String bottomChangeNote(int before, int after) {
        String change = "(어제 " + BottomGrade.name(before) + " → 오늘 " + BottomGrade.name(after) + ")";
        if (after == BottomGrade.WINTER) {
            return "바지는 기모로 " + change;
        }
        if (after > before) {
            return "바지는 어제보다 따뜻한 걸로 " + change;
        }
        return "바지는 어제보다 얇은 걸로 " + change;
    }

    private static String prefix(String ranges, String fallback) {
        return ranges.isEmpty() ? fallback : ranges;
    }

    /**
     * 조건에 맞는 시간 칸들을 이어진 구간으로 묶어 글자로: "12~15시", 여러 구간이면 "9시, 13~15시".
     * 하나도 없으면 빈 글자.
     */
    static String hourRanges(List<WeatherPoint> points, boolean[] match) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < points.size()) {
            if (!match[i]) {
                i++;
                continue;
            }
            int j = i;
            while (j + 1 < points.size() && match[j + 1]) {
                j++;
            }
            LocalDateTime from = points.get(i).time;
            LocalDateTime to = points.get(j).time;
            if (sb.length() > 0) sb.append(", ");
            sb.append(from.getHour());
            if (j > i && to.getHour() != from.getHour()) {
                sb.append('~').append(to.getHour());
            }
            sb.append('시');
            i = j + 1;
        }
        return sb.toString();
    }

    // ═════════════════════════════ 확정 코디·바꾸기 ═════════════════════════════

    /**
     * 옷들을 받아 코디 하나로 만든다 (보온 합·하의 감점·안내 문구 계산).
     * 확정한 코디를 다시 보여주거나, 사용자가 옷을 바꿨을 때 쓴다. 점수(score)는 0으로 둔다.
     * @param t 목표 보온. null이면 "어제보다" 안내를 붙이지 않는다
     */
    public static Outfit assemble(Garment outer, Garment mid, Garment top, Garment under,
                                  Garment bottom, Garment bottomUnder, Garment shoes,
                                  List<Garment> accessories, Conditions c, Targets t) {
        if (outer == null && mid != null) { // 아우터를 빼면 중간 레이어가 겉옷이 된다
            outer = mid;
            mid = null;
        }
        int inner = top.warmth + underWarmthOf(under);
        int total = inner + (outer != null ? outer.warmth : 0) + (mid != null ? mid.warmth : 0);
        double bottomPenalty = BottomGrade.penalty(bottom.bottomGrade, bottomUnder != null,
                c.weather.minFeels, c.weather.maxFeels);
        Outfit o = new Outfit(outer, mid, top, under, bottom, bottomUnder, shoes,
                new ArrayList<>(accessories != null ? accessories : new ArrayList<>()),
                inner, total, bottomPenalty, 0);
        o.notes.addAll(outfitNotes(o, c, t));
        return o;
    }

    /** 칸 하나를 다른 옷으로 바꾼 코디. g가 null이면 그 칸을 비운다 (상의·하의는 비울 수 없음). */
    public static Outfit swap(Outfit o, String slot, Garment g, Conditions c, Targets t) {
        Garment outer = o.outer, mid = o.mid, top = o.top, under = o.under;
        Garment bottom = o.bottom, bottomUnder = o.bottomUnder, shoes = o.shoes;
        switch (slot) {
            case SLOT_OUTER: outer = g; break;
            case SLOT_MID: mid = g; break;
            case SLOT_TOP: if (g != null) top = g; break;
            case SLOT_UNDER: under = g; break;
            case SLOT_BOTTOM: if (g != null) bottom = g; break;
            case SLOT_BOTTOM_UNDER: bottomUnder = g; break;
            case SLOT_SHOES: shoes = g; break;
            default: break;
        }
        // 같은 옷을 두 칸에 입을 수는 없다
        if (under != null && under.id == top.id) under = null;
        if (mid != null && outer != null && mid.id == outer.id) mid = null;
        return assemble(outer, mid, top, under, bottom, bottomUnder, shoes, o.accessories, c, t);
    }

    /** 액세서리 index번째를 바꾼다. g가 null이면 뺀다, index가 목록 크기면 새로 더한다. */
    public static Outfit swapAccessory(Outfit o, int index, Garment g, Conditions c, Targets t) {
        List<Garment> accs = new ArrayList<>(o.accessories);
        if (index < accs.size()) {
            if (g == null) accs.remove(index);
            else accs.set(index, g);
        } else if (g != null) {
            accs.add(g);
        }
        return assemble(o.outer, o.mid, o.top, o.under, o.bottom, o.bottomUnder, o.shoes, accs, c, t);
    }

    /** 이 칸을 비워도 되는지 (상의·하의는 꼭 있어야 한다) */
    public static boolean isOptional(String slot) {
        return !SLOT_TOP.equals(slot) && !SLOT_BOTTOM.equals(slot);
    }

    /**
     * "다른 옷으로 바꾸기"에 보여줄 후보. 세탁 중·드라이 맡김은 빼고, 같은 옷 여러 벌은 하나만,
     * 지금 그 칸에 입은 옷도 뺀다.
     */
    public static List<Garment> alternatives(List<Garment> closet, String slot, Outfit o) {
        List<Garment> list = new ArrayList<>();
        for (Garment g : closet) {
            if (g.state == Garment.State.UNAVAILABLE || !fitsSlot(g, slot, o)) {
                continue;
            }
            list.add(g);
        }
        Freshness none = new Freshness(LocalDate.MIN, new ArrayList<>());
        List<Garment> unique = dedupe(list, none);
        Garment current = current(o, slot);
        List<Garment> result = new ArrayList<>();
        for (Garment g : unique) {
            if (current == null || g.id != current.id) {
                result.add(g);
            }
        }
        return result;
    }

    private static boolean fitsSlot(Garment g, String slot, Outfit o) {
        String cat = g.category();
        switch (slot) {
            case SLOT_OUTER:
                return ClothingCatalog.OUTER.equals(cat);
            case SLOT_MID:
                return ClothingCatalog.OUTER.equals(cat) && g.subType.midLayer
                        && (o.outer == null || g.id != o.outer.id);
            case SLOT_TOP:
                return ClothingCatalog.TOP.equals(cat) && !g.subType.underOnly;
            case SLOT_UNDER:
                return ClothingCatalog.TOP.equals(cat) && g.subType.underLayer && g.id != o.top.id;
            case SLOT_BOTTOM:
                return BottomGrade.isPants(g.subType);
            case SLOT_BOTTOM_UNDER:
                return ClothingCatalog.BOTTOM.equals(cat) && g.subType.underOnly;
            case SLOT_SHOES:
                return ClothingCatalog.SHOES.equals(cat);
            case SLOT_ACC:
                return ClothingCatalog.ACC.equals(cat) && !hasId(o.accessories, g.id);
            default:
                return false;
        }
    }

    private static boolean hasId(List<Garment> list, long id) {
        for (Garment g : list) {
            if (g.id == id) {
                return true;
            }
        }
        return false;
    }

    private static Garment current(Outfit o, String slot) {
        switch (slot) {
            case SLOT_OUTER: return o.outer;
            case SLOT_MID: return o.mid;
            case SLOT_TOP: return o.top;
            case SLOT_UNDER: return o.under;
            case SLOT_BOTTOM: return o.bottom;
            case SLOT_BOTTOM_UNDER: return o.bottomUnder;
            case SLOT_SHOES: return o.shoes;
            default: return null;
        }
    }
}
