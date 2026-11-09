package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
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
 * 코디 추천 2차 테스트 (PLAN 4.1절 4~6단계): 색·신선도·날씨·상황 보정·날짜 시드 난수,
 * 신발·액세서리, 시간대별 안내 문구. 날짜는 모두 고정해서 넣는다 (기기 시계를 쓰지 않는다).
 */
public class OutfitScoreTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 9);
    private static ClothingCatalog catalog;
    private static long nextId = 1000;

    @BeforeClass
    public static void load() throws IOException {
        catalog = ClothingCatalog.fromJson(read("src/main/assets/clothing_catalog.json"));
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    // ───────────── 도우미 ─────────────

    private static Garment g(String subType, String color, String material) {
        return new Garment(nextId++, catalog.subType(subType), color, material, 0, 0,
                Garment.State.CLEAN);
    }

    /** 기온 = 체감인 1시간 칸들 (hour, temp, hour, temp, …). 바람·비 없음 */
    private static WeatherAnalyzer.Summary summary(double... hourTemp) {
        return summaryWith(0, 0, hourTemp);
    }

    private static WeatherAnalyzer.Summary summaryWith(double pop, double wind, double... hourTemp) {
        List<WeatherPoint> points = new ArrayList<>();
        for (int i = 0; i < hourTemp.length; i += 2) {
            points.add(new WeatherPoint(DAY.atTime((int) hourTemp[i], 0),
                    hourTemp[i + 1], hourTemp[i + 1], pop, wind, null));
        }
        return WeatherAnalyzer.summarize(points);
    }

    private static OutfitRecommender.Conditions cond(WeatherAnalyzer.Summary s, LocalDate date,
                                                     int seed, List<WornOutfit> history) {
        return new OutfitRecommender.Conditions(s, 9, false, false, false, date, seed, history);
    }

    private static WornOutfit worn(LocalDate date, OutfitRecommender.Outfit o) {
        return new WornOutfit(date, o.outer, o.mid, o.top, o.under, o.bottom, o.bottomUnder,
                o.shoes, o.accessories);
    }

    private static boolean hasNote(OutfitRecommender.Outfit o, String text) {
        for (String note : o.notes) {
            if (note.contains(text)) {
                return true;
            }
        }
        return false;
    }

    /** assets/default_closet.json 의 기본 옷장 (색이 없는 MA-1·가디건은 카키·네이비로) */
    private static List<Garment> defaultCloset() throws IOException {
        List<Garment> closet = new ArrayList<>();
        for (ClothingCatalog.DefaultItem item
                : ClothingCatalog.parseDefaultCloset(read("src/main/assets/default_closet.json"))) {
            String color = item.color;
            if (color == null) {
                color = "ma1".equals(item.subType) ? "khaki" : "navy";
            }
            for (int i = 0; i < item.count; i++) {
                closet.add(g(item.subType, color, item.material));
            }
        }
        return closet;
    }

    // ───────────── 14일 연속 추천 ─────────────

    @Test
    public void 같은_날씨로_14일_연속_입어도_7일_안에_같은_조합이_없다() throws IOException {
        List<Garment> closet = defaultCloset();
        // 9° → 15°: 상체 전체 6, 이너 4, 아우터 2
        WeatherAnalyzer.Summary s = summary(9, 9, 12, 13, 15, 15, 18, 12);
        List<WornOutfit> history = new ArrayList<>();
        List<String> combos = new ArrayList<>();

        for (int day = 0; day < 14; day++) {
            LocalDate date = DAY.plusDays(day);
            OutfitRecommender.Result r = OutfitRecommender.recommend(closet,
                    cond(s, date, 0, history));
            OutfitRecommender.Outfit best = r.best();
            assertNotNull(best);
            String combo = best.comboKey();
            // 앞선 7일(어제 ~ 7일 전)에 같은 조합(아우터·상의·하의)이 없어야 한다
            for (int back = 1; back <= 7 && day - back >= 0; back++) {
                assertNotEquals((day + 1) + "일째가 " + back + "일 전과 같은 조합",
                        combos.get(day - back), combo);
            }
            combos.add(combo);
            history.add(worn(date, best)); // 1순위를 입었다고 착용 기록 저장
        }
    }

    // ───────────── 날짜 시드 난수 ─────────────

    @Test
    public void 같은_날짜_같은_시드면_같은_결과() throws IOException {
        List<Garment> closet = defaultCloset();
        WeatherAnalyzer.Summary s = summary(9, 9, 12, 13, 15, 15, 18, 12);
        OutfitRecommender.Result a = OutfitRecommender.recommend(closet, cond(s, DAY, 0, null));
        OutfitRecommender.Result b = OutfitRecommender.recommend(closet, cond(s, DAY, 0, null));
        assertEquals(a.outfits.size(), b.outfits.size());
        for (int i = 0; i < a.outfits.size(); i++) {
            assertEquals(a.outfits.get(i).key(), b.outfits.get(i).key());
            assertEquals(a.outfits.get(i).score, b.outfits.get(i).score, 0.000001);
        }
    }

    @Test
    public void 시드를_바꾸면_다른_결과() throws IOException {
        List<Garment> closet = defaultCloset();
        WeatherAnalyzer.Summary s = summary(9, 9, 12, 13, 15, 15, 18, 12);
        OutfitRecommender.Result first = OutfitRecommender.recommend(closet, cond(s, DAY, 0, null));

        // "다시 추천"을 누를 때마다 시드가 1씩 바뀐다: 몇 번 안에 1순위가 바뀌어야 한다
        boolean changed = false;
        for (int seed = 1; seed <= 5 && !changed; seed++) {
            OutfitRecommender.Result again = OutfitRecommender.recommend(closet,
                    cond(s, DAY, seed, null));
            changed = !again.best().key().equals(first.best().key());
        }
        assertTrue(changed);
    }

    // ───────────── 신선도·돌려 입기 ─────────────

    @Test
    public void 어제_입은_상의는_피한다() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20); // 상체 W 2·2
        Garment teeA = g("long_tee", "white", "cotton");
        Garment teeB = g("long_tee", "gray", "cotton");
        Garment jeans = g("jeans", "light_denim", "denim");
        List<Garment> closet = Arrays.asList(teeA, teeB, jeans);
        OutfitRecommender.Outfit day1 = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();

        List<WornOutfit> history = new ArrayList<>();
        history.add(worn(DAY, day1));
        OutfitRecommender.Outfit day2 = OutfitRecommender.recommend(closet,
                cond(s, DAY.plusDays(1), 0, history)).best();
        assertNotEquals(day1.top.id, day2.top.id);
    }

    @Test
    public void 같은_흰_티_여러_벌이면_어제_안_입은_벌을_고른다() {
        WeatherAnalyzer.Summary s = summary(9, 25, 12, 27, 15, 28, 18, 26); // 반팔 날씨
        Garment tee1 = g("short_tee", "white", "cotton");
        Garment tee2 = g("short_tee", "white", "cotton");
        Garment shorts = g("shorts", "black", "cotton");
        List<Garment> closet = Arrays.asList(tee1, tee2, shorts);

        List<WornOutfit> history = new ArrayList<>();
        history.add(new WornOutfit(DAY.minusDays(1), null, null, tee1, null, shorts, null, null, null));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, history)).best();
        assertEquals(tee2.id, best.top.id); // 같은 종류·색 묶음 안에서 돌려 입기
    }

    // ───────────── 색·날씨·상황 보정 ─────────────

    @Test
    public void 색이_어울리는_조합을_고른다() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20);
        Garment navyTee = g("long_tee", "navy", "cotton");
        Garment redTee = g("long_tee", "red", "cotton");
        Garment beige = g("cotton_pants", "beige", "cotton");
        // 하의가 하나뿐이라 차이가 색에서만 난다: 네이비+베이지(+2) vs 레드+베이지(+1)
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(
                Arrays.asList(navyTee, redTee, beige), cond(s, DAY, 0, null)).best();
        assertEquals(navyTee.id, best.top.id);
    }

    @Test
    public void 강풍이면_방풍_아우터() {
        // 9~15°: 상체 전체 6, 이너 4 → 아우터 2. 자켓(2)과 얇은 MA-1(3−1=2)은 보온이 같다
        Garment jacket = g("jacket", "navy", "cotton");
        Garment thinMa1 = new Garment(nextId++, catalog.subType("ma1"), "navy", "nylon",
                ClothingCatalog.THIN, 0, Garment.State.CLEAN);
        List<Garment> closet = Arrays.asList(jacket, thinMa1,
                g("knit", "gray", "cotton_acrylic"), g("short_tee", "white", "cotton"),
                g("slacks", "gray", "polyester"));

        // 바람 없음: 같은 점수라 id가 작은 자켓 / 풍속 8m/s: 방풍(MA-1) +1
        WeatherAnalyzer.Summary calm = summary(9, 9, 12, 13, 15, 15, 18, 12);
        WeatherAnalyzer.Summary windy = summaryWith(0, 8, 9, 9, 12, 13, 15, 15, 18, 12);
        OutfitRecommender.Outfit windyBest = OutfitRecommender.recommend(closet,
                cond(windy, DAY, 0, null)).best();
        assertEquals(thinMa1.id, windyBest.outer.id);
        assertNotNull(OutfitRecommender.recommend(closet, cond(calm, DAY, 0, null)).best().outer);
    }

    @Test
    public void 비_오면_연청_하의를_피하고_흰_신발_감점() {
        WeatherAnalyzer.Summary s = summaryWith(0.8, 0, 9, 18, 12, 19, 15, 20, 18, 18);
        Garment light = g("jeans", "light_denim", "denim");
        Garment dark = g("jeans", "mid_denim", "denim");
        Garment whiteShoes = g("sneakers", "white", "canvas");
        Garment blackShoes = g("sneakers", "black", "canvas");
        List<Garment> closet = Arrays.asList(light, dark, g("long_tee", "white", "cotton"),
                whiteShoes, blackShoes);
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertEquals(dark.id, best.bottom.id);
        assertEquals(blackShoes.id, best.shoes.id);
        assertTrue(hasNote(best, "비 예보"));
    }

    @Test
    public void 냄새_배는_곳이면_울_소재보다_물세탁_아우터() {
        // 최저 5° → 상체 전체 7, 최고 9° → 이너 4(최대 4) → 아우터 3
        // 울 트렌치코트(3, 드라이)와 MA-1(3, 세탁기)은 보온·색이 같고, 냄새 보정만 다르다
        WeatherAnalyzer.Summary s = summary(9, 5, 12, 8, 15, 9, 18, 6);
        Garment trench = g("trench", "black", "wool");
        Garment ma1 = g("ma1", "black", "nylon");
        List<Garment> closet = Arrays.asList(trench, ma1, g("knit", "gray", "cotton_acrylic"),
                g("short_tee", "white", "cotton"), g("slacks", "black", "polyester"));
        OutfitRecommender.Conditions smelly = new OutfitRecommender.Conditions(
                s, 9, false, false, true, DAY);
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet, smelly).best();
        assertEquals(ma1.id, best.outer.id);
        assertTrue(hasNote(best, "비닐 커버"));
    }

    // ───────────── 5단계: 신발·액세서리 ─────────────

    @Test
    public void 추우면_가진_액세서리만_추천() {
        // 최저 체감 −1°: 목도리(5° 이하)·장갑(0° 이하) 대상, 비니(−3° 이하)는 아님
        WeatherAnalyzer.Summary s = summary(9, -1, 12, 2, 15, 3, 18, 0);
        Garment scarf = g("scarf", "gray", "wool");
        Garment beanie = g("beanie", "black", "acrylic");
        List<Garment> closet = Arrays.asList(g("padding", "black", "down"),
                g("long_tee", "white", "cotton"), g("thermal", "black", "polyester_rayon"),
                g("fleece_pants", "black", "cotton"), scarf, beanie);
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertEquals(1, best.accessories.size()); // 장갑은 옷장에 없고, 비니는 아직 아니다
        assertEquals(scarf.id, best.accessories.get(0).id);
    }

    @Test
    public void 신발은_하의와_색이_어울리는_것() {
        WeatherAnalyzer.Summary s = summary(9, 20, 12, 21, 15, 22, 18, 20);
        Garment navyShoes = g("sneakers", "navy", "canvas");
        Garment whiteShoes = g("sneakers", "white", "canvas");
        Garment beige = g("cotton_pants", "beige", "cotton");
        List<Garment> closet = Arrays.asList(g("long_tee", "white", "cotton"), beige,
                whiteShoes, navyShoes);
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertEquals(navyShoes.id, best.shoes.id); // 네이비+베이지 +2, 화이트+베이지 +1
    }

    @Test
    public void 샌들은_25도_이상에서만() {
        Garment sandals = g("sandals", "black", "rubber");
        Garment sneakers = g("sneakers", "gray", "mesh");
        List<Garment> closet = Arrays.asList(g("short_tee", "white", "cotton"),
                g("shorts", "black", "cotton"), sandals, sneakers);
        OutfitRecommender.Outfit cool = OutfitRecommender.recommend(closet,
                cond(summary(9, 20, 12, 24, 15, 26, 18, 22), DAY, 0, null)).best();
        assertEquals(sneakers.id, cool.shoes.id);
    }

    // ───────────── 6단계: 안내 문구 ─────────────

    @Test
    public void 따뜻한_시간대에는_아우터_벗어도_됨() {
        // 9시 8° ~ 15시 17°: 상체 전체 7, 이너 3, 기온 차 9° → 중간 레이어
        WeatherAnalyzer.Summary s = summary(9, 8, 10, 10, 11, 12, 12, 14, 13, 16, 14, 17,
                15, 17, 16, 15, 17, 13, 18, 11);
        List<Garment> closet = Arrays.asList(g("coat", "black", "wool"),
                g("cardigan", "navy", "cotton_acrylic"), g("sweatshirt", "gray", "cotton"),
                g("short_tee", "white", "cotton"), g("slacks", "black", "polyester"));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertNotNull(best.mid);
        assertTrue(hasNote(best, "엔 아우터(코트)를 벗어도 돼요"));
    }

    @Test
    public void 하의가_더우면_안내() {
        // 26°까지 오르는데 청바지(6~25°)뿐 → 더움 감점
        WeatherAnalyzer.Summary s = summary(9, 22, 12, 25, 15, 26, 18, 24);
        List<Garment> closet = Arrays.asList(g("short_tee", "white", "cotton"),
                g("jeans", "light_denim", "denim"));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertTrue(hasNote(best, "15시엔 바지가 더울 수 있어요"));
    }

    @Test
    public void 하의가_추우면_안내() {
        // 최저 3° 인데 청바지(6~25°)뿐, 하의 발열 내의 없음
        WeatherAnalyzer.Summary s = summary(9, 3, 12, 7, 15, 8, 18, 5);
        List<Garment> closet = Arrays.asList(g("padding", "black", "down"),
                g("long_tee", "white", "cotton"), g("jeans", "light_denim", "denim"));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertTrue(hasNote(best, "바지가 조금 추울 수 있어요"));
    }

    @Test
    public void 어제보다_추우면_한_단계_두껍게와_바지는_기모로() {
        // 어제: 긴팔 티(2) + 자켓(2) = 상체 4, 청바지(사계절)
        Garment tee = g("long_tee", "white", "cotton");
        Garment jacket = g("jacket", "navy", "cotton");
        Garment jeans = g("jeans", "light_denim", "denim");
        Garment fleece = g("fleece_pants", "black", "cotton");
        List<WornOutfit> history = new ArrayList<>();
        history.add(new WornOutfit(DAY.minusDays(1), jacket, null, tee, null, jeans, null, null, null));

        // 오늘: 최저 0° → 상체 목표 8, 기모 바지(겨울)가 맞다
        WeatherAnalyzer.Summary s = summary(9, 0, 12, 3, 15, 4, 18, 1);
        List<Garment> closet = Arrays.asList(tee, jacket, jeans, fleece,
                g("padding", "black", "down"), g("long_tee", "gray", "cotton"));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, history)).best();
        assertEquals(fleece.id, best.bottom.id);
        assertTrue(hasNote(best, "어제보다 훨씬 두껍게")); // 4 → 8
        assertTrue(hasNote(best, "바지는 기모로"));
    }

    @Test
    public void 어제_기록이_없으면_어제보다_안내_없음() {
        WeatherAnalyzer.Summary s = summary(9, 0, 12, 3, 15, 4, 18, 1);
        List<Garment> closet = Arrays.asList(g("padding", "black", "down"),
                g("long_tee", "gray", "cotton"), g("fleece_pants", "black", "cotton"));
        OutfitRecommender.Outfit best = OutfitRecommender.recommend(closet,
                cond(s, DAY, 0, null)).best();
        assertFalse(hasNote(best, "어제보다"));
    }

    // ───────────── 내일 코디 판단 ─────────────

    @Test
    public void 활동_종료_시각이_지나면_내일_코디() {
        java.time.LocalTime start = java.time.LocalTime.of(9, 0);
        java.time.LocalTime end = java.time.LocalTime.of(18, 0);
        assertFalse(WeatherAnalyzer.isActivityOver(DAY, start, end, DAY.atTime(17, 59)));
        assertTrue(WeatherAnalyzer.isActivityOver(DAY, start, end, DAY.atTime(18, 0)));
        assertTrue(WeatherAnalyzer.isActivityOver(DAY, start, end, DAY.atTime(23, 30)));
        // 자정을 넘기는 활동(22:00~02:00)은 23시에도 아직 진행 중
        assertFalse(WeatherAnalyzer.isActivityOver(DAY, java.time.LocalTime.of(22, 0),
                java.time.LocalTime.of(2, 0), DAY.atTime(23, 0)));
    }

    // ───────────── 확정·바꾸기 ─────────────

    @Test
    public void 옷을_바꾸면_보온_합을_다시_계산() {
        WeatherAnalyzer.Summary s = summary(9, 13, 12, 15, 15, 15, 18, 14);
        Garment knit = g("knit", "black", "cotton_acrylic");
        Garment tee = g("short_tee", "white", "cotton");
        Garment shirt = g("shirt", "white", "cotton");
        List<Garment> closet = Arrays.asList(knit, tee, shirt, g("jeans", "light_denim", "denim"));
        OutfitRecommender.Conditions c = cond(s, DAY, 0, null);
        OutfitRecommender.Result r = OutfitRecommender.recommend(closet, c);
        assertEquals(4, r.best().innerWarmth); // 니트 3 + 티 +1

        List<Garment> tops = OutfitRecommender.alternatives(closet, OutfitRecommender.SLOT_TOP, r.best());
        assertFalse(tops.contains(knit)); // 지금 입은 옷은 후보에서 뺀다
        OutfitRecommender.Outfit swapped = OutfitRecommender.swap(r.best(),
                OutfitRecommender.SLOT_TOP, shirt, c, r.targets);
        assertEquals(shirt.id, swapped.top.id);
        assertEquals(3, swapped.innerWarmth); // 셔츠 2 + 티 +1
    }

    @Test
    public void 받쳐_입는_옷은_색_점수에서_빠진다() {
        // 빨강 발열 내의를 받쳐 입어도 초록 바지와의 "어색함"이 생기지 않는다
        WeatherAnalyzer.Summary s = summary(9, 2, 12, 3, 15, 4, 18, 2);
        Garment top = g("long_tee", "white", "cotton");
        Garment thermal = g("thermal", "red", "polyester_rayon");
        Garment pants = g("fleece_pants", "green", "cotton");
        Garment padding = g("padding", "black", "down");
        OutfitRecommender.Conditions c = cond(s, DAY, 0, null);
        OutfitRecommender.Result r = OutfitRecommender.recommend(
                Arrays.asList(top, thermal, pants, padding), c);
        assertEquals(thermal.id, r.best().under.id);
        assertTrue(ColorRules.outfitScore(Arrays.asList("black", "white", "green")) > 0);
    }
}
