package com.juhan.wearcast.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.juhan.wearcast.util.Clock;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.model.ForecastResponse;
import com.juhan.wearcast.data.model.WeatherCondition;
import com.juhan.wearcast.databinding.ItemForecastBinding;
import com.juhan.wearcast.domain.WeatherAnalyzer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 시간별 날씨 목록(RecyclerView)의 어댑터.
 * 어댑터 = "데이터 목록"과 "화면의 칸"을 이어주는 역할.
 * RecyclerView는 화면에 보이는 만큼만 칸(ViewHolder)을 만들고, 스크롤하면 그 칸을 재활용한다.
 */
public class ForecastAdapter extends RecyclerView.Adapter<ForecastAdapter.ViewHolder> {

    /** 강수확률이 이 값 이상이면 칸을 강조한다 (50%). */
    private static final double HIGHLIGHT_POP = 0.5;

    private final List<ForecastResponse.Item> items = new ArrayList<>();
    private LocalDate today = Clock.today();

    /** 새 목록으로 바꾸고 화면을 다시 그린다. */
    public void setItems(List<ForecastResponse.Item> newItems, LocalDate today) {
        items.clear();
        items.addAll(newItems);
        this.today = today;
        notifyDataSetChanged(); // 8칸뿐이라 전체를 다시 그려도 충분하다
    }

    /** 칸 하나를 새로 만들 때 (재활용할 칸이 없을 때만) 불린다. */
    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemForecastBinding binding = ItemForecastBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    /** position번째 데이터를 칸(holder)에 채울 때 불린다. */
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position), today);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** 칸 하나가 가진 뷰들을 들고 있는 객체. */
    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemForecastBinding binding;
        // 재활용된 칸이 강조 색을 그대로 갖고 있지 않도록 원래 색을 기억해 둔다.
        private final ColorStateList normalCardColor;
        private final ColorStateList normalPopColor;

        ViewHolder(ItemForecastBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            normalCardColor = binding.card.getCardBackgroundColor();
            normalPopColor = binding.popText.getTextColors();
        }

        void bind(ForecastResponse.Item item, LocalDate today) {
            Context context = binding.getRoot().getContext();

            // UTC 초 → 한국 시간 (UTC 그대로 쓰면 9시간 어긋난다)
            LocalDateTime time = WeatherAnalyzer.toSeoulTime(item.dt);
            binding.dayText.setText(dayLabel(time.toLocalDate(), today));
            binding.hourText.setText(context.getString(R.string.forecast_hour, time.getHour()));

            WeatherCondition condition = null;
            if (item.weather != null && !item.weather.isEmpty()) {
                condition = item.weather.get(0);
            }
            binding.iconText.setText(WeatherIcons.emojiFor(condition != null ? condition.icon : null));

            // main은 ForecastActivity에서 null인 칸을 이미 걸러냈다.
            binding.tempText.setText(context.getString(R.string.forecast_temp,
                    (int) Math.round(item.main.temp)));
            binding.feelsText.setText(context.getString(R.string.forecast_feels,
                    (int) Math.round(item.main.feelsLike)));

            int popPercent = (int) Math.round(item.pop * 100);
            binding.popText.setText(context.getString(R.string.forecast_pop, popPercent));
            double wind = item.wind != null ? item.wind.speed : 0;
            binding.windText.setText(context.getString(R.string.forecast_wind, wind));

            // 강수확률 50% 이상이면 칸 배경을 파랗게, 강수확률 글자를 굵게
            if (item.pop >= HIGHLIGHT_POP) {
                binding.card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.rain_highlight));
                binding.popText.setTextColor(ContextCompat.getColor(context, R.color.rain_text));
                binding.popText.setTypeface(null, Typeface.BOLD);
            } else {
                binding.card.setCardBackgroundColor(normalCardColor);
                binding.popText.setTextColor(normalPopColor);
                binding.popText.setTypeface(null, Typeface.NORMAL);
            }
        }

        private String dayLabel(LocalDate date, LocalDate today) {
            if (date.equals(today)) return "오늘";
            if (date.equals(today.plusDays(1))) return "내일";
            if (date.equals(today.plusDays(2))) return "모레";
            return date.getMonthValue() + "/" + date.getDayOfMonth();
        }
    }
}
