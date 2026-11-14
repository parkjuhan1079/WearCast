package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 직접 고른 옷 목록 → 착용 기록의 역할(OUTER·MID·TOP·INNER …) 정하기 테스트 */
public class WearRolesTest {

    private static ClothingCatalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(new String(
                Files.readAllBytes(Paths.get("src/main/assets/clothing_catalog.json")),
                StandardCharsets.UTF_8));
    }

    private static List<String> roles(String... subTypes) {
        List<ClothingCatalog.SubType> list = new ArrayList<>();
        for (String id : subTypes) {
            list.add(catalog.subType(id));
        }
        return WearRoles.assign(list);
    }

    @Test
    public void 니트_안의_티는_받쳐_입기() {
        assertEquals(Arrays.asList(LaundryCalculator.ROLE_TOP, LaundryCalculator.ROLE_INNER,
                        LaundryCalculator.ROLE_BOTTOM),
                roles("knit", "short_tee", "jeans"));
    }

    @Test
    public void 티만_입으면_상의() {
        assertEquals(Arrays.asList(LaundryCalculator.ROLE_TOP, LaundryCalculator.ROLE_BOTTOM),
                roles("short_tee", "jeans"));
    }

    @Test
    public void 패딩_안의_가디건은_중간_레이어() {
        assertEquals(Arrays.asList(LaundryCalculator.ROLE_OUTER, LaundryCalculator.ROLE_MID,
                        LaundryCalculator.ROLE_TOP),
                roles("padding", "cardigan", "long_tee"));
    }

    @Test
    public void 가디건만_입으면_아우터() {
        assertEquals(Arrays.asList(LaundryCalculator.ROLE_OUTER, LaundryCalculator.ROLE_TOP),
                roles("cardigan", "long_tee"));
    }

    @Test
    public void 하의_발열_내의와_발열_내의() {
        assertEquals(Arrays.asList(LaundryCalculator.ROLE_INNER, LaundryCalculator.ROLE_TOP,
                        LaundryCalculator.ROLE_BOTTOM_INNER, LaundryCalculator.ROLE_BOTTOM),
                roles("thermal", "sweatshirt", "bottom_thermal", "slacks"));
    }
}
