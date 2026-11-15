package com.juhan.wearcast.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.db.AppDatabase;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.data.db.WearRecordDao;
import com.juhan.wearcast.data.db.WearRecordItem;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.WearRoles;
import com.juhan.wearcast.util.Clock;
import com.juhan.wearcast.util.DayWatcher;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 시연·테스트 모드 (기능 11번, 10단계). 설정 화면에서 버전 글자를 5번 누르면 열린다.
 * - 켜기: 지금 데이터를 스냅샷으로 복사해 둔다 (DemoSnapshot)
 * - 날씨 직접 입력: WeatherRepository가 API 대신 입력값으로 날씨를 만든다 (DemoWeather)
 * - 날짜 하루 넘기기: util/Clock의 날짜 오프셋을 1씩 늘린다
 * - 샘플 착용 기록: 지난 며칠의 착용 기록을 만든다
 * - 끄기: 스냅샷으로 되돌리고 실제 날씨를 다시 불러온다 → 시연 중 바뀐 것이 모두 사라진다
 *
 * 켜짐 여부·날짜 오프셋·입력한 날씨는 "wearcast_demo" 설정 파일에 따로 저장한다.
 * (스냅샷은 "wearcast_prefs"만 되돌리므로, 여기 값은 되돌리기에 휩쓸리지 않는다. 백업에서도 뺀다)
 * 앱 전체에서 하나만 쓴다(싱글톤).
 */
public class DemoMode {

    /** 시연 모드 설정 파일 이름 (백업 규칙에서 제외) */
    public static final String PREFS = "wearcast_demo";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_OFFSET = "offset_days";
    private static final String KEY_TEMP = "temp";
    private static final String KEY_FEELS = "feels";
    private static final String KEY_POP = "pop";
    private static final String KEY_WIND = "wind";
    private static final String KEY_HUMIDITY = "humidity";

    /** 샘플 착용 기록을 만드는 기간: 6일 전 ~ 2일 전 (어제는 비워서 "어제 뭐 입었어?" 카드가 나오게) */
    private static final int SAMPLE_FROM_DAYS = 6;
    private static final int SAMPLE_TO_DAYS = 2;
    /** 샘플 기록에서 이 체감보다 추우면 아우터도 넣는다 */
    private static final double SAMPLE_OUTER_FEELS = 17;

    /** 화면 위쪽 "시연 모드 · 11월 16일" 표시에 쓰는 상태 */
    public static class State {
        public final boolean enabled;
        /** 시연 날짜 (Clock.today()) */
        public final LocalDate date;

        State(boolean enabled, LocalDate date) {
            this.enabled = enabled;
            this.date = date;
        }
    }

    /** 끝나면 메인 스레드에서 불리는 콜백. error는 실패했을 때만 (성공이면 null) */
    public interface OnDone {
        void onDone(String error);
    }

    /** 샘플 기록을 몇 개 만들었는지 (메인 스레드) */
    public interface OnCreated {
        void onCreated(int count);
    }

    private static DemoMode instance;

    public static synchronized DemoMode getInstance(Context context) {
        if (instance == null) {
            instance = new DemoMode(context.getApplicationContext());
        }
        return instance;
    }

    private final Context appContext;
    private final SharedPreferences prefs;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** 백그라운드 작업이 끝난 뒤 메인 스레드에서 콜백을 부르기 위한 Handler */
    private final Handler main = new Handler(Looper.getMainLooper());

    private DemoMode(Context appContext) {
        this.appContext = appContext;
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * 앱을 켤 때 한 번 (WearCastApp.onCreate, 메인 스레드).
     * 시연 중에 앱을 껐다 켜도 시연 날짜·시연 날씨가 그대로 이어지게 한다.
     */
    public void init() {
        if (isEnabled()) {
            Clock.setOffsetDays(prefs.getLong(KEY_OFFSET, 0));
            WeatherRepository.getInstance().setDemoInput(getInput());
        }
        publish();
    }

    public LiveData<State> getState() {
        return state;
    }

    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    private void publish() {
        state.setValue(new State(isEnabled(), Clock.today()));
        DayWatcher.check(); // 11단계: 날짜를 넘기거나 시연 모드를 켜고 끄면 화면들이 새 날짜로 다시 계산
    }

    // ─────────────────────────── 켜기 / 끄기 ───────────────────────────

    /** 시연 모드 켜기: 스냅샷을 찍고(백그라운드) → 시연 날씨로 바꾼다(메인) */
    public void start(OnDone onDone) {
        if (isEnabled()) {
            onDone.onDone(null);
            return;
        }
        executor.execute(() -> {
            try {
                DemoSnapshot.take(appContext);
            } catch (IOException | RuntimeException e) {
                main.post(() -> onDone.onDone(e.getMessage()));
                return;
            }
            // 여기부터는 화면(LiveData)을 바꾸므로 메인 스레드에서
            main.post(() -> {
                prefs.edit().putBoolean(KEY_ENABLED, true).putLong(KEY_OFFSET, 0).commit();
                Clock.setOffsetDays(0);
                WeatherRepository.getInstance().setDemoInput(getInput());
                publish();
                onDone.onDone(null);
            });
        });
    }

    /**
     * 시연 모드 끄기: DB를 닫고 스냅샷으로 되돌린 뒤(백그라운드) → 실제 날짜·실제 날씨로 돌아간다(메인).
     * 열려 있던 화면들은 닫힌 DB를 붙잡고 있으므로, 콜백에서 화면을 처음부터 다시 연다.
     */
    public void stop(OnDone onDone) {
        executor.execute(() -> {
            String error = null;
            try {
                if (!DemoSnapshot.restore(appContext)) {
                    error = "스냅샷이 없어서 데이터를 되돌리지 못했어요";
                }
            } catch (IOException | RuntimeException e) {
                error = e.getMessage();
            }
            String result = error;
            main.post(() -> {
                prefs.edit().putBoolean(KEY_ENABLED, false).putLong(KEY_OFFSET, 0).commit();
                Clock.setOffsetDays(0);
                WeatherRepository.getInstance().exitDemo(); // 다음 호출에서 실제 날씨를 강제로 받는다
                publish();
                onDone.onDone(result);
            });
        });
    }

    // ─────────────────────────── 날씨 · 날짜 ───────────────────────────

    public DemoWeather.Input getInput() {
        DemoWeather.Input d = DemoWeather.Input.defaults();
        return new DemoWeather.Input(
                prefs.getFloat(KEY_TEMP, (float) d.temp),
                prefs.getFloat(KEY_FEELS, (float) d.feelsLike),
                prefs.getInt(KEY_POP, d.popPercent),
                prefs.getFloat(KEY_WIND, (float) d.wind),
                prefs.getInt(KEY_HUMIDITY, d.humidity));
    }

    /** 입력한 날씨를 저장하고 바로 적용한다 (홈·시간별 날씨·추천·경고가 이 값으로 바뀐다) */
    public void setInput(DemoWeather.Input input) {
        prefs.edit()
                .putFloat(KEY_TEMP, (float) input.temp)
                .putFloat(KEY_FEELS, (float) input.feelsLike)
                .putInt(KEY_POP, input.popPercent)
                .putFloat(KEY_WIND, (float) input.wind)
                .putInt(KEY_HUMIDITY, input.humidity)
                .apply();
        if (isEnabled()) {
            WeatherRepository.getInstance().setDemoInput(input);
        }
    }

    /** 날짜 하루 넘기기: Clock 오프셋 +1 → 새 날짜의 시연 날씨를 다시 만든다 */
    public void nextDay() {
        if (!isEnabled()) {
            return;
        }
        long offset = Clock.getOffsetDays() + 1;
        prefs.edit().putLong(KEY_OFFSET, offset).apply();
        Clock.setOffsetDays(offset);
        WeatherRepository.getInstance().setDemoInput(getInput());
        publish();
    }

    // ─────────────────────────── 샘플 착용 기록 ───────────────────────────

    /**
     * 6일 전 ~ 2일 전에 하루 한 벌씩 착용 기록을 만든다 (이미 기록이 있는 날은 건너뛴다).
     * 옷장의 상의·하의·신발(추우면 아우터)을 돌아가며 골라서 게이지·신선도를 볼 수 있다.
     * 어제는 비워 두고 아침 카드 "답함" 표시를 지워서 "어제 뭐 입었어?" 카드가 나오게 한다.
     * 시연 모드에서만 만들 수 있고, 끄면 스냅샷 복원으로 사라진다.
     */
    public void makeSampleRecords(OnCreated onCreated) {
        if (!isEnabled()) {
            onCreated.onCreated(0);
            return;
        }
        double feels = getInput().feelsLike;
        executor.execute(() -> {
            int count = createSamples(feels);
            main.post(() -> onCreated.onCreated(count));
        });
    }

    /** ⚠ 백그라운드 스레드에서 부른다 (DB 작업) */
    private int createSamples(double feels) {
        ClothingCatalog catalog = CatalogLoader.getCatalog(appContext);
        AppDatabase db = AppDatabase.getInstance(appContext);
        WearRecordDao dao = db.wearRecordDao();
        AppSettings settings = new AppSettings(appContext);

        // 대분류별로 나눈다 (발열 내의처럼 받쳐 입기 전용인 옷은 뺀다)
        List<ClothingItem> tops = new ArrayList<>();
        List<ClothingItem> bottoms = new ArrayList<>();
        List<ClothingItem> outers = new ArrayList<>();
        List<ClothingItem> shoes = new ArrayList<>();
        for (ClothingItem item : db.clothingItemDao().getAll()) {
            ClothingCatalog.SubType s = catalog.subType(item.subType);
            if (s == null || s.underOnly) {
                continue;
            }
            switch (item.category) {
                case ClothingCatalog.TOP: tops.add(item); break;
                case ClothingCatalog.BOTTOM: bottoms.add(item); break;
                case ClothingCatalog.OUTER: if (!s.midLayer) outers.add(item); break;
                case ClothingCatalog.SHOES: shoes.add(item); break;
                default: break;
            }
        }
        if (tops.isEmpty() || bottoms.isEmpty()) {
            return 0;
        }

        LocalDate today = Clock.today();
        int count = 0;
        for (int daysAgo = SAMPLE_FROM_DAYS; daysAgo >= SAMPLE_TO_DAYS; daysAgo--) {
            LocalDate date = today.minusDays(daysAgo);
            if (dao.maxSeq(date.toString()) > 0) {
                continue; // 이미 기록이 있는 날
            }
            int k = SAMPLE_FROM_DAYS - daysAgo; // 0, 1, 2 … 날마다 다른 옷
            List<ClothingItem> picked = new ArrayList<>();
            picked.add(tops.get(k % tops.size()));
            picked.add(bottoms.get(k % bottoms.size()));
            if (feels < SAMPLE_OUTER_FEELS && !outers.isEmpty()) {
                picked.add(outers.get(k % outers.size()));
            }
            if (!shoes.isEmpty()) {
                picked.add(shoes.get(k % shoes.size()));
            }

            // 역할(OUTER·TOP·BOTTOM …)은 domain의 WearRoles로 정한다
            List<ClothingCatalog.SubType> subTypes = new ArrayList<>();
            for (ClothingItem item : picked) {
                subTypes.add(catalog.subType(item.subType));
            }
            List<String> roles = WearRoles.assign(subTypes);
            List<WearRecordItem> rows = new ArrayList<>();
            for (int i = 0; i < picked.size(); i++) {
                WearRecordItem row = new WearRecordItem();
                row.itemId = picked.get(i).id;
                row.role = roles.get(i);
                rows.add(row);
            }

            WearRecord record = new WearRecord();
            record.date = date.toString();
            record.startTime = settings.getDefaultStart().toString();
            record.endTime = settings.getDefaultEnd().toString();
            record.maxFeels = feels;
            dao.insertNextSeq(record, rows);
            count++;
        }

        // 아침 카드를 볼 수 있게: 샘플 첫날부터 앱을 쓴 것으로, 어제는 "답 안 함"·"외출 안 함 아님"
        settings.setFirstUseDate(today.minusDays(SAMPLE_FROM_DAYS));
        settings.clearCardAnswered();
        settings.setStayHome(today.minusDays(1), false);
        return count;
    }
}
