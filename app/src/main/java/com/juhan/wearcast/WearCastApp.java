package com.juhan.wearcast;

import android.app.Application;

import com.juhan.wearcast.data.DemoMode;

/**
 * 앱 전체의 시작점 (AndroidManifest의 application android:name).
 * 화면이 하나도 만들어지기 전에 한 번 불린다.
 *
 * 10단계: 시연 모드가 켜진 채 앱을 껐다 켜도 시연 날짜(Clock 오프셋)와 시연 날씨가
 * 첫 화면부터 적용되도록 여기서 먼저 불러 둔다.
 */
public class WearCastApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        DemoMode.getInstance(this).init();
    }
}
