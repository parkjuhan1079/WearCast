package com.juhan.wearcast.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.tabs.TabLayoutMediator;
import com.juhan.wearcast.R;
import com.juhan.wearcast.databinding.FragmentTodayBinding;

/**
 * 오늘 탭. 안에 ViewPager2를 두고 홈(0번)과 오늘의 코디(1번)를 옆으로 넘겨 본다.
 */
public class TodayFragment extends Fragment {

    private FragmentTodayBinding binding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTodayBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // 어댑터가 "몇 번째 페이지에 어떤 Fragment를 보여줄지"를 정한다.
        binding.viewPager.setAdapter(new TodayPagerAdapter(this));

        // 위쪽 탭(홈 | 오늘의 코디)과 ViewPager2를 연결한다.
        // 탭을 누르면 페이지가 바뀌고, 옆으로 넘기면 탭 표시도 같이 바뀐다.
        new TabLayoutMediator(binding.tabLayout, binding.viewPager, (tab, position) -> {
            if (position == TodayPagerAdapter.PAGE_HOME) {
                tab.setText(R.string.page_home);
            } else {
                tab.setText(R.string.page_outfit);
            }
        }).attach();
    }

    /** 홈의 "코디 다시 보기"에서 부른다: 오늘의 코디 페이지로 넘긴다 */
    public void showOutfitPage() {
        if (binding != null) {
            binding.viewPager.setCurrentItem(TodayPagerAdapter.PAGE_OUTFIT, true);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
