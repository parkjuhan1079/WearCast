package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

/** 색 조합 점수 (PLAN 4.5절) */
public class ColorRulesTest {

    @Test
    public void 잘_어울리는_짝은_2점_순서와_상관없음() {
        assertEquals(2, ColorRules.pairScore("navy", "beige"), 0.001);
        assertEquals(2, ColorRules.pairScore("beige", "navy"), 0.001);
        assertEquals(2, ColorRules.pairScore("black", "white"), 0.001);
        assertEquals(2, ColorRules.pairScore("pink", "gray"), 0.001);
    }

    @Test
    public void 연청_중청_진청은_데님으로_흑청은_따로() {
        assertEquals(2, ColorRules.pairScore("light_denim", "white"), 0.001);
        assertEquals(2, ColorRules.pairScore("dark_denim", "ivory"), 0.001);
        assertEquals(2, ColorRules.pairScore("black_denim", "gray"), 0.001);
        assertEquals(1, ColorRules.pairScore("black_denim", "beige"), 0.001); // 기본색끼리
    }

    @Test
    public void 기본색끼리와_기본색_포인트색은_1점() {
        assertEquals(1, ColorRules.pairScore("black", "black"), 0.001); // 같은 색 포함
        assertEquals(1, ColorRules.pairScore("navy", "brown"), 0.001);
        assertEquals(1, ColorRules.pairScore("black", "red"), 0.001);
    }

    @Test
    public void 어색한_짝은_마이너스_2점() {
        assertEquals(-2, ColorRules.pairScore("red", "green"), 0.001);
        assertEquals(-2, ColorRules.pairScore("pink", "red"), 0.001);
        assertEquals(-2, ColorRules.pairScore("blue", "green"), 0.001);
    }

    @Test
    public void 코디_점수는_짝_평균_더하기_포인트색_규칙() {
        // 네이비 + 화이트 + 베이지: (2 + 2 + 1) / 3
        assertEquals(5.0 / 3, ColorRules.outfitScore(Arrays.asList("navy", "white", "beige")), 0.001);
        // 빨강 + 파랑 + 검정: 짝 (0 + 1 + 1) / 3, 포인트색 2가지 → −2
        assertEquals(2.0 / 3 - 2, ColorRules.outfitScore(Arrays.asList("red", "blue", "black")), 0.001);
    }
}
