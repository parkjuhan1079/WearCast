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

/** 하의 등급: 세부 종류 + 소재 + 두께로 자동 결정, 적정 체감 범위와 감점 (PLAN 4.2절) */
public class BottomGradeTest {

    private static ClothingCatalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    private static int grade(String subType, String material, int adj) {
        return BottomGrade.of(catalog.subType(subType), material, adj);
    }

    @Test
    public void 요청한_등급_자동_결정() {
        assertEquals(BottomGrade.WINTER, grade("jeans", "denim", ClothingCatalog.THICK));
        assertEquals(BottomGrade.SUMMER_PANTS, grade("cotton_pants", "linen", ClothingCatalog.NORMAL));
        assertEquals(BottomGrade.THIN_SHORTS, grade("shorts", "nylon", ClothingCatalog.NORMAL));
    }

    @Test
    public void 종류별_기본_얇음_두꺼움() {
        // 반바지: ② / 얇음 ① / 두꺼움 ②
        assertEquals(BottomGrade.SHORTS, grade("shorts", "cotton", ClothingCatalog.NORMAL));
        assertEquals(BottomGrade.THIN_SHORTS, grade("shorts", "cotton", ClothingCatalog.THIN));
        assertEquals(BottomGrade.SHORTS, grade("shorts", "cotton", ClothingCatalog.THICK));
        // 면바지·청바지·슬랙스: ④ / 얇음 ③ / 두꺼움 ⑤
        assertEquals(BottomGrade.ALL_SEASON, grade("slacks", "polyester", ClothingCatalog.NORMAL));
        assertEquals(BottomGrade.SUMMER_PANTS, grade("jeans", "denim", ClothingCatalog.THIN));
        // 조거·스웨트 팬츠: ④ / 얇음 ③ / 두꺼움 ⑤
        assertEquals(BottomGrade.ALL_SEASON, grade("sweatpants", "cotton", ClothingCatalog.NORMAL));
        assertEquals(BottomGrade.SUMMER_PANTS, grade("sweatpants", "cotton", ClothingCatalog.THIN));
        assertEquals(BottomGrade.WINTER, grade("sweatpants", "cotton", ClothingCatalog.THICK));
        // 기모 바지: ⑤ / 얇음 ④ / 두꺼움 ⑤
        assertEquals(BottomGrade.WINTER, grade("fleece_pants", "cotton", ClothingCatalog.NORMAL));
        assertEquals(BottomGrade.ALL_SEASON, grade("fleece_pants", "cotton", ClothingCatalog.THIN));
        assertEquals(BottomGrade.WINTER, grade("fleece_pants", "cotton", ClothingCatalog.THICK));
    }

    @Test
    public void 하의가_아니거나_하의_발열_내의면_등급_없음() {
        assertEquals(BottomGrade.NONE, grade("bottom_thermal", "polyester_rayon", 0));
        assertEquals(BottomGrade.NONE, grade("short_tee", "cotton", 0));
        assertFalse(BottomGrade.isPants(catalog.subType("bottom_thermal")));
        assertTrue(BottomGrade.isPants(catalog.subType("jeans")));
    }

    @Test
    public void 하의_발열_내의는_범위를_6도_내린다() {
        // 청바지 + 내의 0~19°, 기모 + 내의 −16~8°
        assertEquals(0, BottomGrade.lower(BottomGrade.ALL_SEASON, true));
        assertEquals(19, BottomGrade.upper(BottomGrade.ALL_SEASON, true));
        assertEquals(-16, BottomGrade.lower(BottomGrade.WINTER, true));
        assertEquals(8, BottomGrade.upper(BottomGrade.WINTER, true));
    }

    @Test
    public void 감점은_추우면_3도당_1_5_더우면_3도당_1() {
        assertEquals(0, BottomGrade.penalty(BottomGrade.ALL_SEASON, false, 10, 20), 0.001);
        assertEquals(1.5, BottomGrade.penalty(BottomGrade.ALL_SEASON, false, 3, 3), 0.001);
        assertEquals(1.0, BottomGrade.penalty(BottomGrade.ALL_SEASON, false, 20, 28), 0.001);
        // 얇은 반바지는 상한이 없다
        assertEquals(0, BottomGrade.penalty(BottomGrade.THIN_SHORTS, false, 30, 40), 0.001);
    }

    @Test
    public void 범위_글자() {
        assertEquals("6° ~ 25°", BottomGrade.rangeText(BottomGrade.ALL_SEASON));
        assertEquals("25° 이상", BottomGrade.rangeText(BottomGrade.THIN_SHORTS));
        assertEquals("사계절", BottomGrade.shortName(BottomGrade.ALL_SEASON));
    }
}
