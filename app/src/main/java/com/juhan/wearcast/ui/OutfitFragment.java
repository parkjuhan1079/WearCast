package com.juhan.wearcast.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.juhan.wearcast.databinding.FragmentOutfitBinding;

/**
 * 오늘 탭 2페이지: 오늘의 코디 (활동 시간 입력, 추천 결과).
 * 1단계에서는 제목만 보여주는 빈 화면이다.
 */
public class OutfitFragment extends Fragment {

    // ViewBinding: XML의 뷰를 findViewById 없이 binding.titleText 처럼 바로 쓸 수 있다.
    private FragmentOutfitBinding binding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentOutfitBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Fragment보다 화면(View)이 먼저 사라지므로, 사라진 화면을 붙잡고 있지 않게 비운다.
        binding = null;
    }
}
