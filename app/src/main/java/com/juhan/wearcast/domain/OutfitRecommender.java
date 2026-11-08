package com.juhan.wearcast.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 코디 추천 (PLAN 4.1절). 6단계에서는 "보온" 부분만 구현했다.
 *   보온은 "상체는 보온 합, 하의는 등급별 적정 체감 범위"로 나눠서 본다.
 *   (아우터는 다리를 거의 덮지 않으므로 하의를 보온 합에 섞으면 추운 날 바지가 얇게 나온다)
 *   2단계 목표 보온: 상체 W(T) 표 → 상체 전체·이너·아우터 목표, 실내 규칙, 아우터 부족분을 이너로, 폭염·한파
 *   3단계 후보 고르기: 깨끗한 옷부터, 없으면 곧 세탁 → 세탁 필요 순으로 단계적 완화
 *   4단계 몸통 조합: 아우터 × 중간 레이어 × 상의 × 받쳐 입기 × 하의 × 하의 발열 내의를 모두 만들어 보고 점수가 높은 순
 * 색·신선도·무작위 점수, 신발·액세서리, 시간대별 안내는 7단계에서 더한다.
 *
 * 입력 날씨는 WeatherAnalyzer가 활동 시간만 잘라 만든 요약(최저·최고 체감, 기온 차)이다.
 */
public final class OutfitRecommender {

    // 칸(슬롯) 이름 (완화 단계를 칸마다 기록할 때 쓴다)
    public static final String SLOT_OUTER = "OUTER";
    public static final String SLOT_TOP = "TOP";
    public static final String SLOT_BOTTOM = "BOTTOM";

    // ───── PLAN 4.1절 숫자 ─────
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

    // ───── 점수 ─────
    static final double FIT_WEIGHT = 3;        // 온도 적합 ×3
    static final double SHORT_FACTOR = 1.5;    // 모자라면 1.5배 감점
    static final double AIRING_PENALTY = -3;   // 환기 중 아우터 −3
    static final double NO_BOTTOM_THERMAL_BONUS = 0.3; // 하의 감점이 같으면 하의 발열 내의 없는 쪽 (덜 껴입기)
    // 폭염·한파 가산·감점 (PLAN에 숫자가 없어 정한 값. 온도 적합 1칸 차이(3점)보다 작게 했다)
    static final double HEAT_SHORTS = 2;       // 폭염: 반바지 +2
    static final double HEAT_LINEN = 1;        // 폭염: 린넨 +1
    static final double HEAT_BRIGHT_TOP = 1;   // 폭염: 밝은 색 상의 +1
    static final double HEAT_DARK_TOP = -2;    // 폭염: 검정·네이비 상의 −2 (열 흡수)
    static final double COLD_PRIORITY = 1;     // 한파: 롱패딩·발열 내의·겨울 바지·하의 발열 내의 +1

    static final int RESULT_COUNT = 3;         // 1~3순위

    private OutfitRecommender() {
    }

    // ═════════════════════════════ 입력·출력 ═════════════════════════════

    /** 추천 조건: 활동 시간의 날씨 요약 + 사용자가 체크한 상황 */
    public static class Conditions {
        public final WeatherAnalyzer.Summary weather;
        /** 활동 시간 길이 (시간) */
        public final double activityHours;
        /** "실내에 오래 있음" */
        public final boolean indoor;
        /** "땀 많이 흘릴 예정" (8단계 세탁 게이지에서 쓴다) */
        public final boolean sweaty;
        /** "냄새 배는 곳 갈 예정" (7단계 날씨·상황 보정에서 쓴다) */
        public final boolean smelly;

        public Conditions(WeatherAnalyzer.Summary weather, double activityHours, boolean indoor,
                          boolean sweaty, boolean smelly) {
            this.weather = weather;
            this.activityHours = activityHours;
            this.indoor = indoor;
            this.sweaty = sweaty;
            this.smelly = smelly;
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

    /** 코디 하나 (몸통). 없는 칸은 null. */
    public static class Outfit {
        public final Garment outer;
        public final Garment mid;
        public final Garment top;
        public final Garment under;
        public final Garment bottom;
        /** 바지 안에 받쳐 입은 하의 발열 내의. 없으면 null */
        public final Garment bottomUnder;
        /** 상체 이너 보온 = 상의 + 받쳐 입기(+1/+2) */
        public final int innerWarmth;
        /** 상체 전체 보온 = 이너 + 아우터 + 중간 레이어 */
        public final int totalWarmth;
        /** 하의 감점 (0이면 활동 중 체감이 그 바지의 적정 범위 안) */
        public final double bottomPenalty;
        public final double score;

        Outfit(Garment outer, Garment mid, Garment top, Garment under, Garment bottom,
               Garment bottomUnder, int innerWarmth, int totalWarmth, double bottomPenalty,
               double score) {
            this.outer = outer;
            this.mid = mid;
            this.top = top;
            this.under = under;
            this.bottom = bottom;
            this.bottomUnder = bottomUnder;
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
        /** 안내 문구 */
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
                false, SLOT_TOP, relax);
        List<Garment> bottoms = pickWithRelax(closet,
                g -> BottomGrade.isPants(g.subType), // 하의 발열 내의는 혼자 입지 않으니 뺀다
                false, SLOT_BOTTOM, relax);
        addRelaxNote(notes, relax, SLOT_TOP, "상의");
        addRelaxNote(notes, relax, SLOT_BOTTOM, "하의");

        // 받쳐 입는 옷: 거의 안 보이므로 색과 상관없이 깨끗한 것 중 게이지 낮은 것 (세탁 필요는 제외)
        boolean thermalDay = minFeels < THERMAL_BELOW;
        List<Garment> tees = underPool(closet, ClothingCatalog.TOP, false);
        List<Garment> thermals = thermalDay ? underPool(closet, ClothingCatalog.TOP, true) : new ArrayList<>();
        List<Garment> bottomThermals = thermalDay
                ? underPool(closet, ClothingCatalog.BOTTOM, true) : new ArrayList<>();

        // ───── 아우터·중간 레이어 ─────
        List<Garment> outers = new ArrayList<>();
        List<Garment> mids = new ArrayList<>();
        boolean midAllowed = false;
        boolean midRequired = false;
        int innerBase = inner;
        Garment carry = null;

        if (outerTarget > 0) {
            outers = pickWithRelax(closet, g -> ClothingCatalog.OUTER.equals(g.category()),
                    true, SLOT_OUTER, relax);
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
            notes.add("한파: 노출 부위를 가리고 목도리·장갑·비니와 핫팩을 챙기세요.");
            if (!hasBottomThermal(closet)) {
                notes.add("하의 발열 내의가 있으면 더 따뜻해요.");
            }
        }

        if (tops.isEmpty() || bottoms.isEmpty()) {
            if (tops.isEmpty()) notes.add("입을 수 있는 상의가 없어요. 빨래하거나 옷장에 상의를 등록해 주세요.");
            if (bottoms.isEmpty()) notes.add("입을 수 있는 하의가 없어요. 빨래하거나 옷장에 하의를 등록해 주세요.");
            return new Result(targets, new ArrayList<>(), carry, notes, heat, cold, relax);
        }

        // ───── 4단계: 몸통 조합을 모두 만들어 점수 매기기 ─────
        List<Garment> outerOptions = new ArrayList<>();
        outerOptions.add(null); // 아우터 없이 입는 경우
        if (outerTarget > 0) {
            outerOptions.addAll(outers);
        }

        List<Outfit> all = new ArrayList<>();
        for (Garment outer : outerOptions) {
            for (Garment mid : midOptions(outer, mids, midAllowed, midRequired)) {
                for (Garment top : tops) {
                    for (Garment under : underOptions(top, tees, thermals, minFeels)) {
                        for (Garment bottom : bottoms) {
                            // 하의 칸 = 바지 × (발열 내의 없음 / 하의 발열 내의)
                            for (Garment bottomUnder : bottomUnderOptions(bottomThermals)) {
                                all.add(score(outer, mid, top, under, bottom, bottomUnder,
                                        targets, w, heat, cold));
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
        List<Outfit> ranked = new ArrayList<>(all.subList(0, Math.min(RESULT_COUNT, all.size())));

        addOutfitNotes(notes, ranked.get(0));
        return new Result(targets, ranked, carry, notes, heat, cold, relax);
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
                                               Map<String, Integer> relax) {
        for (int level = 0; level <= 2; level++) {
            List<Garment> list = new ArrayList<>();
            for (Garment g : closet) {
                if (inSlot.test(g) && usable(g, level, allowAiring)) {
                    list.add(g);
                }
            }
            if (!list.isEmpty()) {
                relax.put(slot, level);
                return dedupe(list);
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
     * 같은 종류·색·소재·보온의 옷이 여러 벌이면 하나만 남긴다 (조합 수를 줄이기 위해).
     * 남기는 옷: 환기 중이 아닌 것 → 게이지가 낮은 것 → id가 작은 것.
     */
    private static List<Garment> dedupe(List<Garment> list) {
        List<Garment> sorted = new ArrayList<>(list);
        Collections.sort(sorted, Comparator
                .comparingInt((Garment g) -> g.state == Garment.State.AIRING ? 1 : 0)
                .thenComparingInt(g -> g.gauge)
                .thenComparingLong(g -> g.id));
        Map<String, Garment> byKind = new LinkedHashMap<>();
        for (Garment g : sorted) {
            if (!byKind.containsKey(g.sameKindKey())) {
                byKind.put(g.sameKindKey(), g);
            }
        }
        return new ArrayList<>(byKind.values());
    }

    /**
     * 받쳐 입을 옷 후보: 깨끗하고 세탁 필요(100%)가 아닌 것, 게이지 낮은 순.
     * @param category TOP이면 상의 안(티·발열 내의), BOTTOM이면 바지 안(하의 발열 내의)
     * @param thermal  true면 받쳐 입기 전용(발열 내의)만, false면 혼자도 입는 티만
     */
    private static List<Garment> underPool(List<Garment> closet, String category, boolean thermal) {
        List<Garment> list = new ArrayList<>();
        for (Garment g : closet) {
            boolean kind = category.equals(g.category()) && (thermal
                    ? g.subType.underOnly
                    : g.subType.underLayer && !g.subType.underOnly);
            if (kind && g.state == Garment.State.CLEAN && g.gauge < Garment.GAUGE_FULL) {
                list.add(g);
            }
        }
        Collections.sort(list, Comparator.comparingInt((Garment g) -> g.gauge)
                .thenComparingLong(g -> g.id));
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
                                Garment bottom, Garment bottomUnder, Targets t,
                                WeatherAnalyzer.Summary w, boolean heat, boolean cold) {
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

        // 환기 중인 아우터는 감점
        if (outer != null && outer.state == Garment.State.AIRING) s += AIRING_PENALTY;
        if (mid != null && mid.state == Garment.State.AIRING) s += AIRING_PENALTY;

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
        // 하의 발열 내의는 겉으로 안 보이므로 색 점수(7단계)에는 넣지 않는다.
        return new Outfit(outer, mid, top, under, bottom, bottomUnder, inner, total, bottomPenalty, s);
    }

    /** 폭염에 가산하는 밝은 색 */
    private static boolean isBright(String color) {
        return "white".equals(color) || "ivory".equals(color) || "beige".equals(color);
    }

    // ═════════════════════════════ 안내 문구 ═════════════════════════════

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

    /** 1순위 코디에 대한 안내 */
    private static void addOutfitNotes(List<String> notes, Outfit best) {
        if (best.outer != null && best.outer.state == Garment.State.AIRING
                || best.mid != null && best.mid.state == Garment.State.AIRING) {
            notes.add("아직 환기 중인 아우터예요. 다른 아우터가 없어서 골랐어요.");
        }
        if (ClothingCatalog.LAYER_ALWAYS.equals(best.top.subType.layerUnder) && best.under == null) {
            notes.add("받쳐 입을 깨끗한 티가 없어서 " + best.top.subType.name
                    + "만 입어요. 티를 빨아 두세요.");
        }
    }
}
