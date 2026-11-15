package com.juhan.wearcast.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

/**
 * 다이얼로그를 띄울 때 쓰는 도우미 (11단계).
 *
 * 화면을 돌리면 Activity가 없어졌다가 새로 만들어진다. 이때 열려 있던 AlertDialog·TimePickerDialog를
 * 닫지 않으면 "Activity has leaked window" 오류(window leak)가 난다.
 * show(context, dialog)로 띄우면, 그 다이얼로그를 띄운 Activity가 없어질 때(ON_DESTROY) 자동으로 닫는다.
 * (회전하면 다이얼로그는 닫히고, 필요하면 버튼을 다시 눌러 열면 된다)
 */
public final class Dialogs {

    private Dialogs() {
    }

    /** 다이얼로그를 띄우고, Activity가 없어질 때 자동으로 닫히게 등록한다. */
    public static <T extends Dialog> T show(Context context, T dialog) {
        dialog.show();
        LifecycleOwner owner = findOwner(context);
        if (owner == null) {
            return dialog;
        }
        // LifecycleObserver: Activity의 생명주기(생성·시작·종료…)가 바뀔 때마다 불리는 콜백
        DefaultLifecycleObserver observer = new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner source) {
                if (dialog.isShowing()) {
                    dialog.dismiss(); // dismiss는 취소(cancel)와 달리 "취소하면 화면 닫기" 같은 콜백을 부르지 않는다
                }
            }
        };
        Lifecycle lifecycle = owner.getLifecycle();
        lifecycle.addObserver(observer);
        // 사용자가 다이얼로그를 직접 닫으면 더 지켜볼 필요가 없으므로 관찰을 멈춘다.
        // (setOnDismissListener는 다른 곳에서 쓰지 않으므로 여기서 써도 된다)
        dialog.setOnDismissListener(d -> lifecycle.removeObserver(observer));
        return dialog;
    }

    /** context에서 Activity(LifecycleOwner)를 찾는다. Fragment의 requireContext()도 Activity다. */
    private static LifecycleOwner findOwner(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof LifecycleOwner) {
                return (LifecycleOwner) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
