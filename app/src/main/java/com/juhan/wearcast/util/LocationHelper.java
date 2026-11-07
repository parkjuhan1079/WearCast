package com.juhan.wearcast.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * 위치 가져오기.
 * 1) 위치 권한이 없으면 사용자에게 요청한다 (앱 실행 중 한 번만).
 * 2) 좌표는 "GPS 새 위치(5초) → Fused 새 위치(5초) → 기기의 마지막 위치 → 이 앱이 저장한 위치 → 서울"
 *    순서로 정한다.
 * 3) 좌표 → 한국어 동네 이름 (Geocoder).
 *
 * 권한 요청 창을 띄우려면 Fragment가 필요해서, Fragment의 onCreate()에서 만들어야 한다.
 */
public class LocationHelper {

    /** 위치 디버그 로그 태그. adb logcat -s WearCastLoc 로 볼 수 있다. */
    public static final String TAG = "WearCastLoc";

    /** 위치를 못 받을 때 쓰는 기본 좌표: 서울시청 */
    public static final double SEOUL_LAT = 37.5665;
    public static final double SEOUL_LON = 126.9780;

    private static final String PREFS = "wearcast_prefs";
    private static final String KEY_LAST_LAT = "last_lat";
    private static final String KEY_LAST_LON = "last_lon";

    /** 이번 앱 실행에서 이미 권한을 물어봤는지. 거부한 사람에게 화면마다 계속 묻지 않기 위함. */
    private static boolean askedThisRun = false;

    /** 새 위치를 기다리는 최대 시간: 5초. 넘으면 대체 위치를 쓴다. */
    private static final long CURRENT_LOCATION_TIMEOUT_MILLIS = 5000;

    /** 좌표를 어디서 얻었는지 (확인용으로 홈 화면에 표시). */
    public enum Source {
        CURRENT("현재 위치"),      // 방금 새로 받은 위치
        LAST_KNOWN("최근 위치"),   // 기기가 기억하는 마지막 위치 (getLastLocation)
        SAVED("저장 위치"),        // 이 앱이 SharedPreferences에 저장해 둔 위치
        DEFAULT("기본값");         // 서울시청

        public final String label;

        Source(String label) {
            this.label = label;
        }
    }

    /** 좌표가 정해지면 불리는 콜백 (항상 메인 스레드). */
    public interface OnLocationReady {
        void onLocation(double lat, double lon, Source source);
    }

    private final Context appContext;
    private final FusedLocationProviderClient fusedClient;
    private final ActivityResultLauncher<String[]> permissionLauncher;
    /** 5초 타이머를 돌리는 데 쓴다 (메인 스레드에서 실행). */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private OnLocationReady pendingCallback;

    public LocationHelper(Fragment fragment) {
        appContext = fragment.requireContext().getApplicationContext();
        fusedClient = LocationServices.getFusedLocationProviderClient(appContext);

        // 권한 요청 창의 결과(허용/거부)를 받는 콜백을 미리 등록해 둔다.
        // 허용이든 거부든 위치 정하기로 넘어간다 (거부면 저장 위치 또는 서울).
        // 정밀·대략 두 권한을 함께 요청해야 권한 창에서 사용자가 "정밀/대략"을 고를 수 있다.
        permissionLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> findLocation());
    }

    /** 정밀이든 대략이든 위치 권한이 하나라도 있으면 true. */
    public boolean hasPermission() {
        return isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
                || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    private boolean isGranted(String permission) {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** 좌표를 정해서 callback으로 알려준다. 필요하면 먼저 권한을 요청한다. */
    public void requestLocation(OnLocationReady callback) {
        pendingCallback = callback;
        if (!hasPermission() && !askedThisRun) {
            askedThisRun = true;
            permissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION});
            return; // 결과는 위에서 등록한 콜백으로 온다
        }
        findLocation();
    }

    private void findLocation() {
        if (!hasPermission()) {
            useSavedOrDefault(); // 권한이 없으면 기기 위치는 못 쓴다
            return;
        }
        requestGpsLocation();
    }

    /**
     * 1) GPS 위치를 5초 동안 기다린다.
     * Fused(BALANCED)는 대략적 위치 권한만 있으면 GPS를 켜지 않고 와이파이·IP 위치만 쓴다.
     * 에뮬레이터의 가상 위치(geo fix)는 GPS로만 들어오므로, GPS를 직접 한 번 물어본다.
     * (대략적 위치 권한만 있으면 GPS를 써도 좌표가 대략적으로 바뀌고, 10분에 한 번만 새 값이 온다.)
     */
    @SuppressLint("MissingPermission") // 권한 확인은 findLocation()에서 했다
    private void requestGpsLocation() {
        LocationManager locationManager =
                (LocationManager) appContext.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null || !locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Log.d(TAG, "GPS 사용 불가 → Fused로");
            requestFusedLocation();
            return;
        }

        Log.d(TAG, "GPS 위치 요청 (5초)");
        CancellationSignal cancelSignal = new CancellationSignal();
        // 람다 안에서 값을 바꾸려면 배열로 감싸야 한다. "GPS 결과와 5초 타이머 중 먼저 온 쪽만 처리"하기 위한 표시.
        final boolean[] finished = {false};

        Runnable timeout = () -> {
            if (finished[0]) return;
            finished[0] = true;
            cancelSignal.cancel(); // GPS 요청 취소
            Log.d(TAG, "GPS 5초 안에 못 받음 → Fused로");
            requestFusedLocation();
        };
        mainHandler.postDelayed(timeout, CURRENT_LOCATION_TIMEOUT_MILLIS);

        try {
            LocationManagerCompat.getCurrentLocation(locationManager, LocationManager.GPS_PROVIDER,
                    cancelSignal, ContextCompat.getMainExecutor(appContext), location -> {
                        if (finished[0]) return; // 이미 5초가 지나 다음 단계로 넘어감
                        finished[0] = true;
                        mainHandler.removeCallbacks(timeout);
                        if (location != null) {
                            Log.d(TAG, "GPS: 받은 지 " + ageSeconds(location) + "초");
                            saveLastLocation(location);
                            deliver(location.getLatitude(), location.getLongitude(), Source.CURRENT);
                        } else {
                            Log.d(TAG, "GPS 결과 null → Fused로");
                            requestFusedLocation();
                        }
                    });
        } catch (SecurityException e) {
            // 대략적 위치 권한으로 GPS를 못 쓰는 기기(Android 11 이하)
            finished[0] = true;
            mainHandler.removeCallbacks(timeout);
            Log.d(TAG, "GPS 권한 없음 → Fused로: " + e);
            requestFusedLocation();
        }
    }

    /** 2) Fused로 새 위치를 한 번 요청한다. (BALANCED = 동네 수준 정확도, 배터리 절약) */
    @SuppressLint("MissingPermission")
    private void requestFusedLocation() {
        //    - setDurationMillis(5000): 5초 안에 못 받으면 null로 끝낸다.
        //    - setMaxUpdateAgeMillis(0): 예전에 받아 둔 위치를 재활용하지 말고 새로 받는다.
        CurrentLocationRequest request = new CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(CURRENT_LOCATION_TIMEOUT_MILLIS)
                .setMaxUpdateAgeMillis(0)
                .build();
        Log.d(TAG, "getCurrentLocation 요청 (BALANCED, 5초)");
        fusedClient.getCurrentLocation(request, null)
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        Log.d(TAG, "getCurrentLocation: provider=" + location.getProvider()
                                + ", 받은 지 " + ageSeconds(location) + "초");
                        saveLastLocation(location);
                        deliver(location.getLatitude(), location.getLongitude(), Source.CURRENT);
                    } else {
                        Log.d(TAG, "getCurrentLocation 결과 null (5초 안에 못 받음)");
                        useLastKnown(); // 5초 안에 못 받음
                    }
                })
                .addOnFailureListener(e -> {
                    Log.d(TAG, "getCurrentLocation 실패: " + e);
                    useLastKnown();
                });
    }

    /** 3) 기기가 기억하는 마지막 위치 → 없으면 저장 위치·서울. */
    @SuppressLint("MissingPermission")
    private void useLastKnown() {
        fusedClient.getLastLocation()
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        Log.d(TAG, "getLastLocation: provider=" + location.getProvider()
                                + ", 받은 지 " + ageSeconds(location) + "초");
                        saveLastLocation(location);
                        deliver(location.getLatitude(), location.getLongitude(), Source.LAST_KNOWN);
                    } else {
                        Log.d(TAG, "getLastLocation 결과 null");
                        useSavedOrDefault();
                    }
                })
                .addOnFailureListener(e -> useSavedOrDefault());
    }

    /** 4) 이 앱이 저장해 둔 위치 → 5) 없으면 서울. */
    private void useSavedOrDefault() {
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.contains(KEY_LAST_LAT) && prefs.contains(KEY_LAST_LON)) {
            deliver(prefs.getFloat(KEY_LAST_LAT, 0f), prefs.getFloat(KEY_LAST_LON, 0f), Source.SAVED);
        } else {
            deliver(SEOUL_LAT, SEOUL_LON, Source.DEFAULT);
        }
    }

    private void saveLastLocation(Location location) {
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putFloat(KEY_LAST_LAT, (float) location.getLatitude())
                .putFloat(KEY_LAST_LON, (float) location.getLongitude())
                .apply();
    }

    /** 위치가 몇 초 전에 측정된 것인지 (로그 확인용). */
    private static long ageSeconds(Location location) {
        long nowNanos = android.os.SystemClock.elapsedRealtimeNanos();
        return (nowNanos - location.getElapsedRealtimeNanos()) / 1_000_000_000L;
    }

    private void deliver(double lat, double lon, Source source) {
        Log.d(TAG, "위치 결정: lat=" + lat + ", lon=" + lon + ", 출처=" + source);
        if (pendingCallback != null) {
            pendingCallback.onLocation(lat, lon, source);
        }
    }

    /**
     * 좌표 → 한국어 동네 이름 (예: "강남구 역삼동"). 실패하면 null.
     * Geocoder는 인터넷을 써서 오래 걸릴 수 있으므로 **반드시 백그라운드 스레드에서** 부른다.
     */
    @SuppressWarnings("deprecation") // 새 방식(리스너)은 API 33부터라서 minSdk 26에서는 이 방식을 쓴다.
    public static String findPlaceName(Context context, double lat, double lon) {
        // 기기에 Geocoder 기능이 없으면(Google Play가 없는 에뮬레이터 등) 바로 포기한다.
        if (!Geocoder.isPresent()) {
            Log.d(TAG, "Geocoder 없음");
            return null;
        }
        try {
            Geocoder geocoder = new Geocoder(context, Locale.KOREA);
            List<Address> results = geocoder.getFromLocation(lat, lon, 1);
            if (results == null || results.isEmpty()) {
                Log.d(TAG, "Geocoder 결과 없음: lat=" + lat + ", lon=" + lon);
                return null;
            }
            String name = makePlaceName(results.get(0));
            Log.d(TAG, "Geocoder: lat=" + lat + ", lon=" + lon + " → " + name
                    + " (" + results.get(0).getAddressLine(0) + ")");
            return name;
        } catch (IOException | IllegalArgumentException e) {
            Log.d(TAG, "Geocoder 실패: " + e);
            return null;
        }
    }

    /** 주소에서 "구 + 동" 형태의 짧은 이름을 만든다. 없는 칸은 건너뛴다. */
    private static String makePlaceName(Address address) {
        // 한국 주소: adminArea=서울특별시, subLocality/locality=강남구, thoroughfare=역삼동
        // 구 칸이 비어 있는 주소도 있어서(예: "서울특별시 역삼동") 그때는 시·도 이름을 쓴다.
        String gu = address.getSubLocality();
        if (gu == null) gu = address.getLocality();
        if (gu == null) gu = address.getAdminArea();
        String dong = address.getThoroughfare();

        StringBuilder name = new StringBuilder();
        if (gu != null) {
            name.append(gu);
        }
        if (dong != null && !dong.equals(gu)) {
            if (name.length() > 0) name.append(' ');
            name.append(dong);
        }
        if (name.length() == 0 && address.getAdminArea() != null) {
            name.append(address.getAdminArea());
        }
        return name.length() > 0 ? name.toString() : null;
    }
}
