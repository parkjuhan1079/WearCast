package com.juhan.wearcast.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

/**
 * 11단계: 옷을 다 지워서 상의나 하의가 0벌이면 오늘의 코디가 "옷장에 옷을 추가하세요"로 안내하는지
 * (OutfitViewModel.hasTopAndBottom)
 */
public class OutfitEmptyClosetTest {

    private static ClothingCatalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    private static ClothingItem item(String subType) {
        ClothingItem item = new ClothingItem();
        ClothingCatalog.SubType s = catalog.subType(subType);
        item.subType = subType;
        item.category = s != null ? s.category : "top";
        return item;
    }

    @Test
    public void 옷장이_비었으면_상의_하의_없음() {
        assertFalse(OutfitViewModel.hasTopAndBottom(new ArrayList<>(), catalog));
    }

    @Test
    public void 상의만_있으면_없음_하의만_있어도_없음() {
        assertFalse(OutfitViewModel.hasTopAndBottom(Arrays.asList(item("short_tee")), catalog));
        assertFalse(OutfitViewModel.hasTopAndBottom(Arrays.asList(item("jeans")), catalog));
    }

    @Test
    public void 상의_하의가_한_벌씩이면_추천할_수_있다() {
        List<ClothingItem> closet = Arrays.asList(item("short_tee"), item("jeans"));
        assertTrue(OutfitViewModel.hasTopAndBottom(closet, catalog));
    }

    @Test
    public void 표에_없는_종류는_세지_않는다() {
        List<ClothingItem> closet = Arrays.asList(item("no_such_type"), item("jeans"));
        assertFalse(OutfitViewModel.hasTopAndBottom(closet, catalog));
    }
}
