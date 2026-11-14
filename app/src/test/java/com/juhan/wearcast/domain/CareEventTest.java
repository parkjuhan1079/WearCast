package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 냄새·비·땀·얼룩 기록(CareEvent) 처리 테스트 (PLAN 4.4절, 9단계).
 * 날짜는 모두 직접 넘기므로 기기 시계와 상관없이 늘 같은 결과가 나온다.
 */
public class CareEventTest {

    /** 냄새가 밴 날 */
    private static final LocalDate DAY = LocalDate.of(2026, 11, 9);
    private static ClothingCatalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    // ───────────── 도우미 ─────────────

    private static LaundryCalculator.Item item(String subType, String material) {
        ClothingCatalog.Material m = catalog.material(subType, material);
        return new LaundryCalculator.Item(catalog.subType(subType), m.wearLimit, m.washMethod,
                0, LaundryCalculator.STORED_AVAILABLE, null, null);
    }

    private static LaundryCalculator.Wear wear(LocalDate date, String role, double maxFeels,
                                               boolean sweaty) {
        return new LaundryCalculator.Wear(date, role, maxFeels, sweaty, false, false);
    }

    private static LaundryCalculator.Care care(LocalDate date, String type) {
        return new LaundryCalculator.Care(date, type, false, null);
    }

    private static LaundryCalculator.Result eval(LaundryCalculator.Item item,
                                                 List<LaundryCalculator.Wear> wears,
                                                 List<LaundryCalculator.Care> cares,
                                                 LocalDate today) {
        return LaundryCalculator.evaluate(item, wears, cares, today, null);
    }

    // ───────────── 냄새 뱀 ─────────────

    @Test
    public void 패딩_냄새_환기중_다음날_빠짐이면_깨끗함() {
        LaundryCalculator.Item padding = item("padding", "down");
        List<LaundryCalculator.Wear> wears = Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_OUTER, 2, false));
        List<LaundryCalculator.Care> smell = Collections.singletonList(
                care(DAY, LaundryCalculator.CARE_SMELL));

        // 냄새 밴 날: 환기 중, 아직 묻지 않음
        LaundryCalculator.Result sameDay = eval(padding, wears, smell, DAY);
        assertEquals(LaundryCalculator.Status.AIRING, sameDay.status);
        assertFalse(sameDay.askSmellCheck);

        // 다음 날: 환기 중 + "냄새 빠졌어?" 물어봄
        LaundryCalculator.Result nextDay = eval(padding, wears, smell, DAY.plusDays(1));
        assertEquals(LaundryCalculator.Status.AIRING, nextDay.status);
        assertTrue(nextDay.askSmellCheck);

        // "빠졌어" → resolved → 깨끗함 (패딩 1회 착용이라 게이지는 낮다)
        List<LaundryCalculator.Care> resolved = Collections.singletonList(
                new LaundryCalculator.Care(DAY, LaundryCalculator.CARE_SMELL, true, null));
        LaundryCalculator.Result after = eval(padding, wears, resolved, DAY.plusDays(1));
        assertEquals(LaundryCalculator.Status.CLEAN, after.status);
        assertFalse(after.askSmellCheck);
    }

    @Test
    public void 패딩_냄새가_2일_넘게_남으면_세탁_필요() {
        LaundryCalculator.Item padding = item("padding", "down");
        List<LaundryCalculator.Wear> wears = Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_OUTER, 2, false));

        // 다음 날 "아직 남아" → 하루 더 환기. 그날은 다시 묻지 않고, 그다음 날 다시 묻는다.
        List<LaundryCalculator.Care> once = Collections.singletonList(new LaundryCalculator.Care(
                DAY, LaundryCalculator.CARE_SMELL, false, DAY.plusDays(1)));
        LaundryCalculator.Result day1 = eval(padding, wears, once, DAY.plusDays(1));
        assertEquals(LaundryCalculator.Status.AIRING, day1.status);
        assertFalse(day1.askSmellCheck);
        LaundryCalculator.Result day2 = eval(padding, wears, once, DAY.plusDays(2));
        assertEquals(LaundryCalculator.Status.AIRING, day2.status);
        assertTrue(day2.askSmellCheck);

        // 이틀 환기했는데도 "아직 남아" → 세탁 필요
        List<LaundryCalculator.Care> twice = Collections.singletonList(new LaundryCalculator.Care(
                DAY, LaundryCalculator.CARE_SMELL, false, DAY.plusDays(2)));
        LaundryCalculator.Result r = eval(padding, wears, twice, DAY.plusDays(2));
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, r.status);
        assertEquals(100, r.gauge);
        assertFalse(r.askSmellCheck);
    }

    @Test
    public void 니트와_중간_레이어도_냄새는_환기() {
        List<LaundryCalculator.Care> smell = Collections.singletonList(
                care(DAY, LaundryCalculator.CARE_SMELL));
        LaundryCalculator.Item knit = item("knit", "wool");
        LaundryCalculator.Item cardigan = item("cardigan", "cotton_acrylic");
        assertEquals(LaundryCalculator.Status.AIRING, eval(knit, Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_TOP, 10, false)), smell, DAY).status);
        assertEquals(LaundryCalculator.Status.AIRING, eval(cardigan, Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_MID, 10, false)), smell, DAY).status);
    }

    @Test
    public void 티_냄새는_바로_세탁_필요() {
        List<LaundryCalculator.Care> smell = Collections.singletonList(
                care(DAY, LaundryCalculator.CARE_SMELL));
        // 받쳐 입은 티, 발열 내의, 하의 발열 내의도 마찬가지
        for (LaundryCalculator.Item it : Arrays.asList(
                item("long_tee", "cotton"),
                item("thermal", "polyester_rayon"),
                item("bottom_thermal", catalog.subType("bottom_thermal").defaultMaterial().id))) {
            LaundryCalculator.Result r = eval(it, new ArrayList<>(), smell, DAY);
            assertEquals(it.subType.id, LaundryCalculator.Status.NEEDS_WASH, r.status);
            assertEquals(100, r.gauge);
        }
        // 청바지(하의)도 바로 세탁 필요 (4회 기준이라 1회 착용만으로는 25%였을 것)
        LaundryCalculator.Result jeans = eval(item("jeans", "denim"), Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_BOTTOM, 15, false)), smell, DAY);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, jeans.status);
    }

    // ───────────── 비 맞음 ─────────────

    @Test
    public void 비_맞음을_기록한_청바지는_20퍼센트_더() {
        LaundryCalculator.Item jeans = item("jeans", "denim");
        List<LaundryCalculator.Wear> wears = Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_BOTTOM, 15, false)); // 25%
        assertEquals(25, eval(jeans, wears, new ArrayList<>(), DAY).gauge);
        assertEquals(45, eval(jeans, wears, Collections.singletonList(
                care(DAY, LaundryCalculator.CARE_RAIN)), DAY).gauge);
    }

    @Test
    public void 비_오는_날_기록만_있고_비_맞음_기록이_없으면_게이지_변화_없음() {
        // WearRecord.rainy는 Wear에 들어가지 않는다 → 게이지 계산에 영향이 없다.
        // 비 오는 날 입은 기록(=rainy=true)과 맑은 날 기록의 게이지가 같아야 한다.
        LaundryCalculator.Item jeans = item("jeans", "denim");
        LaundryCalculator.Item padding = item("padding", "down");
        List<LaundryCalculator.Wear> bottom = Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_BOTTOM, 15, false));
        List<LaundryCalculator.Wear> outer = Collections.singletonList(
                wear(DAY, LaundryCalculator.ROLE_OUTER, 15, false));
        assertEquals(25, eval(jeans, bottom, new ArrayList<>(), DAY.plusDays(1)).gauge);
        assertEquals(3, eval(padding, outer, new ArrayList<>(), DAY.plusDays(1)).gauge);
    }

    @Test
    public void 비_맞음은_상의에는_적용되지_않는다() {
        assertFalse(LaundryCalculator.careApplies(LaundryCalculator.CARE_RAIN,
                catalog.subType("short_tee"), LaundryCalculator.ROLE_TOP));
        assertTrue(LaundryCalculator.careApplies(LaundryCalculator.CARE_RAIN,
                catalog.subType("padding"), LaundryCalculator.ROLE_OUTER));
        assertTrue(LaundryCalculator.careApplies(LaundryCalculator.CARE_RAIN,
                catalog.subType("jeans"), LaundryCalculator.ROLE_BOTTOM));
    }

    // ───────────── 땀 많이 흘림 ─────────────

    @Test
    public void 나중에_기록한_땀은_땀_체크와_같은_결과() {
        // 상의·하의·중간 레이어 (청바지는 4회, 가디건은 5회 기준이라 땀이 없으면 100%가 안 된다)
        Object[][] cases = {
                {item("jeans", "denim"), LaundryCalculator.ROLE_BOTTOM},
                {item("sweatshirt", "cotton"), LaundryCalculator.ROLE_TOP},
                {item("cardigan", "cotton_acrylic"), LaundryCalculator.ROLE_MID},
                {item("padding", "down"), LaundryCalculator.ROLE_OUTER}, // 아우터는 둘 다 변화 없음
        };
        for (Object[] c : cases) {
            LaundryCalculator.Item it = (LaundryCalculator.Item) c[0];
            String role = (String) c[1];
            LaundryCalculator.Result checked = eval(it, Collections.singletonList(
                    wear(DAY, role, 20, true)), new ArrayList<>(), DAY);
            LaundryCalculator.Result later = eval(it, Collections.singletonList(
                    wear(DAY, role, 20, false)), Collections.singletonList(
                    care(DAY, LaundryCalculator.CARE_SWEAT)), DAY);
            assertEquals(it.subType.id, checked.gauge, later.gauge);
            assertEquals(it.subType.id, checked.status, later.status);
        }
    }

    // ───────────── 얼룩 ─────────────

    @Test
    public void 얼룩은_고른_옷_바로_세탁_필요() {
        LaundryCalculator.Result coat = eval(item("coat", "wool"), new ArrayList<>(),
                Collections.singletonList(care(DAY, LaundryCalculator.CARE_STAIN)), DAY);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, coat.status);
    }

    // ───────────── 마지막 세탁 이후만 ─────────────

    @Test
    public void 세탁한_뒤에는_이전_냄새_기록을_세지_않는다() {
        ClothingCatalog.Material m = catalog.material("short_tee", "cotton");
        LaundryCalculator.Item washed = new LaundryCalculator.Item(catalog.subType("short_tee"),
                m.wearLimit, m.washMethod, 0, LaundryCalculator.STORED_AVAILABLE,
                DAY, DAY); // DAY에 세탁
        LaundryCalculator.Result r = eval(washed, new ArrayList<>(), Collections.singletonList(
                care(DAY, LaundryCalculator.CARE_SMELL)), DAY.plusDays(2));
        assertEquals(LaundryCalculator.Status.CLEAN, r.status);
        assertEquals(0, r.gauge);
    }

    // ───────────── 착용 기록 삭제 → CareEvent 정리 ─────────────

    @Test
    public void 기록을_지우면_CareEvent를_정리하고_같은_날_다른_기록의_옷은_유지() {
        long tee = 1, jeans = 2, hoodie = 3;
        // 같은 날 기록 2개: 기록1 = 티 + 청바지, 기록2 = 청바지 + 후드티. 세 벌 모두 냄새 뱀.
        List<Long> record1 = Arrays.asList(tee, jeans);
        List<Long> record2 = Arrays.asList(jeans, hoodie);

        // 기록1 삭제 → 그날 남은 기록(기록2)에 없는 티의 냄새 기록만 지운다
        Set<Long> remove = LaundryCalculator.careItemsToRemove(record1, record2);
        assertEquals(new HashSet<>(Collections.singletonList(tee)), remove);

        // 정리 후 게이지 재계산: 티 = 기록·냄새 모두 없음 → 깨끗함
        LaundryCalculator.Result teeAfter = eval(item("short_tee", "cotton"),
                new ArrayList<>(), new ArrayList<>(), DAY);
        assertEquals(LaundryCalculator.Status.CLEAN, teeAfter.status);
        assertEquals(0, teeAfter.gauge);
        // 청바지 = 기록2의 착용 + 냄새 기록이 남아 있음 → 세탁 필요 유지
        LaundryCalculator.Result jeansAfter = eval(item("jeans", "denim"),
                Collections.singletonList(wear(DAY, LaundryCalculator.ROLE_BOTTOM, 15, false)),
                Collections.singletonList(care(DAY, LaundryCalculator.CARE_SMELL)), DAY);
        assertEquals(LaundryCalculator.Status.NEEDS_WASH, jeansAfter.status);
    }

    // ───────────── 나중에 넣는 기록의 최고 체감 ─────────────

    @Test
    public void 나중에_넣는_기록의_최고_체감_순서() {
        Double[] hourly = HourlyValues.empty();
        hourly[13] = 21.0;
        hourly[15] = 23.5;
        assertEquals(27.0, LaundryCalculator.feelsForLateRecord(27.0, hourly, 30.0), 0.001);
        assertEquals(23.5, LaundryCalculator.feelsForLateRecord(null, hourly, 30.0), 0.001);
        assertEquals(30.0, LaundryCalculator.feelsForLateRecord(null, HourlyValues.empty(), 30.0),
                0.001);
        assertEquals(30.0, LaundryCalculator.feelsForLateRecord(null, null, 30.0), 0.001);
        // 모두 없으면 기온 가중치 ×1이 되는 값
        double unknown = LaundryCalculator.feelsForLateRecord(null, null, null);
        LaundryCalculator.Item tee = item("short_tee", "cotton");
        LaundryCalculator.Item padding = item("padding", "down");
        assertEquals(1.0, LaundryCalculator.weight(tee, wear(DAY,
                LaundryCalculator.ROLE_TOP, unknown, false)), 0.001);
        assertEquals(1.0, LaundryCalculator.weight(padding, wear(DAY,
                LaundryCalculator.ROLE_OUTER, unknown, false)), 0.001);
    }
}
