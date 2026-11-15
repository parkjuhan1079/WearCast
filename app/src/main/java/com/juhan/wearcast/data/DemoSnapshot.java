package com.juhan.wearcast.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.juhan.wearcast.data.db.AppDatabase;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 시연 모드 스냅샷 (10단계).
 * 시연 모드를 켤 때 지금 데이터(Room DB 파일 + 설정)를 복사해 두고, 끌 때 그대로 되돌린다.
 * → 시연 중에 만든 착용 기록·냄새 기록·세탁 상태·하루 날씨·설정 변경이 모두 사라진다.
 *
 * 저장 위치: files/demo_snapshot/ (백업 규칙에서 제외한다)
 * 시연 모드 켜짐 여부·날짜 오프셋은 여기에 넣지 않고 DemoMode가 다른 설정 파일에 저장한다
 * (스냅샷을 되돌려도 "시연 모드 꺼짐"이 지워지지 않게).
 *
 * ⚠ 파일을 읽고 쓰므로 백그라운드 스레드에서만 부른다.
 */
public final class DemoSnapshot {

    /** files/ 아래 스냅샷 폴더 이름 (backup_rules.xml·data_extraction_rules.xml에서 제외) */
    public static final String DIR = "demo_snapshot";
    private static final String PREFS_FILE = "prefs.json";
    /** DB 본 파일 + WAL 모드의 보조 파일 2개 */
    private static final String[] DB_SUFFIXES = {"", "-wal", "-shm"};

    /** 설정 한 줄 (JSON으로 저장할 때 값의 종류도 같이 적는다) */
    private static class PrefEntry {
        String key;
        String type;   // boolean / int / long / float / string / set
        String value;
        List<String> set;
    }

    private DemoSnapshot() {
    }

    public static boolean exists(Context context) {
        return new File(dir(context), AppDatabase.DB_NAME).exists();
    }

    /**
     * 스냅샷 찍기.
     * 1) WAL 체크포인트: Room은 WAL 모드라서 최근 변경이 -wal 파일에만 있을 수 있다.
     *    체크포인트를 하면 -wal 내용이 본 파일(wearcast.db)에 합쳐진다. 그래도 안전하게 -wal·-shm도 복사한다.
     * 2) DB 파일 3개 복사
     * 3) 설정(SharedPreferences)은 파일 대신 값을 JSON으로 저장한다
     *    (Android가 설정을 메모리에 들고 있어서, 파일만 바꿔 끼우면 앱이 예전 값을 다시 덮어쓰기 때문)
     */
    public static void take(Context context) throws IOException {
        AppDatabase db = AppDatabase.getInstance(context);
        Cursor c = db.getOpenHelper().getWritableDatabase().query("PRAGMA wal_checkpoint(FULL)");
        c.moveToFirst();
        c.close();

        File dir = dir(context);
        deleteDir(dir);
        if (!dir.mkdirs()) {
            throw new IOException("스냅샷 폴더를 만들 수 없어요");
        }
        for (String suffix : DB_SUFFIXES) {
            File src = context.getDatabasePath(AppDatabase.DB_NAME + suffix);
            if (src.exists()) {
                copy(src, new File(dir, AppDatabase.DB_NAME + suffix));
            }
        }
        savePrefs(prefs(context), new File(dir, PREFS_FILE));
    }

    /**
     * 스냅샷으로 되돌리기: DB를 닫고 → 파일 3개를 되돌리고(스냅샷에 없던 -wal·-shm은 지운다)
     * → 설정을 되돌린 뒤 → 스냅샷을 지운다. DB는 다음에 getInstance()를 부를 때 새로 열린다.
     *
     * @return 스냅샷이 없어서 되돌리지 못했으면 false
     */
    public static boolean restore(Context context) throws IOException {
        File dir = dir(context);
        if (!new File(dir, AppDatabase.DB_NAME).exists()) {
            return false;
        }
        AppDatabase.closeInstance();
        for (String suffix : DB_SUFFIXES) {
            File saved = new File(dir, AppDatabase.DB_NAME + suffix);
            File target = context.getDatabasePath(AppDatabase.DB_NAME + suffix);
            if (saved.exists()) {
                copy(saved, target);
            } else if (target.exists() && !target.delete()) {
                throw new IOException(target.getName() + " 파일을 지울 수 없어요");
            }
        }
        File prefsFile = new File(dir, PREFS_FILE);
        if (prefsFile.exists()) {
            restorePrefs(prefs(context), prefsFile);
        }
        deleteDir(dir);
        return true;
    }

    // ─────────────────────────── 설정 ───────────────────────────

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE);
    }

    /** 설정의 모든 값을 종류와 함께 JSON으로 저장 */
    private static void savePrefs(SharedPreferences prefs, File file) throws IOException {
        List<PrefEntry> list = new ArrayList<>();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            Object v = e.getValue();
            PrefEntry p = new PrefEntry();
            p.key = e.getKey();
            if (v instanceof Boolean) p.type = "boolean";
            else if (v instanceof Integer) p.type = "int";
            else if (v instanceof Long) p.type = "long";
            else if (v instanceof Float) p.type = "float";
            else if (v instanceof Set) p.type = "set";
            else p.type = "string";
            if (v instanceof Set) {
                p.set = new ArrayList<>();
                for (Object o : (Set<?>) v) {
                    p.set.add(String.valueOf(o));
                }
            } else {
                p.value = String.valueOf(v);
            }
            list.add(p);
        }
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            new Gson().toJson(list, w);
        }
    }

    /** 설정을 모두 지우고 JSON의 값으로 다시 넣는다. commit(): 끝날 때까지 기다려서 확실히 저장 */
    private static void restorePrefs(SharedPreferences prefs, File file) throws IOException {
        List<PrefEntry> list;
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            list = new Gson().fromJson(r, new TypeToken<List<PrefEntry>>() { }.getType());
        }
        SharedPreferences.Editor editor = prefs.edit().clear();
        if (list != null) {
            for (PrefEntry p : list) {
                switch (p.type) {
                    case "boolean": editor.putBoolean(p.key, Boolean.parseBoolean(p.value)); break;
                    case "int": editor.putInt(p.key, Integer.parseInt(p.value)); break;
                    case "long": editor.putLong(p.key, Long.parseLong(p.value)); break;
                    case "float": editor.putFloat(p.key, Float.parseFloat(p.value)); break;
                    case "set":
                        editor.putStringSet(p.key,
                                new HashSet<>(p.set != null ? p.set : new ArrayList<>()));
                        break;
                    default: editor.putString(p.key, p.value); break;
                }
            }
        }
        editor.commit();
    }

    // ─────────────────────────── 파일 ───────────────────────────

    private static File dir(Context context) {
        return new File(context.getFilesDir(), DIR);
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
        }
    }

    private static void deleteDir(File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }
}
