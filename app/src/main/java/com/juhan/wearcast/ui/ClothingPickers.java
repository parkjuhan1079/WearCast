package com.juhan.wearcast.ui;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.juhan.wearcast.R;
import com.juhan.wearcast.domain.BottomGrade;
import com.juhan.wearcast.domain.ClothingCatalog;

import java.util.List;

/**
 * 옷을 고를 때 쓰는 목록 대화상자 모음: 대분류 → 세부 종류 → 색 → 소재 → 세탁 방법.
 * 첫 실행 세팅의 "다른 옷 추가"와 옷 등록·수정 화면(ItemEditActivity)이 같은 대화상자를 쓰도록 한곳에 모았다.
 *
 * 대화상자는 고르는 순간 바로 닫히고, 고른 값은 콜백(람다)으로 돌려준다.
 * 바깥을 눌러 취소하면 onCancel이 불린다 (필요 없으면 null).
 */
public final class ClothingPickers {

    /** 고른 값을 받는 콜백 */
    public interface OnPicked<T> {
        void onPicked(T value);
    }

    private ClothingPickers() {
    }

    /** 대분류 고르기 (아우터·상의·하의·신발·액세서리) */
    public static void pickCategory(Context context, ClothingCatalog catalog,
                                    OnPicked<String> onPicked, Runnable onCancel) {
        List<ClothingCatalog.Category> categories = catalog.getCategories();
        String[] labels = new String[categories.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = categories.get(i).name;
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.picker_category_title)
                .setItems(labels, (dialog, which) -> onPicked.onPicked(categories.get(which).id))
                .setOnCancelListener(dialog -> runIfNotNull(onCancel))
                .create());
    }

    /** 세부 종류 고르기 (예: 상의 → 반팔 티, 긴팔 티 …). 상체 옷은 보온 지수, 바지는 기본 등급도 함께 보여준다. */
    public static void pickSubType(Context context, ClothingCatalog catalog, String categoryId,
                                   OnPicked<ClothingCatalog.SubType> onPicked, Runnable onCancel) {
        List<ClothingCatalog.SubType> subTypes = catalog.subTypesOf(categoryId);
        String[] labels = new String[subTypes.size()];
        for (int i = 0; i < labels.length; i++) {
            ClothingCatalog.SubType s = subTypes.get(i);
            if (ClothingCatalog.usesWarmth(s)) {
                labels[i] = context.getString(R.string.picker_subtype_with_warmth, s.name, s.warmth);
            } else if (BottomGrade.isPants(s)) {
                int grade = BottomGrade.of(s, s.defaultMaterial().id, ClothingCatalog.NORMAL);
                labels[i] = context.getString(R.string.picker_subtype_with_grade, s.name,
                        BottomGrade.shortName(grade), BottomGrade.rangeText(grade));
            } else {
                labels[i] = s.name;
            }
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(catalog.categoryName(categoryId))
                .setItems(labels, (dialog, which) -> onPicked.onPicked(subTypes.get(which)))
                .setOnCancelListener(dialog -> runIfNotNull(onCancel))
                .create());
    }

    /**
     * 색 고르기. 소재가 데님이면 데님 4색, 아니면 12색.
     * 색 이름 앞에 그 색의 ● 표시를 붙인다 (Span = 글자 일부에만 색을 입히는 방법).
     */
    public static void pickColor(Context context, ClothingCatalog catalog,
                                 ClothingCatalog.SubType subType, ClothingCatalog.Material material,
                                 OnPicked<ClothingCatalog.ColorInfo> onPicked, Runnable onCancel) {
        List<ClothingCatalog.ColorInfo> colors = catalog.colorsFor(material);
        CharSequence[] labels = new CharSequence[colors.size()];
        for (int i = 0; i < colors.size(); i++) {
            ClothingCatalog.ColorInfo c = colors.get(i);
            SpannableString label = new SpannableString("●  " + c.name);
            label.setSpan(new ForegroundColorSpan(Color.parseColor(c.hex)), 0, 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            labels[i] = label;
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.picker_color_title, subType.name))
                .setItems(labels, (dialog, which) -> onPicked.onPicked(colors.get(which)))
                .setOnCancelListener(dialog -> runIfNotNull(onCancel))
                .create());
    }

    /** 소재 고르기. "캐시미어 · 드라이클리닝"처럼 그 소재의 세탁 방법도 보여준다. */
    public static void pickMaterial(Context context, ClothingCatalog catalog,
                                    ClothingCatalog.SubType subType,
                                    OnPicked<ClothingCatalog.Material> onPicked) {
        String[] labels = new String[subType.materials.size()];
        for (int i = 0; i < labels.length; i++) {
            ClothingCatalog.Material m = subType.materials.get(i);
            labels[i] = m.name + " · " + catalog.washMethodName(m.washMethod);
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.picker_material_title, subType.name))
                .setItems(labels, (dialog, which) -> onPicked.onPicked(subType.materials.get(which)))
                .create());
    }

    /** 세탁 방법 직접 고르기 (소재로 자동 입력된 값을 바꿀 때) */
    public static void pickWashMethod(Context context, ClothingCatalog catalog,
                                      OnPicked<String> onPicked) {
        List<ClothingCatalog.WashMethod> methods = catalog.getWashMethods();
        String[] labels = new String[methods.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = methods.get(i).name;
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.picker_wash_title)
                .setItems(labels, (dialog, which) -> onPicked.onPicked(methods.get(which).id))
                .create());
    }

    /**
     * 두께 고르기: 얇음 / 보통 / 두꺼움 (상체: 기모·두꺼운 소재, 하의: 기모·코듀로이·두꺼운 울).
     * 고른 값은 −1 / 0 / +1 로 돌려준다. 상체 옷은 보온 지수 ±1, 바지는 등급이 바뀐다.
     */
    public static void pickThickness(Context context, ClothingCatalog.SubType subType,
                                     OnPicked<Integer> onPicked, Runnable onCancel) {
        final int[] values = {ClothingCatalog.THIN, ClothingCatalog.NORMAL, ClothingCatalog.THICK};
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            labels[i] = thicknessLabel(context, subType, values[i]);
        }
        Dialogs.show(context, new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.picker_thickness_title, subType.name))
                .setItems(labels, (dialog, which) -> onPicked.onPicked(values[which]))
                .setOnCancelListener(dialog -> runIfNotNull(onCancel))
                .create());
    }

    /** "얇음", "보통", "두꺼움 (기모·두꺼운 소재)". 하의면 "두꺼움 (기모·코듀로이·두꺼운 울)" */
    public static String thicknessLabel(Context context, ClothingCatalog.SubType subType,
                                        int warmthAdj) {
        int adj = ClothingCatalog.clampWarmthAdj(warmthAdj);
        if (adj == ClothingCatalog.THIN) return context.getString(R.string.thickness_thin);
        if (adj == ClothingCatalog.THICK) {
            return context.getString(BottomGrade.isPants(subType)
                    ? R.string.thickness_thick_bottom : R.string.thickness_thick_with_hint);
        }
        return context.getString(R.string.thickness_normal);
    }

    private static void runIfNotNull(Runnable runnable) {
        if (runnable != null) {
            runnable.run();
        }
    }
}
