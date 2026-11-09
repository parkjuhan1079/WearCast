package com.juhan.wearcast.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 색 조합 점수 (PLAN 4.5절). 순수 Java라 JUnit으로 테스트할 수 있다.
 *
 *   +2 잘 어울림: 아래 GOOD 목록
 *   +1 무난: 기본색끼리(같은 색 포함), 기본색 + 포인트색
 *   −2 어색함: 레드+그린, 레드+핑크, 블루+그린
 *   코디 전체에 서로 다른 포인트색이 2가지 이상이면 −2
 *
 * 데님 색: 연청·중청·진청은 "데님"(블루 계열 기본색), 흑청은 블랙 계열 기본색으로 본다.
 */
public final class ColorRules {

    static final double GOOD = 2;
    static final double OK = 1;
    static final double BAD = -2;
    static final double MANY_POINTS = -2;

    // 기본색 8 (+ 데님 2묶음)
    private static final Set<String> BASE = new HashSet<>();
    // 포인트색 4
    private static final Set<String> POINT = new HashSet<>();
    // 짝 목록은 "a+b"를 이름 순서로 정렬해서 넣는다 → 순서와 상관없이 찾을 수 있다.
    private static final Set<String> GOOD_PAIRS = new HashSet<>();
    private static final Set<String> BAD_PAIRS = new HashSet<>();

    static {
        String[] base = {"black", "white", "ivory", "gray", "navy", "beige", "khaki", "brown",
                "denim", "black_denim"};
        for (String c : base) BASE.add(c);
        String[] point = {"blue", "red", "green", "pink"};
        for (String c : point) POINT.add(c);

        String[][] good = {
                {"navy", "beige"}, {"navy", "white"}, {"navy", "gray"},
                {"black", "white"}, {"black", "gray"}, {"gray", "white"},
                {"khaki", "beige"}, {"khaki", "black"}, {"khaki", "ivory"},
                {"brown", "ivory"}, {"brown", "beige"},
                {"denim", "white"}, {"denim", "ivory"},
                {"black_denim", "gray"},
                {"green", "beige"}, {"pink", "gray"}, {"blue", "white"}};
        for (String[] p : good) GOOD_PAIRS.add(pairKey(p[0], p[1]));

        String[][] bad = {{"red", "green"}, {"red", "pink"}, {"blue", "green"}};
        for (String[] p : bad) BAD_PAIRS.add(pairKey(p[0], p[1]));
    }

    private ColorRules() {
    }

    /** 연청·중청·진청 → "denim", 나머지는 그대로 */
    static String family(String color) {
        if ("light_denim".equals(color) || "mid_denim".equals(color) || "dark_denim".equals(color)) {
            return "denim";
        }
        return color;
    }

    private static String pairKey(String a, String b) {
        return a.compareTo(b) < 0 ? a + "+" + b : b + "+" + a;
    }

    /** 두 색의 점수: +2 / +1 / 0 / −2 */
    public static double pairScore(String color1, String color2) {
        if (color1 == null || color2 == null) {
            return 0;
        }
        String a = family(color1);
        String b = family(color2);
        String key = pairKey(a, b);
        if (GOOD_PAIRS.contains(key)) return GOOD;
        if (BAD_PAIRS.contains(key)) return BAD;
        boolean aBase = BASE.contains(a);
        boolean bBase = BASE.contains(b);
        if (aBase && bBase) return OK;                                   // 기본색끼리 (같은 색 포함)
        if (aBase && POINT.contains(b) || bBase && POINT.contains(a)) return OK; // 기본색 + 포인트색
        return 0; // 포인트색끼리 등 목록에 없는 조합
    }

    public static boolean isPoint(String color) {
        return POINT.contains(color);
    }

    /**
     * 겉으로 보이는 옷 색들(아우터·중간·상의·하의)의 점수.
     * = 두 벌씩 짝지은 점수의 평균 + (서로 다른 포인트색 2가지 이상이면 −2).
     * 받쳐 입는 옷(티·발열 내의)은 거의 안 보이므로 넣지 않는다.
     */
    public static double outfitScore(List<String> visibleColors) {
        double sum = 0;
        int pairs = 0;
        for (int i = 0; i < visibleColors.size(); i++) {
            for (int j = i + 1; j < visibleColors.size(); j++) {
                sum += pairScore(visibleColors.get(i), visibleColors.get(j));
                pairs++;
            }
        }
        double score = pairs > 0 ? sum / pairs : 0;

        Set<String> points = new HashSet<>();
        for (String c : visibleColors) {
            if (isPoint(c)) points.add(c);
        }
        if (points.size() >= 2) {
            score += MANY_POINTS;
        }
        return score;
    }
}
