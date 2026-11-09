package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 코디 추천 1차 (보온·레이어) 테스트. PLAN 4.1절 2~4단계.
 * 날씨는 WeatherAnalyzer의 요약(활동 시간 최저·최고 체감, 기온 차)을 그대로 입력으로 쓴다.
 */
public class OutfitRecommenderTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 8);
    private static ClothingCatalog catalog;
    private static long nextId = 1;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    // ───────────── 도우미 ─────────────

    private static Garment g(String subType, String color, String material) {
        return g(subType, color, material, 0, Garment.State.CLEAN);
    }

    /** 두께(얇음·보통·두꺼움)를 정한 옷 */
    private static Garment g(String subType, String color, String material, int warmthAdj) {
        return new Garment(nextId++, catalog.subType(subType), color, material, warmthAdj, 0,
                Garment.State.CLEAN);
    }

    private static Garment g(String subType, String color, String material, int gauge,
                             Garment.State state) {
        return new Garment(nextId++, catalog.subType(subType), color, material, 0, gauge, state);
    }

    /** 기온 = 체감인 간단한 1시간 칸들 (hour, temp, hour, temp, …) */
    private static WeatherAnalyzer.Summary summary(double... hourTemp) {
        List<WeatherPoint> points = new ArrayList<>();
        for (int i = 0; i < hourTemp.length; i += 2) {
            points.add(new WeatherPoint(DAY.atTime((int) hourTemp[i], 0),
                    hourTemp[i + 1], hourTemp[i + 1], 0, 0, null));
        }
        return WeatherAnalyzer.summarize(points);
    }

    private static OutfitRecommender.Conditions cond(WeatherAnalyzer.Summary s, double hours,
                                                     boolean indoor) {
        return new OutfitRecommender.Conditions(s, hours, indoor, false, false, DAY);
    }

    /** 공통 안내(r.notes)나 1순위 코디의 안내(best().notes)에 글자가 있는지 */
    private static boolean hasNote(OutfitRecommender.Result r, String text) {
        List<String> all = new ArrayList<>(r.notes);
        if (r.best() != null) {
            all.addAll(r.best().notes);
        }
        for (String note : all) {
            if (note.contains(text)) {
                return true;
            }
        }
        return false;
    }

    /** 흔한 기본 옷장 (아우터·상의·하의) */
    private static List<Garment> basicCloset() {
        return new ArrayList<>(Arrays.asList(
                g("padding", "black", "down"),
                g("coat", "black", "wool"),
                g("ma1", "khaki", "nylon"),
                g("hood_zip", "gray", "cotton"),
                g("cardigan", "navy", "cotton_acrylic"),
                g("short_tee", "white", "cotton"),
                g("short_tee", "black", "cotton"),
                g("long_tee", "white", "cotton"),
                g("shirt", "white", "cotton"),
                g("sweatshirt", "gray", "cotton"),
                g("knit", "black", "cotton_acrylic"),
                g("thermal", "black", "polyester_rayon"),
                g("jeans", "light_denim", "denim"),
                g("slacks", "black", "polyester"),
                g("shorts", "black", "cotton")));
    }

    // ───────────── W(T) 표 ─────────────

    @Test
    public void 상체_W표_구간_경계() {
        // 원래 옷차림표에서 하의 몫을 뺀 값
        assertEquals(1, OutfitRecommender.upperWarmthNeeded(28));
        assertEquals(1, OutfitRecommender.upperWarmthNeeded(23));
        assertEquals(2, OutfitRecommender.upperWarmthNeeded(22));
        assertEquals(2, OutfitRecommender.upperWarmthNeeded(20));
        assertEquals(3, OutfitRecommender.upperWarmthNeeded(19));
        assertEquals(3, OutfitRecommender.upperWarmthNeeded(17));
        assertEquals(4, OutfitRecommender.upperWarmthNeeded(16));
        assertEquals(4, OutfitRecommender.upperWarmthNeeded(12));
        assertEquals(6, OutfitRecommender.upperWarmthNeeded(11));
        assertEquals(6, OutfitRecommender.upperWarmthNeeded(9));
        assertEquals(7, OutfitRecommender.upperWarmthNeeded(8));
        assertEquals(7, OutfitRecommender.upperWarmthNeeded(5));
        assertEquals(8, OutfitRecommender.upperWarmthNeeded(4));
        assertEquals(8, OutfitRecommender.upperWarmthNeeded(0));
        assertEquals(9, OutfitRecommender.upperWarmthNeeded(-1));
        assertEquals(9, OutfitRecommender.upperWarmthNeeded(-5));
        assertEquals(10, OutfitRecommender.upperWarmthNeeded(-6));
        assertEquals(10, OutfitRecommender.upperWarmthNeeded(-10));
        assertEquals(11, OutfitRecommender.upperWarmthNeeded(-11));
    }

    @Test
    public void W표는_반올림한_정수로_찾는다() {
        assertEquals(4, OutfitRecommender.upperWarmthNeeded(11.6)); // 12로 반올림
        assertEquals(6, OutfitRecommender.upperWarmthNeeded(11.4)); // 11
    }

    @Test
    public void 표의_대표_옷차림이_상체_W와_맞는다() {
        // 12~16°: 자켓 2 + 긴팔 티 2 = 4 (청바지는 보온 합에 넣지 않는다)
        int outfit = catalog.subType("jacket").warmth + catalog.subType("long_tee").warmth;
        assertEquals(OutfitRecommender.upperWarmthNeeded(14), outfit);
        // 23° 이상: 반팔 티 1
        assertEquals(OutfitRecommender.upperWarmthNeeded(30), catalog.subType("short_tee").warmth);
    }

    // ───────────── 요청한 테스트 6가지 ─────────────

    @Test
    public void 낮_12시부터_15시만_활동하면_아우터_없음() {
        // 아침·저녁은 춥고 낮만 따뜻한 날
        WeatherPoint current = new WeatherPoint(DAY.atTime(6, 0), 4, 4, 0, 0, null);
        List<WeatherPoint> forecast = Arrays.asList(
                new WeatherPoint(DAY.atTime(9, 0), 9, 9, 0, 0, null),
                new WeatherPoint(DAY.atTime(12, 0), 21, 21, 0, 0, null),
                new WeatherPoint(DAY.atTime(15, 0), 22, 22, 0, 0, null),
                new WeatherPoint(DAY.atTime(18, 0), 14, 14, 0, 0, null));
        List<WeatherPoint> hourly = WeatherAnalyzer.toHourly(current, forecast);
        LocalDateTime now = DAY.atTime(6, 0);

        WeatherAnalyzer.Summary afternoon = WeatherAnalyzer.analyzeActivity(
                hourly, DAY, LocalTime.of(12, 0), LocalTime.of(15, 0), now);
        OutfitRecommender.Result r = OutfitRecommender.recommend(basicCloset(), cond(afternoon, 3, false));
        assertTrue(r.targets.outer <= 0);
        assertNull(r.best().outer);
        assertNull(r.best().mid);

        // 같은 날 9~18시 활동이면 아우터가 필요하다
        WeatherAnalyzer.Summary allDay = WeatherAnalyzer.analyzeActivity(
                hourly, DAY, LocalTime.of(9, 0), LocalTime.of(18, 0), now);
        OutfitRecommender.Result r2 = OutfitRecommender.recommend(basicCloset(), cond(allDay, 9, false));
        assertNotNull(r2.best().outer);
    }

    @Test
    public void 기온_차_8도_이상이면_중간_레이어() {
        // 최저 8° → 상체 W 7, 최고 17° → W 3 : 이너 3, 아우터 4, 기온 차 9°
        WeatherAnalyzer.Summary s = summary(9, 8, 12, 14, 15, 17, 18, 12);
        OutfitRecommender.Result r = OutfitRecommender.recommend(basicCloset(), cond(s, 9, false));
        OutfitRecommender.Outfit best = r.best();
        assertNotNull(best.outer);
        assertNotNull(best.mid);
        assertTrue(best.mid.subType.midLayer);
        assertFalse(best.outer.subType.midLayer); // 겉에는 중간 레이어가 아닌 아우터
    }

    @Test
    public void 기온_차가_작으면_중간_레이어_없음() {
        // 12~15° (기온 차 3°): 상체 W 4 / 4 → 아우터 0
        WeatherAnalyzer.Summary s = summary(9, 12, 12, 15, 15, 15, 18, 13);
        OutfitRecommender.Result r = OutfitRecommender.recommend(basicCloset(), cond(s, 9, false));
        assertNull(r.best().mid);
    }

    @Test
    public void 니트는_항상_받쳐_입는다() {
        // 13~15°: 상체 이너 목표 4. 니트 3 + 티 1 = 4
        WeatherAnalyzer.Summary s = summary(9, 13, 12, 15, 15, 15, 18, 14);
        List<Garment> closet = Arrays.asList(
                g("knit", "black", "cotton_acrylic"),
                g("short_tee", "white", "cotton"),
                g("shirt", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));

        assertEquals("knit", r.best().top.subType.id);
        assertNotNull(r.best().under);
        for (OutfitRecommender.Outfit o : r.outfits) {
            if (o.top.subType.id.equals("knit")) {
                assertNotNull("니트는 받쳐 입기 없이 나오면 안 된다", o.under);
            }
        }
    }

    @Test
    public void 받쳐_입을_티가_모두_세탁_필요면_니트_단독_허용() {
        WeatherAnalyzer.Summary s = summary(9, 13, 12, 15, 15, 15, 18, 14);
        List<Garment> closet = Arrays.asList(
                g("knit", "black", "cotton_acrylic"),
                g("short_tee", "white", "cotton", 100, Garment.State.CLEAN), // 세탁 필요
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals("knit", r.best().top.subType.id);
        assertNull(r.best().under);
        assertTrue(hasNote(r, "받쳐 입을"));
    }

    @Test
    public void 영하_10도_실내에_오래_있으면_이너를_보충한다() {
        // 최저 −10° → 상체 전체 10, 최고 −8° → 이너 4(최대 4) → 실내라서 2. 아우터 목표 8.
        // 가진 아우터는 코트 4 + 가디건 1 = 5 → 모자란 3을 이너로 넘겨 상체 이너 목표 5.
        WeatherAnalyzer.Summary s = summary(9, -10, 12, -8, 15, -8, 18, -10);
        List<Garment> closet = Arrays.asList(
                g("coat", "black", "wool"),
                g("cardigan", "navy", "cotton_acrylic"),
                g("long_tee", "white", "cotton"),
                g("knit", "ivory", "cotton_acrylic"),
                g("short_tee", "white", "cotton"),
                g("thermal", "black", "polyester_rayon"),
                g("jeans", "light_denim", "denim"),
                g("fleece_pants", "black", "cotton"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, true));

        assertEquals(10, r.targets.total);
        assertEquals(5, r.targets.inner);
        assertEquals(3, r.targets.innerRaised);
        OutfitRecommender.Outfit best = r.best();
        assertEquals(5, best.innerWarmth); // 니트 3 + 발열 내의 +2
        assertEquals(10, best.totalWarmth); // + 코트 4 + 가디건 1
        assertEquals("thermal", best.under.subType.id); // 한파: 발열 내의 우선
        assertEquals("fleece_pants", best.bottom.subType.id); // 한파: 겨울 바지 (−10~14°)
        assertTrue(hasNote(r, "맞는 아우터가 없어요"));
        assertTrue(hasNote(r, "하의 발열 내의가 있으면")); // 옷장에 하의 발열 내의가 없다
    }

    // ───────────── 하의: 등급별 적정 체감 범위 ─────────────

    @Test
    public void 체감_3도면_청바지보다_기모_바지() {
        // 청바지(사계절 6~25°)는 3° → (6−3)÷3×1.5 = 1.5 감점, 기모 바지(겨울 −10~14°)는 0
        WeatherAnalyzer.Summary s = summary(9, 3, 12, 3, 15, 3, 18, 3);
        List<Garment> closet = Arrays.asList(
                g("coat", "black", "wool"),
                g("ma1", "khaki", "nylon"),
                g("long_tee", "white", "cotton"),
                g("thermal", "black", "polyester_rayon"),
                g("jeans", "light_denim", "denim"),
                g("fleece_pants", "black", "cotton"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));

        assertEquals(8, r.targets.total); // 상체 W(3)
        assertEquals(4, r.targets.inner);
        OutfitRecommender.Outfit best = r.best();
        assertEquals("fleece_pants", best.bottom.subType.id);
        assertEquals(0, best.bottomPenalty, 0.001);
        assertEquals(4, best.innerWarmth); // 긴팔 티 2 + 발열 내의 +2 (하의는 합에 안 들어감)
    }

    @Test
    public void 체감_33도면_얇은_반바지() {
        // 얇은 반바지(25° 이상) 0 / 두꺼운 반바지(반바지 23~30°) 34° → 4÷3 / 청바지 → 9÷3
        WeatherAnalyzer.Summary s = summary(9, 30, 12, 33, 15, 34, 18, 31);
        Garment thin = g("shorts", "beige", "cotton", ClothingCatalog.THIN);
        Garment thick = g("shorts", "black", "cotton", ClothingCatalog.THICK);
        List<Garment> closet = Arrays.asList(thin, thick,
                g("short_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals(thin.id, r.best().bottom.id);
    }

    @Test
    public void 체감_3도_청바지뿐이면_하의_발열_내의를_받쳐_입는다() {
        // 청바지 + 내의 → 범위 0~19°라 3°에서 감점 0
        WeatherAnalyzer.Summary s = summary(9, 3, 12, 3, 15, 3, 18, 3);
        List<Garment> closet = Arrays.asList(
                g("coat", "black", "wool"),
                g("long_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"),
                g("bottom_thermal", "black", "polyester_rayon"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        OutfitRecommender.Outfit best = r.best();
        assertEquals("jeans", best.bottom.subType.id);
        assertNotNull(best.bottomUnder);
        assertEquals("bottom_thermal", best.bottomUnder.subType.id);
        assertEquals(0, best.bottomPenalty, 0.001);
    }

    @Test
    public void 최저_3도_최고_10도면_기모_바지에_내의는_안_입는다() {
        // 기모 바지만 −10~14° → 감점 0 / + 내의 −16~8° → 10°는 2° 넘쳐서 더움 감점
        WeatherAnalyzer.Summary s = summary(9, 3, 12, 8, 15, 10, 18, 6);
        List<Garment> closet = Arrays.asList(
                g("coat", "black", "wool"),
                g("long_tee", "white", "cotton"),
                g("fleece_pants", "black", "cotton"),
                g("bottom_thermal", "black", "polyester_rayon"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals("fleece_pants", r.best().bottom.subType.id);
        assertNull(r.best().bottomUnder);
        for (OutfitRecommender.Outfit o : r.outfits) {
            if (o.bottomUnder != null) {
                assertTrue(o.bottomPenalty > 0); // 내의를 입은 조합은 더움 감점이 있다
            }
        }
    }

    @Test
    public void 체감_26도에_청바지뿐이면_청바지에_더움_감점() {
        // 청바지(사계절 6~25°) → 26°는 1° 넘침 → 1÷3
        WeatherAnalyzer.Summary s = summary(9, 24, 12, 25, 15, 26, 18, 25);
        List<Garment> closet = Arrays.asList(
                g("short_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals("jeans", r.best().bottom.subType.id);
        assertEquals(1.0 / 3, r.best().bottomPenalty, 0.001);
    }

    @Test
    public void 체감_33도_이상이면_반바지와_밝은_색() {
        WeatherAnalyzer.Summary s = summary(9, 30, 12, 33, 15, 34, 18, 31);
        List<Garment> closet = Arrays.asList(
                g("short_tee", "black", "cotton"),
                g("short_tee", "white", "cotton"),
                g("shirt", "white", "linen"),
                g("jeans", "light_denim", "denim"),
                g("shorts", "black", "cotton"),
                g("cardigan", "navy", "cotton_acrylic"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));

        OutfitRecommender.Outfit best = r.best();
        assertEquals("shorts", best.bottom.subType.id);
        assertEquals("white", best.top.color);
        assertNull(best.outer);
        assertTrue(r.heat);
        assertTrue(hasNote(r, "여벌 티")); // 8시간 이상 활동
    }

    @Test
    public void 맞는_아우터가_없으면_안내() {
        // −5° 종일: 상체 전체 9, 이너 4(최대 4), 아우터 5. 아우터는 가디건(1)뿐
        WeatherAnalyzer.Summary s = summary(9, -5, 12, -3, 15, -3, 18, -5);
        List<Garment> closet = Arrays.asList(
                g("cardigan", "navy", "cotton_acrylic"),
                g("long_tee", "white", "cotton"),
                g("short_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertTrue(hasNote(r, "맞는 아우터가 없어요"));
        assertEquals(6, r.targets.inner); // 4 + 모자란 4 = 8 → 최대 6
        assertEquals("cardigan", r.best().outer.subType.id);
    }

    @Test
    public void 아우터가_하나도_없으면_안내() {
        WeatherAnalyzer.Summary s = summary(9, -5, 12, -3, 15, -3, 18, -5);
        List<Garment> closet = Arrays.asList(
                g("long_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertTrue(hasNote(r, "아우터가 없어요"));
        assertNull(r.best().outer);
    }

    // ───────────── 깨끗한 옷 부족 시 단계적 완화 ─────────────

    @Test
    public void 깨끗한_상의가_없으면_곧_세탁_옷까지_쓰고_빨래_안내() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20);
        List<Garment> closet = Arrays.asList(
                g("short_tee", "white", "cotton", 90, Garment.State.CLEAN),
                g("long_tee", "white", "cotton", 100, Garment.State.CLEAN),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals(90, r.best().top.gauge); // 곧 세탁(80~99%)을 먼저 쓴다
        assertEquals(1, r.relaxLevelOf(OutfitRecommender.SLOT_TOP));
        assertTrue(hasNote(r, "깨끗한 상의가 없어요"));
    }

    @Test
    public void 세탁_필요_옷까지_풀어도_세탁_중인_옷은_쓰지_않는다() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20);
        List<Garment> closet = Arrays.asList(
                g("short_tee", "white", "cotton", 0, Garment.State.UNAVAILABLE), // 세탁 중
                g("long_tee", "white", "cotton", 120, Garment.State.CLEAN),       // 세탁 필요
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals("long_tee", r.best().top.subType.id);
        assertEquals(2, r.relaxLevelOf(OutfitRecommender.SLOT_TOP));
    }

    @Test
    public void 입을_상의가_전혀_없으면_추천_없음() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20);
        List<Garment> closet = Arrays.asList(
                g("short_tee", "white", "cotton", 0, Garment.State.UNAVAILABLE),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertTrue(r.outfits.isEmpty());
        assertNull(r.best());
        assertTrue(hasNote(r, "상의"));
    }

    @Test
    public void 환기_중인_아우터는_감점되지만_다른_아우터가_없으면_추천() {
        // 9~16°: 최저 9 → 상체 W 6, 최고 16 → W 4 : 아우터 2
        WeatherAnalyzer.Summary s = summary(9, 9, 12, 14, 15, 16, 18, 12);
        Garment airing = g("jacket", "navy", "cotton", 0, Garment.State.AIRING);
        Garment clean = g("hood_zip", "gray", "cotton");
        List<Garment> closet = new ArrayList<>(Arrays.asList(
                airing, clean,
                g("long_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim")));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals(clean.id, r.best().outer.id); // 같은 보온이면 환기 중이 아닌 쪽

        closet.remove(clean);
        OutfitRecommender.Result r2 = OutfitRecommender.recommend(closet, cond(s, 9, false));
        assertEquals(airing.id, r2.best().outer.id);
        assertTrue(hasNote(r2, "환기 중"));
    }

    // ───────────── 기타 규칙 ─────────────

    @Test
    public void 여름에_실내에_오래_있으면_얇은_겉옷_챙기기() {
        // 28~31°: 상체 전체·이너 모두 W 1 → 아우터 0. 최고 23° 이상 + 실내 → 얇은 겉옷 챙기기
        WeatherAnalyzer.Summary s = summary(9, 28, 12, 30, 15, 31, 18, 29);
        OutfitRecommender.Result r = OutfitRecommender.recommend(basicCloset(), cond(s, 9, true));
        assertNull(r.best().outer);
        assertNotNull(r.carry);
        assertEquals(1, r.carry.warmth);
    }

    @Test
    public void 받쳐_입은_티는_상의와_다른_옷이다() {
        WeatherAnalyzer.Summary s = summary(9, 13, 12, 15, 15, 15, 18, 14);
        List<Garment> closet = Arrays.asList(
                g("knit", "black", "cotton_acrylic"),
                g("short_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        for (OutfitRecommender.Outfit o : OutfitRecommender.recommend(closet, cond(s, 9, false)).outfits) {
            if (o.under != null) {
                assertFalse(o.under.id == o.top.id);
            }
        }
    }

    @Test
    public void 두꺼운_옷은_보온이_1_높게_계산된다() {
        // 9~12°: 최저 9 → 상체 W 6, 최고 12 → W 4 : 아우터 2. 아우터 후보는 자켓(2)뿐
        WeatherAnalyzer.Summary s = summary(9, 9, 12, 12, 15, 12, 18, 10);
        Garment thinJacket = new Garment(nextId++, catalog.subType("jacket"), "navy", "cotton",
                ClothingCatalog.THIN, 0, Garment.State.CLEAN);  // 얇은 자켓 = 1
        Garment thickJacket = new Garment(nextId++, catalog.subType("jacket"), "black", "cotton",
                ClothingCatalog.THICK, 0, Garment.State.CLEAN); // 두꺼운 자켓 = 3
        assertEquals(1, thinJacket.warmth);
        assertEquals(3, thickJacket.warmth);

        List<Garment> closet = Arrays.asList(thinJacket, thickJacket,
                g("long_tee", "white", "cotton"),
                g("sweatshirt", "gray", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, cond(s, 9, false));
        // 상체 이너 4 = 맨투맨 3 + 티 1(받쳐 입기), 아우터 2에 가장 가까운 것: 얇은(1)·두꺼운(3)
        // 둘 다 1 차이지만 모자라는 쪽(얇은)은 1.5배 감점이라 두꺼운 자켓
        assertEquals(thickJacket.id, r.best().outer.id);
    }

    @Test
    public void 온도_적합_점수는_모자라면_1_5배_감점() {
        // 목표 5에 4 (1 모자람) → −1.5 / 6 (1 넘침) → −1
        assertEquals(-1.5, OutfitRecommender.fitPenalty(4, 5), 0.001);
        assertEquals(-1.0, OutfitRecommender.fitPenalty(6, 5), 0.001);
        assertEquals(0.0, OutfitRecommender.fitPenalty(5, 5), 0.001);
    }
}
