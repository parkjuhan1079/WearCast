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
import java.util.List;

/**
 * assets의 JSON이 PLAN.md 4.2·4.3절, 3.2절 표와 맞는지 확인한다.
 * (단위 테스트는 app 폴더에서 실행되므로 src/main/assets 경로로 파일을 바로 읽는다)
 */
public class ClothingCatalogTest {

    private static ClothingCatalog catalog;
    private static List<ClothingCatalog.DefaultItem> defaultCloset;

    private static String read(String name) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/assets", name)),
                StandardCharsets.UTF_8);
    }

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(read("clothing_catalog.json"));
        defaultCloset = ClothingCatalog.parseDefaultCloset(read("default_closet.json"));
    }

    private static int warmth(String subTypeId) {
        return catalog.subType(subTypeId).warmth;
    }

    @Test
    public void 보온_지수가_표와_같다() {
        assertEquals(5, warmth("padding"));
        assertEquals(6, warmth("long_padding"));
        assertEquals(4, warmth("coat"));
        assertEquals(3, warmth("ma1"));
        assertEquals(1, warmth("cardigan"));
        assertEquals(1, warmth("short_tee"));
        assertEquals(4, warmth("thick_knit"));
        assertEquals(2, warmth("thermal"));
        // 하의는 보온 합에 넣지 않는다 (등급 범위로 고른다 → BottomGradeTest)
        assertEquals(0, ClothingCatalog.warmth(catalog.subType("jeans"), ClothingCatalog.THICK));
        assertFalse(ClothingCatalog.usesWarmth(catalog.subType("fleece_pants")));
    }

    @Test
    public void 방풍과_중간_레이어_표시() {
        assertTrue(catalog.subType("windbreaker").windproof);
        assertTrue(catalog.subType("trench").windproof);
        assertFalse(catalog.subType("cardigan").windproof);
        assertTrue(catalog.subType("cardigan").midLayer);
        assertTrue(catalog.subType("fleece").midLayer);
        assertFalse(catalog.subType("coat").midLayer);
    }

    @Test
    public void 받쳐_입기_규칙() {
        assertEquals(ClothingCatalog.LAYER_ALWAYS, catalog.subType("knit").layerUnder);
        assertEquals(ClothingCatalog.LAYER_WHEN_COLD, catalog.subType("hoodie").layerUnder);
        assertTrue(catalog.subType("short_tee").underLayer);
        assertTrue(catalog.subType("thermal").underOnly);
        assertFalse(catalog.subType("shirt").underLayer);
    }

    @Test
    public void 니트는_소재에_따라_세탁_방법이_바뀐다() {
        assertEquals("WOOL", catalog.material("knit", "cotton_acrylic").washMethod);
        assertEquals("HAND", catalog.material("knit", "wool").washMethod);
        assertEquals("DRY", catalog.material("knit", "cashmere").washMethod);
        assertEquals(3, catalog.material("knit", "cashmere").wearLimit);
    }

    @Test
    public void 권장_착용_횟수가_표와_같다() {
        assertEquals(1, catalog.material("short_tee", "cotton").wearLimit);
        assertEquals(2, catalog.material("sweatshirt", "cotton").wearLimit);
        assertEquals(4, catalog.material("jeans", "denim").wearLimit);
        assertEquals(5, catalog.material("jacket", "wool").wearLimit);
        assertEquals(15, catalog.material("jacket", "denim").wearLimit);
        assertEquals(20, catalog.material("coat", "wool").wearLimit);
        assertEquals(30, catalog.material("padding", "down").wearLimit);
        assertEquals(0, catalog.material("sneakers", "canvas").wearLimit);
    }

    @Test
    public void 데님_색은_데님_소재만_고를_수_있다() {
        ClothingCatalog.Material denimJacket = catalog.material("jacket", "denim");
        ClothingCatalog.Material woolJacket = catalog.material("jacket", "wool");
        assertEquals(4, catalog.colorsFor(denimJacket).size());
        assertEquals(12, catalog.colorsFor(woolJacket).size());
        assertTrue(catalog.isColorAllowed(denimJacket, "light_denim"));
        assertFalse(catalog.isColorAllowed(woolJacket, "light_denim"));
    }

    @Test
    public void 보관법은_소재별_값이_먼저() {
        ClothingCatalog.SubType jacket = catalog.subType("jacket");
        assertEquals("어깨 넓은 옷걸이", jacket.storageFor(jacket.material("wool")));
        assertEquals("옷걸이", jacket.storageFor(jacket.material("nylon")));
    }

    @Test
    public void 기본_옷장의_종류_색_소재가_모두_표에_있다() {
        for (ClothingCatalog.DefaultItem item : defaultCloset) {
            ClothingCatalog.SubType s = catalog.subType(item.subType);
            assertNotNull(item.subType, s);
            ClothingCatalog.Material m = s.material(item.material);
            assertNotNull(item.subType + " " + item.material, m);
            if (item.color != null) {
                assertTrue(item.subType + " " + item.color, catalog.isColorAllowed(m, item.color));
            }
            assertTrue(item.count >= 1);
        }
    }

    @Test
    public void 기본_옷장에서_색이_없는_옷은_MA1과_가디건뿐() {
        for (ClothingCatalog.DefaultItem item : defaultCloset) {
            if (item.color == null) {
                assertTrue(item.subType, item.subType.equals("ma1") || item.subType.equals("cardigan"));
            }
        }
    }

    @Test
    public void 기본_옷장은_세팅_완료_조건을_채운다() {
        int tops = 0;
        int bottoms = 0;
        for (ClothingCatalog.DefaultItem item : defaultCloset) {
            ClothingCatalog.SubType s = catalog.subType(item.subType);
            if (ClosetSetupRule.countsAsTop(s)) tops += item.count;
            if (ClosetSetupRule.countsAsBottom(s)) bottoms += item.count;
        }
        // 반팔 티 4 + 긴팔 티 1 + 셔츠 1 + 맨투맨 1 + 후드티 1 + 니트 2 = 10 (발열 내의 제외)
        assertEquals(10, tops);
        assertEquals(5, bottoms);
        assertTrue(ClosetSetupRule.isEnough(tops, bottoms));
    }

    @Test
    public void 세팅_완료_조건_상의2_하의1() {
        assertFalse(ClosetSetupRule.isEnough(1, 1));
        assertFalse(ClosetSetupRule.isEnough(2, 0));
        assertTrue(ClosetSetupRule.isEnough(2, 1));
    }

    @Test
    public void 발열_내의는_상의_수에_넣지_않는다() {
        assertFalse(ClosetSetupRule.countsAsTop(catalog.subType("thermal")));
        assertTrue(ClosetSetupRule.countsAsTop(catalog.subType("short_tee")));
    }

    @Test
    public void 두께는_보온_지수_마이너스1_0_플러스1() {
        ClothingCatalog.SubType knit = catalog.subType("knit"); // 기본 3
        assertEquals(2, ClothingCatalog.warmth(knit, ClothingCatalog.THIN));
        assertEquals(3, ClothingCatalog.warmth(knit, ClothingCatalog.NORMAL));
        assertEquals(4, ClothingCatalog.warmth(knit, ClothingCatalog.THICK));
        // 하의도 두께를 고른다 (등급이 바뀐다). 하의 발열 내의는 두께가 없다.
        assertTrue(ClothingCatalog.usesThickness(catalog.subType("jeans")));
        assertFalse(ClothingCatalog.usesThickness(catalog.subType("bottom_thermal")));
    }

    @Test
    public void 두께가_보통이_아니면_이름_앞에_붙는다() {
        assertEquals("검정 니트", catalog.displayName("knit", "black", ClothingCatalog.NORMAL));
        assertEquals("두꺼운 검정 니트", catalog.displayName("knit", "black", ClothingCatalog.THICK));
        assertEquals("얇은 베이지 면바지",
                catalog.displayName("cotton_pants", "beige", ClothingCatalog.THIN));
        // 신발·액세서리는 두께가 없다
        assertEquals("흰 운동화", catalog.displayName("sneakers", "white", ClothingCatalog.THICK));
        assertFalse(ClothingCatalog.usesThickness(catalog.subType("scarf")));
    }

    @Test
    public void 하의_발열_내의는_받쳐_입기_전용이고_기본_색은_검정() {
        ClothingCatalog.SubType s = catalog.subType("bottom_thermal");
        assertEquals(ClothingCatalog.BOTTOM, s.category);
        assertTrue(s.underOnly);
        assertEquals("black", s.defaultColor);
        assertNull(catalog.subType("thermal").defaultColor);
        // 세탁 기준은 상의 발열 내의와 같다
        ClothingCatalog.Material top = catalog.material("thermal", "polyester_rayon");
        ClothingCatalog.Material bottom = catalog.material("bottom_thermal", "polyester_rayon");
        assertEquals(top.wearLimit, bottom.wearLimit);
        assertEquals(top.washMethod, bottom.washMethod);
        assertFalse(ClosetSetupRule.countsAsBottom(s)); // 하의 1벌 계산에 안 들어간다
    }

    @Test
    public void 표시_이름() {
        assertEquals("흰 반팔 티", catalog.displayName("short_tee", "white"));
        assertEquals("MA-1", catalog.displayName("ma1", null));
        assertNull(catalog.subType("없는종류"));
    }
}
