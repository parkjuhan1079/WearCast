package com.juhan.wearcast.ui;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

/**
 * 오늘 탭의 ViewPager2 어댑터. 페이지 번호에 맞는 Fragment를 만들어 준다.
 */
public class TodayPagerAdapter extends FragmentStateAdapter {

    public static final int PAGE_HOME = 0;
    public static final int PAGE_OUTFIT = 1;
    private static final int PAGE_COUNT = 2;

    // 부모 Fragment(TodayFragment)를 넘기면, 페이지들은 그 안의 자식 Fragment로 관리된다.
    public TodayPagerAdapter(@NonNull Fragment parent) {
        super(parent);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        if (position == PAGE_HOME) {
            return new HomeFragment();
        }
        return new OutfitFragment();
    }

    @Override
    public int getItemCount() {
        return PAGE_COUNT;
    }
}
