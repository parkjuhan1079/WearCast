package com.juhan.wearcast.data;

import android.content.Context;

import com.juhan.wearcast.domain.ClothingCatalog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * assets 폴더의 JSON 파일을 읽어서 domain/ClothingCatalog에 넘긴다.
 * 파일을 읽으려면 Context가 필요해서 이 일은 data 계층이 맡는다.
 *
 * 파일 읽기는 디스크 작업이라 백그라운드 스레드에서 부른다.
 * 세부 종류 표는 앱 실행 중 바뀌지 않으므로 한 번 읽으면 저장해 두고 계속 쓴다.
 */
public final class CatalogLoader {

    private static ClothingCatalog catalog;

    private CatalogLoader() {
    }

    /** 세부 종류 표 (처음 한 번만 파일을 읽는다) */
    public static synchronized ClothingCatalog getCatalog(Context context) {
        if (catalog == null) {
            catalog = ClothingCatalog.fromJson(readAsset(context, "clothing_catalog.json"));
        }
        return catalog;
    }

    /** 기본 옷장 목록 (첫 실행 세팅에서만 쓰므로 저장해 두지 않는다) */
    public static List<ClothingCatalog.DefaultItem> loadDefaultCloset(Context context) {
        return ClothingCatalog.parseDefaultCloset(readAsset(context, "default_closet.json"));
    }

    private static String readAsset(Context context, String fileName) {
        // try-with-resources: 다 읽으면 파일을 자동으로 닫는다.
        try (InputStream in = context.getAssets().open(fileName)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            // 앱 안에 들어 있는 파일이라 없으면 프로그램 오류다.
            throw new IllegalStateException("assets/" + fileName + " 을 읽지 못했습니다", e);
        }
    }
}
