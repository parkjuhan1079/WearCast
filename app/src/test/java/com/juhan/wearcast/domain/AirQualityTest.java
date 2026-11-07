package com.juhan.wearcast.domain;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AirQualityTest {

    @Test
    public void pm10_경계값() {
        assertEquals(AirQuality.Grade.GOOD, AirQuality.gradePm10(30));
        assertEquals(AirQuality.Grade.NORMAL, AirQuality.gradePm10(31));
        assertEquals(AirQuality.Grade.NORMAL, AirQuality.gradePm10(80));
        assertEquals(AirQuality.Grade.BAD, AirQuality.gradePm10(81));
        assertEquals(AirQuality.Grade.BAD, AirQuality.gradePm10(150));
        assertEquals(AirQuality.Grade.VERY_BAD, AirQuality.gradePm10(151));
    }

    @Test
    public void pm25_경계값() {
        assertEquals(AirQuality.Grade.GOOD, AirQuality.gradePm25(15));
        assertEquals(AirQuality.Grade.NORMAL, AirQuality.gradePm25(16));
        assertEquals(AirQuality.Grade.NORMAL, AirQuality.gradePm25(35));
        assertEquals(AirQuality.Grade.BAD, AirQuality.gradePm25(36));
        assertEquals(AirQuality.Grade.BAD, AirQuality.gradePm25(75));
        assertEquals(AirQuality.Grade.VERY_BAD, AirQuality.gradePm25(76));
    }

    @Test
    public void 소수는_반올림해서_비교() {
        assertEquals(AirQuality.Grade.GOOD, AirQuality.gradePm10(30.4));
        assertEquals(AirQuality.Grade.NORMAL, AirQuality.gradePm10(30.5));
    }

    @Test
    public void 둘_중_나쁜_등급() {
        // PM10은 좋음, PM2.5는 나쁨 → 나쁨
        assertEquals(AirQuality.Grade.BAD, AirQuality.overall(20, 40));
        // PM10은 매우 나쁨, PM2.5는 보통 → 매우 나쁨
        assertEquals(AirQuality.Grade.VERY_BAD, AirQuality.overall(200, 20));
        assertEquals(AirQuality.Grade.GOOD, AirQuality.overall(10, 5));
    }
}
