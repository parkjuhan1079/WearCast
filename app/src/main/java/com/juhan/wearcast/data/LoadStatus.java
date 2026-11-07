package com.juhan.wearcast.data;

/** 날씨 불러오기 상태. 화면은 이 값을 보고 로딩 표시·내용·오류 안내를 바꾼다. */
public enum LoadStatus {
    LOADING,
    SUCCESS,
    ERROR
}
