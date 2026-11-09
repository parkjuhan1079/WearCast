package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 세탁 게이지·상태·빨래 날 추천 테스트 (PLAN 4.3절).
 * 오늘 날짜(TODAY)를 직접 넘기므로 기기 시계와 상관없이 늘 같은 결과가 나온다.
 */
public class LaundryCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 9);
    private static ClothingCatalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    // ───────────── 도우미 ─────────────

    /** 깨끗한(사용 가능) 옷. 권장 착용 횟수·세탁 방법은 소재 표의 값 */
    private static LaundryCalculator.Item item(String subType, String material) {
        ClothingCatalog.Material m = catalog.material(subType, material);
        return new LaundryCalculator.Item(catalog.subType(subType), m.wearLimit, m.washMethod,
                0, LaundryCalculator.STORED_AVAILABLE, null, null);
    }

    /** daysAgo일 전에 role로 입은 기록 하나 */
    private static LaundryCalculator.Wear wear(int daysAgo, String role, double maxFeels) {
        return new LaundryCalculator.Wear(TODAY.minusDays(daysAgo), role, maxFeels,
                false, false, false);
    }

    /** 같은 조건으로 n번 입음 (1일 전, 2일 전, …) */
    private static List<LaundryCalculator.Wear> wears(int n, String role, double maxFeels,
                                                      boolean sweaty, boolean withInner,
                                                      boolean withBottomInner) {
        List<LaundryCalculator.Wear> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(new LaundryCalculator.Wear(TODAY.minusDays(i), role, maxFeels,
                    sweaty, withInner, withBottomInner));
        }
        return list;
    }

    private static List<LaundryCalculator.Wear> wears(int n, String role, double maxFeels) {
        return wears(n, role, maxFeels, false, false, false);
    }

    private static LaundryCalculator.Result eval(LaundryCalculator.Item item,
                                                 List<LaundryCalculator.Wear> wears) {
        return LaundryCalculator.evaluate(item, wears, TODAY, null);
    }

    // ───────────── 게이지: 기본 ─────────────

    @Test
    public void 티는_1회만_입어도_세탁_필요() {
        LaundryCalculator.Result r = eval(item("short_tee", "cotton"),
                wears(1, LaundryCalculator.ROLE_TOP, 18));
        assertEquals(100, r.gauge);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, r.status);
    }

    @Test
    public void 안_입었으면_깨끗함() {
        LaundryCalculator.Result r = eval(item("short_tee", "cotton"), new ArrayList<>());
        assertEquals(0, r.gauge);
        assertEquals(LaundryCalculator.Status.CLEAN, r.status);
    }

    @Test
    public void 기온별_상의_하의_가중치() {
        // 청바지 권장 4회 → 1회 25%
        LaundryCalculator.Item jeans = item("jeans", "denim");
        assertEquals(25, eval(jeans, wears(1, LaundryCalculator.ROLE_BOTTOM, 20)).gauge);
        assertEquals(25, eval(jeans, wears(1, LaundryCalculator.ROLE_BOTTOM, 24)).gauge);
        // 25~32° ×2
        assertEquals(50, eval(jeans, wears(1, LaundryCalculator.ROLE_BOTTOM, 25)).gauge);
        assertEquals(50, eval(jeans, wears(1, LaundryCalculator.ROLE_BOTTOM, 32)).gauge);
        // 33° 이상 → 1회 만에 세탁 필요
        LaundryCalculator.Result hot = eval(jeans, wears(1, LaundryCalculator.ROLE_BOTTOM, 33));
        assertEquals(100, hot.gauge);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, hot.status);
    }

    @Test
    public void 폭염_33도_상의는_1회만에_세탁_필요() {
        // 맨투맨 권장 2회지만 33°에 한 번 입으면 바로 세탁 필요
        LaundryCalculator.Result r = eval(item("sweatshirt", "cotton"),
                wears(1, LaundryCalculator.ROLE_TOP, 33.4));
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, r.status);
    }

    @Test
    public void 곧_세탁은_80퍼센트부터() {
        // 청바지 25% × 3 = 75% → 깨끗함, 4번째 → 100%
        LaundryCalculator.Item jeans = item("jeans", "denim");
        LaundryCalculator.Result three = eval(jeans, wears(3, LaundryCalculator.ROLE_BOTTOM, 20));
        assertEquals(75, three.gauge);
        assertEquals(LaundryCalculator.Status.CLEAN, three.status);
        // 니트 권장 3회 → 받쳐 입으면 1회 16.7% → 5회 83% = 곧 세탁
        LaundryCalculator.Result knit = eval(item("knit", "cotton_acrylic"),
                wears(5, LaundryCalculator.ROLE_TOP, 15, false, true, false));
        assertEquals(83, knit.gauge);
        assertEquals(LaundryCalculator.Status.SOON, knit.status);
    }

    // ───────────── 받쳐 입음 ×0.5 ─────────────

    @Test
    public void 받쳐_입은_니트는_6회에_세탁_필요() {
        LaundryCalculator.Item knit = item("knit", "cotton_acrylic");
        // 그냥 입으면 권장 3회
        assertEquals(100, eval(knit, wears(3, LaundryCalculator.ROLE_TOP, 15)).gauge);
        // 안에 티를 받쳐 입으면 ×0.5 → 5회는 아직, 6회에 세탁 필요
        LaundryCalculator.Result five = eval(knit,
                wears(5, LaundryCalculator.ROLE_TOP, 15, false, true, false));
        assertTrue(five.gauge < 100);
        LaundryCalculator.Result six = eval(knit,
                wears(6, LaundryCalculator.ROLE_TOP, 15, false, true, false));
        assertEquals(100, six.gauge);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, six.status);
    }

    @Test
    public void 받쳐_입음은_맨투맨_후드티_니트만() {
        // 맨투맨 2회 → 받쳐 입으면 4회
        assertEquals(25, eval(item("sweatshirt", "cotton"),
                wears(1, LaundryCalculator.ROLE_TOP, 15, false, true, false)).gauge);
        assertEquals(25, eval(item("hoodie", "cotton"),
                wears(1, LaundryCalculator.ROLE_TOP, 15, false, true, false)).gauge);
        // 셔츠는 안에 뭘 입어도 1회 (×0.5 없음)
        assertEquals(100, eval(item("shirt", "cotton"),
                wears(1, LaundryCalculator.ROLE_TOP, 15, false, true, false)).gauge);
        // 안에 받쳐 입은 티 자신은 줄지 않는다
        assertEquals(100, eval(item("short_tee", "cotton"),
                wears(1, LaundryCalculator.ROLE_INNER, 15, false, true, false)).gauge);
    }

    @Test
    public void 청바지와_하의_발열_내의() {
        // 하의 발열 내의를 받쳐 입은 날의 청바지 ×0.5 → 1회 12.5%
        LaundryCalculator.Item jeans = item("jeans", "denim");
        assertEquals(12, eval(jeans,
                wears(1, LaundryCalculator.ROLE_BOTTOM, 3, false, false, true)).gauge);
        // 8회 입어야 세탁 필요
        assertEquals(LaundryCalculator.Status.SOON, eval(jeans,
                wears(7, LaundryCalculator.ROLE_BOTTOM, 3, false, false, true)).status);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, eval(jeans,
                wears(8, LaundryCalculator.ROLE_BOTTOM, 3, false, false, true)).status);

        // 하의 발열 내의 자신은 상의 발열 내의처럼 1회 세탁 필요
        LaundryCalculator.Item bottomThermal = item("bottom_thermal", "polyester_rayon");
        assertEquals(1, bottomThermal.wearLimit);
        LaundryCalculator.Result inner = eval(bottomThermal,
                wears(1, LaundryCalculator.ROLE_BOTTOM_INNER, 3, false, false, true));
        assertEquals(100, inner.gauge);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, inner.status);
    }

    // ───────────── 아우터 ×0.7 ─────────────

    @Test
    public void 영상_10도_미만_패딩은_0점7배() {
        // 패딩 권장 30회 → 1회 3.33%. 10회면 33%, 10° 미만이면 ×0.7 → 23%
        LaundryCalculator.Item padding = item("padding", "down");
        assertEquals(33, eval(padding, wears(10, LaundryCalculator.ROLE_OUTER, 12)).gauge);
        assertEquals(23, eval(padding, wears(10, LaundryCalculator.ROLE_OUTER, 5)).gauge);
        assertEquals(23, eval(padding, wears(10, LaundryCalculator.ROLE_OUTER, -8)).gauge);
        // 아우터는 더워도 ×2를 하지 않는다
        assertEquals(33, eval(padding, wears(10, LaundryCalculator.ROLE_OUTER, 28)).gauge);
    }

    @Test
    public void 중간_레이어도_10도_미만_0점7배() {
        // 가디건 권장 5회 → 1회 20%, 10° 미만 14%
        LaundryCalculator.Item cardigan = item("cardigan", "cotton_acrylic");
        assertEquals(20, eval(cardigan, wears(1, LaundryCalculator.ROLE_MID, 15)).gauge);
        assertEquals(14, eval(cardigan, wears(1, LaundryCalculator.ROLE_MID, 5)).gauge);
    }

    // ───────────── 땀 많이 흘림 ─────────────

    @Test
    public void 땀_많이_흘리면_상의_하의_중간_레이어_세탁_필요() {
        List<LaundryCalculator.Wear> sweatyTop = wears(1, LaundryCalculator.ROLE_TOP, 15,
                true, false, false);
        List<LaundryCalculator.Wear> sweatyBottom = wears(1, LaundryCalculator.ROLE_BOTTOM, 15,
                true, false, false);
        List<LaundryCalculator.Wear> sweatyMid = wears(1, LaundryCalculator.ROLE_MID, 5,
                true, false, false);
        List<LaundryCalculator.Wear> sweatyOuter = wears(1, LaundryCalculator.ROLE_OUTER, 5,
                true, false, false);

        assertEquals(LaundryCalculator.Status.NEEDS_WASH,
                eval(item("knit", "cotton_acrylic"), sweatyTop).status);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH,
                eval(item("jeans", "denim"), sweatyBottom).status);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH,
                eval(item("cardigan", "cotton_acrylic"), sweatyMid).status);
        // 겉에 입은 아우터(패딩)는 땀 규칙을 쓰지 않는다
        assertEquals(LaundryCalculator.Status.CLEAN,
                eval(item("padding", "down"), sweatyOuter).status);
    }

    // ───────────── 기록 수정·삭제 → 다시 계산 ─────────────

    @Test
    public void 착용_기록을_수정_삭제하면_게이지가_다시_계산된다() {
        LaundryCalculator.Item jeans = item("jeans", "denim");
        List<LaundryCalculator.Wear> list = new ArrayList<>(Arrays.asList(
                wear(1, LaundryCalculator.ROLE_BOTTOM, 20),
                wear(2, LaundryCalculator.ROLE_BOTTOM, 20),
                wear(3, LaundryCalculator.ROLE_BOTTOM, 20)));
        assertEquals(75, eval(jeans, list).gauge);

        // 하나 삭제 → 50%
        list.remove(0);
        assertEquals(50, eval(jeans, list).gauge);

        // 남은 기록 하나를 "땀 많이"로 수정 → 세탁 필요
        LaundryCalculator.Wear old = list.get(0);
        list.set(0, new LaundryCalculator.Wear(old.date, old.role, old.maxFeels,
                true, false, false));
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, eval(jeans, list).status);

        // 기온만 28°로 수정 (땀 X) → 25 + 50 = 75%
        list.set(0, new LaundryCalculator.Wear(old.date, old.role, 28, false, false, false));
        assertEquals(75, eval(jeans, list).gauge);
    }

    @Test
    public void 마지막_세탁일_이전_기록과_앞으로의_기록은_세지_않는다() {
        LaundryCalculator.Item jeans = new LaundryCalculator.Item(catalog.subType("jeans"), 4,
                "MACHINE", 0, LaundryCalculator.STORED_AVAILABLE,
                TODAY.minusDays(3), TODAY.minusDays(3));
        List<LaundryCalculator.Wear> list = Arrays.asList(
                wear(5, LaundryCalculator.ROLE_BOTTOM, 20),  // 세탁 전
                wear(3, LaundryCalculator.ROLE_BOTTOM, 20),  // 세탁한 날 (세탁 전에 입은 것으로 본다)
                wear(2, LaundryCalculator.ROLE_BOTTOM, 20),  // 세탁 후 → 셈
                wear(0, LaundryCalculator.ROLE_BOTTOM, 20),  // 오늘 → 셈
                wear(-1, LaundryCalculator.ROLE_BOTTOM, 20)); // 내일 코디 (아직 안 입음)
        assertEquals(50, eval(jeans, list).gauge);
    }

    @Test
    public void 보정값_아직_괜찮아와_게이지_조정() {
        LaundryCalculator.Item tee = item("short_tee", "cotton");
        List<LaundryCalculator.Wear> list = wears(1, LaundryCalculator.ROLE_TOP, 20);
        assertEquals(100, eval(tee, list).gauge);

        // "아직 괜찮아" → 70%가 되게 보정값을 구한다
        double offset = LaundryCalculator.offsetFor(LaundryCalculator.STILL_OK_GAUGE, tee,
                list, TODAY);
        LaundryCalculator.Item adjusted = new LaundryCalculator.Item(tee.subType, tee.wearLimit,
                tee.washMethod, offset, tee.storedStatus, tee.statusDate, tee.lastWashDate);
        LaundryCalculator.Result r = eval(adjusted, list);
        assertEquals(70, r.gauge);
        assertEquals(LaundryCalculator.Status.CLEAN, r.status);

        // 그 뒤에 한 번 더 입으면 다시 100%
        List<LaundryCalculator.Wear> more = new ArrayList<>(list);
        more.add(wear(0, LaundryCalculator.ROLE_TOP, 20));
        assertEquals(100, eval(adjusted, more).gauge);

        // 게이지는 0 아래로 내려가지 않는다
        LaundryCalculator.Item negative = new LaundryCalculator.Item(tee.subType, tee.wearLimit,
                tee.washMethod, -500, tee.storedStatus, null, null);
        assertEquals(0, eval(negative, list).gauge);
    }

    @Test
    public void 신발_액세서리는_세탁_관리_안_함() {
        LaundryCalculator.Result r = eval(item("sneakers", catalog.subType("sneakers")
                .defaultMaterial().id), wears(10, LaundryCalculator.ROLE_SHOES, 20));
        assertEquals(0, r.gauge);
        assertEquals(LaundryCalculator.Status.NOT_MANAGED, r.status);
    }

    // ───────────── 세탁하기 → 세탁 중 → 깨끗함 ─────────────

    /** washDate에 "세탁하기"를 누른 옷 */
    private static LaundryCalculator.Item washed(String subType, String material,
                                                 LocalDate washDate) {
        ClothingCatalog.Material m = catalog.material(subType, material);
        String stored = "DRY".equals(m.washMethod)
                ? LaundryCalculator.STORED_DRY_CLEANING : LaundryCalculator.STORED_WASHING;
        return new LaundryCalculator.Item(catalog.subType(subType), m.wearLimit, m.washMethod,
                0, stored, washDate, washDate);
    }

    @Test
    public void 세탁기는_하루_뒤_깨끗함() {
        LocalDate washDay = TODAY;
        LaundryCalculator.Item tee = washed("short_tee", "cotton", washDay);
        List<LaundryCalculator.Wear> before = wears(1, LaundryCalculator.ROLE_TOP, 20); // 어제 입음

        LaundryCalculator.Result sameDay = LaundryCalculator.evaluate(tee, before, washDay, 50);
        assertEquals(LaundryCalculator.Status.WASHING, sameDay.status);
        assertEquals(washDay.plusDays(1), sameDay.readyDate);

        LaundryCalculator.Result nextDay = LaundryCalculator.evaluate(tee, before,
                washDay.plusDays(1), 50);
        assertEquals(LaundryCalculator.Status.CLEAN, nextDay.status);
        assertEquals(0, nextDay.gauge); // 세탁 전 기록은 세지 않는다
    }

    @Test
    public void 습도_80퍼센트_이상이면_하루_더() {
        LocalDate washDay = TODAY;
        LaundryCalculator.Item tee = washed("short_tee", "cotton", washDay);
        List<LaundryCalculator.Wear> none = new ArrayList<>();

        LaundryCalculator.Result humid = LaundryCalculator.evaluate(tee, none,
                washDay.plusDays(1), 85);
        assertEquals(LaundryCalculator.Status.WASHING, humid.status);
        assertEquals(washDay.plusDays(2), humid.readyDate);
        assertEquals(LaundryCalculator.Status.CLEAN,
                LaundryCalculator.evaluate(tee, none, washDay.plusDays(2), 85).status);
        // 습도를 모르면(기록 없음) 더하지 않는다
        assertEquals(LaundryCalculator.Status.CLEAN,
                LaundryCalculator.evaluate(tee, none, washDay.plusDays(1), null).status);
    }

    @Test
    public void 울_손세탁_패딩은_이틀() {
        LocalDate washDay = TODAY;
        List<LaundryCalculator.Wear> none = new ArrayList<>();
        // 니트 면·아크릴 = 울코스, 니트 울 = 손세탁, 웰론 패딩 = 세탁기지만 패딩이라 이틀
        for (LaundryCalculator.Item item : Arrays.asList(
                washed("knit", "cotton_acrylic", washDay),
                washed("knit", "wool", washDay),
                washed("padding", "synthetic_fill", washDay))) {
            assertEquals(LaundryCalculator.Status.WASHING,
                    LaundryCalculator.evaluate(item, none, washDay.plusDays(1), 50).status);
            assertEquals(LaundryCalculator.Status.CLEAN,
                    LaundryCalculator.evaluate(item, none, washDay.plusDays(2), 50).status);
        }
        // 다운 패딩(손세탁) + 습도 높음 → 사흘
        LaundryCalculator.Item down = washed("padding", "down", washDay);
        assertEquals(washDay.plusDays(3),
                LaundryCalculator.evaluate(down, none, washDay, 90).readyDate);
    }

    @Test
    public void 드라이는_찾아올_때까지_드라이_맡김() {
        LaundryCalculator.Item coat = washed("coat", "wool", TODAY.minusDays(10));
        LaundryCalculator.Result r = LaundryCalculator.evaluate(coat, new ArrayList<>(),
                TODAY, 50);
        assertEquals(LaundryCalculator.Status.DRY_CLEANING, r.status);
        assertNull(r.readyDate);
    }

    // ───────────── 빨래 날 추천 ─────────────

    private static LaundryCalculator.Result result(String subType, String material,
                                                   LaundryCalculator.Status status) {
        ClothingCatalog.Material m = catalog.material(subType, material);
        LaundryCalculator.Item it = new LaundryCalculator.Item(catalog.subType(subType),
                m.wearLimit, m.washMethod, 0, LaundryCalculator.STORED_AVAILABLE, null, null);
        int gauge = status == LaundryCalculator.Status.NEEDS_WASH ? 100 : 0;
        return new LaundryCalculator.Result(it, gauge, status, null);
    }

    private static List<LaundryCalculator.DayWeather> sunnyDays() {
        return Arrays.asList(
                new LaundryCalculator.DayWeather(TODAY.plusDays(1), 0.1, 60),
                new LaundryCalculator.DayWeather(TODAY.plusDays(2), 0.0, 50));
    }

    @Test
    public void 깨끗한_티가_2장_이하면_빨래_추천() {
        List<LaundryCalculator.Result> list = Arrays.asList(
                result("short_tee", "cotton", LaundryCalculator.Status.CLEAN),
                result("short_tee", "cotton", LaundryCalculator.Status.CLEAN),
                result("short_tee", "cotton", LaundryCalculator.Status.NEEDS_WASH),
                result("long_tee", "cotton", LaundryCalculator.Status.NEEDS_WASH));
        LaundryCalculator.Advice a = LaundryCalculator.adviseLaundryDay(list, TODAY, false, 50,
                sunnyDays());
        assertTrue(a.washToday);
        assertFalse(a.hardToDry);
    }

    @Test
    public void 깨끗한_티가_3장이고_세탁기_옷이_적으면_추천_안_함() {
        List<LaundryCalculator.Result> list = Arrays.asList(
                result("short_tee", "cotton", LaundryCalculator.Status.CLEAN),
                result("short_tee", "cotton", LaundryCalculator.Status.CLEAN),
                result("long_tee", "cotton", LaundryCalculator.Status.CLEAN),
                result("short_tee", "cotton", LaundryCalculator.Status.NEEDS_WASH));
        assertFalse(LaundryCalculator.adviseLaundryDay(list, TODAY, false, 50, sunnyDays())
                .washToday);
    }

    @Test
    public void 세탁기_옷이_6벌_이상이면_빨래_추천() {
        List<LaundryCalculator.Result> list = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            list.add(result("short_tee", "cotton", LaundryCalculator.Status.CLEAN));
        }
        for (int i = 0; i < 6; i++) {
            list.add(result("jeans", "denim", LaundryCalculator.Status.NEEDS_WASH));
        }
        assertTrue(LaundryCalculator.adviseLaundryDay(list, TODAY, false, 50, sunnyDays())
                .washToday);
        // 드라이 옷은 세탁기 수에 넣지 않는다
        List<LaundryCalculator.Result> dry = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            dry.add(result("short_tee", "cotton", LaundryCalculator.Status.CLEAN));
        }
        for (int i = 0; i < 6; i++) {
            dry.add(result("coat", "wool", LaundryCalculator.Status.NEEDS_WASH));
        }
        assertFalse(LaundryCalculator.adviseLaundryDay(dry, TODAY, false, 50, sunnyDays())
                .washToday);
    }

    @Test
    public void 비나_습도_높으면_건조가_어렵고_다음_좋은_날_안내() {
        List<LaundryCalculator.Result> list = Arrays.asList(
                result("short_tee", "cotton", LaundryCalculator.Status.NEEDS_WASH));
        List<LaundryCalculator.DayWeather> days = Arrays.asList(
                new LaundryCalculator.DayWeather(TODAY.plusDays(1), 0.7, 70), // 비
                new LaundryCalculator.DayWeather(TODAY.plusDays(2), 0.1, 85), // 습함
                new LaundryCalculator.DayWeather(TODAY.plusDays(3), 0.2, 55)); // 좋음

        LaundryCalculator.Advice rain = LaundryCalculator.adviseLaundryDay(list, TODAY, true, 60,
                days);
        assertTrue(rain.hardToDry);
        assertEquals(TODAY.plusDays(3), rain.nextDryDay);

        LaundryCalculator.Advice humid = LaundryCalculator.adviseLaundryDay(list, TODAY, false,
                82, days);
        assertTrue(humid.hardToDry);

        LaundryCalculator.Advice dry = LaundryCalculator.adviseLaundryDay(list, TODAY, false, 50,
                days);
        assertFalse(dry.hardToDry);
        assertNull(dry.nextDryDay);
    }
}
