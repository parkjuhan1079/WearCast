package com.juhan.wearcast.ui;

import static org.junit.Assert.assertEquals;

import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.domain.ClothingCatalog;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 옷장 목록 묶기: 같은 세부 종류·색·소재는 한 줄로 ("흰 반팔 티 ×5") */
public class ClothingGroupTest {

    private static ClothingCatalog catalog;
    private static long nextId = 1;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    private static ClothingItem item(String category, String subType, String color, String material) {
        ClothingItem item = new ClothingItem();
        item.id = nextId++;
        item.category = category;
        item.subType = subType;
        item.color = color;
        item.material = material;
        return item;
    }

    private static List<ClothingItem> times(int n, String category, String subType, String color,
                                            String material) {
        List<ClothingItem> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(item(category, subType, color, material));
        }
        return list;
    }

    @Test
    public void 같은_종류_색_소재는_한_묶음() {
        List<ClothingItem> all = new ArrayList<>(times(5, "TOP", "short_tee", "white", "cotton"));
        List<ClothingGroup> groups = ClothingGroup.group(all, "TOP", catalog);
        assertEquals(1, groups.size());
        assertEquals(5, groups.get(0).size());
    }

    @Test
    public void 색이나_소재가_다르면_다른_묶음() {
        List<ClothingItem> all = new ArrayList<>();
        all.addAll(times(2, "TOP", "short_tee", "white", "cotton"));
        all.addAll(times(2, "TOP", "short_tee", "black", "cotton"));
        all.add(item("TOP", "short_tee", "white", "polyester"));
        assertEquals(3, ClothingGroup.group(all, "TOP", catalog).size());
    }

    @Test
    public void 두께가_다르면_다른_묶음() {
        List<ClothingItem> all = new ArrayList<>(times(2, "TOP", "knit", "black", "cotton_acrylic"));
        ClothingItem thick = item("TOP", "knit", "black", "cotton_acrylic");
        thick.warmthAdj = ClothingCatalog.THICK;
        all.add(thick);
        List<ClothingGroup> groups = ClothingGroup.group(all, "TOP", catalog);
        assertEquals(2, groups.size());
        assertEquals(0, groups.get(0).first().warmthAdj); // 보통 → 두꺼운 순
        assertEquals(1, groups.get(1).first().warmthAdj);
    }

    @Test
    public void 고른_대분류만_보여준다() {
        List<ClothingItem> all = Arrays.asList(
                item("OUTER", "padding", "black", "down"),
                item("TOP", "short_tee", "white", "cotton"),
                item("TOP", "knit", "ivory", "cotton_acrylic"));
        assertEquals(1, ClothingGroup.group(all, "OUTER", catalog).size());
        assertEquals(2, ClothingGroup.group(all, "TOP", catalog).size());
        assertEquals(0, ClothingGroup.group(all, "SHOES", catalog).size());
        assertEquals(2, ClothingGroup.countOf(all, "TOP"));
    }

    @Test
    public void 세부_종류_순서_다음_색_순서로_정렬() {
        // JSON 순서: 반팔 티 → 니트 / 색: 블랙 → 화이트
        List<ClothingItem> all = Arrays.asList(
                item("TOP", "knit", "black", "cotton_acrylic"),
                item("TOP", "short_tee", "white", "cotton"),
                item("TOP", "short_tee", "black", "cotton"));
        List<ClothingGroup> groups = ClothingGroup.group(all, "TOP", catalog);
        assertEquals("short_tee|black", key(groups.get(0)));
        assertEquals("short_tee|white", key(groups.get(1)));
        assertEquals("knit|black", key(groups.get(2)));
    }

    private static String key(ClothingGroup group) {
        return group.first().subType + "|" + group.first().color;
    }

    @Test
    public void 보온_지수는_기본값에서_1까지만_조정() {
        ClothingCatalog.SubType padding = catalog.subType("padding"); // 기본 5
        assertEquals(6, ClothingCatalog.warmth(padding, 1));
        assertEquals(4, ClothingCatalog.warmth(padding, -1));
        assertEquals(6, ClothingCatalog.warmth(padding, 3));   // +3을 넣어도 +1까지만
        ClothingCatalog.SubType cardigan = catalog.subType("cardigan"); // 기본 1
        assertEquals(0, ClothingCatalog.warmth(cardigan, -1));   // 얇은 가디건 0, 0 밑으로는 안 내려간다
    }
}
