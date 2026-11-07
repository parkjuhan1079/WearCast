package com.juhan.wearcast.data.model;

/**
 * 응답의 "wind" 부분 (units=metric 이라 m/s 단위).
 */
public class Wind {
    public double speed;

    // 돌풍은 응답에 없을 때가 많다. double 대신 Double(객체)로 두면 없을 때 null이 된다.
    // 사용할 때는 항상 null인지 먼저 확인한다.
    public Double gust;
}
