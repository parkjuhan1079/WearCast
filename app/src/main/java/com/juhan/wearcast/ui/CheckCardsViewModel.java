package com.juhan.wearcast.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.juhan.wearcast.data.AppSettings;
import com.juhan.wearcast.data.CareRepository;
import com.juhan.wearcast.data.CatalogLoader;
import com.juhan.wearcast.data.ClosetRepository;
import com.juhan.wearcast.data.WearRecordRepository;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.RecordWithItems;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;
import com.juhan.wearcast.domain.MorningCheck;
import com.juhan.wearcast.util.Clock;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 홈의 확인 카드 (기능 6·8번, 9단계).
 * - 다음 날 아침 "어제 뭐 입었어?"(기록 안 한 날) / "어제 비 맞았어?"(비 온 날 입은 기록)
 * - 환기 중인 옷 "냄새 빠졌어?"
 *
 * 옷장·착용 기록·냄새 기록이 바뀌면 LaundryStates가 다시 계산되고, 그때 카드도 다시 정한다.
 * 어떤 카드를 보일지는 domain의 MorningCheck가, 환기 확인은 LaundryCalculator가 정한다.
 */
public class CheckCardsViewModel extends AndroidViewModel {

    /** 화면에 보여줄 카드 묶음 */
    public static class Cards {
        public final MorningCheck.Card card;
        public final LocalDate yesterday;
        /** "냄새 빠졌어?"를 물어볼 옷 */
        public final List<ClothingItem> smellItems;

        Cards(MorningCheck.Card card, LocalDate yesterday, List<ClothingItem> smellItems) {
            this.card = card;
            this.yesterday = yesterday;
            this.smellItems = smellItems;
        }
    }

    private final AppSettings settings;
    private final WearRecordRepository wearRepository;
    private final CareRepository careRepository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final MutableLiveData<ClothingCatalog> catalog = new MutableLiveData<>();
    private final LaundryStates laundry;
    private final MediatorLiveData<Cards> cards = new MediatorLiveData<>();

    public CheckCardsViewModel(@NonNull Application application) {
        super(application);
        settings = new AppSettings(application);
        wearRepository = new WearRecordRepository(application);
        careRepository = new CareRepository(application);
        laundry = new LaundryStates(application, new ClosetRepository(application).observeAll(),
                catalog);
        cards.addSource(laundry, v -> recompute());
        executor.execute(() -> catalog.postValue(CatalogLoader.getCatalog(application)));
    }

    public LiveData<Cards> getCards() {
        return cards;
    }

    public LiveData<ClothingCatalog> getCatalog() {
        return catalog;
    }

    public List<ClothingItem> getCloset() {
        return laundry.getCloset();
    }

    public Map<Long, LaundryCalculator.Result> getStates() {
        return laundry.getValue();
    }

    /** 화면이 다시 보일 때 (날짜가 바뀌었을 수 있다) */
    public void refresh() {
        laundry.refresh();
        recompute();
    }

    private void recompute() {
        List<ClothingItem> closet = laundry.getCloset();
        List<RecordWithItems> records = laundry.getRecords();
        Map<Long, LaundryCalculator.Result> states = laundry.getValue();
        if (closet == null || records == null || states == null) {
            return; // 아직 다 불러오지 않았다
        }
        LocalDate today = Clock.today();
        LocalDate yesterday = today.minusDays(1);

        // 어제 착용 기록이 있는지, 그중 비 온 날(강수확률 50% 이상) 기록이 있는지
        boolean hasRecords = false;
        boolean anyRainy = false;
        for (RecordWithItems r : records) {
            if (yesterday.toString().equals(r.record.date)) {
                hasRecords = true;
                anyRainy |= r.record.rainy;
            }
        }
        MorningCheck.Card card = MorningCheck.yesterdayCard(today,
                settings.getFirstUseDate(today), hasRecords, anyRainy,
                settings.isStayHome(yesterday), settings.isCardAnswered(yesterday));

        List<ClothingItem> smell = new ArrayList<>();
        for (ClothingItem item : closet) {
            LaundryCalculator.Result r = states.get(item.id);
            if (r != null && r.askSmellCheck) {
                smell.add(item);
            }
        }
        cards.setValue(new Cards(card, yesterday, smell));
    }

    // ─────────────────────────── 어제 뭐 입었어? ───────────────────────────

    /** "외출 안 함": 어제는 기록 없음으로 두고 카드를 닫는다 */
    public void stayedHomeYesterday() {
        LocalDate yesterday = Clock.today().minusDays(1);
        settings.setStayHome(yesterday, true);
        settings.setCardAnswered(yesterday);
        recompute();
    }

    /**
     * 카드에서 고른 어제 옷을 착용 기록으로 저장하고, 함께 고른 냄새·비 기록도 남긴다.
     * 최고 체감은 어제 하루 날씨 기록에서 찾는다 (WearRecordRepository가 백그라운드에서).
     *
     * @param smellItems 냄새 밴 옷 (없으면 빈 목록)
     * @param rainItems  비 맞은 옷 (없으면 빈 목록)
     */
    public void saveYesterday(List<ClothingItem> worn, List<ClothingItem> smellItems,
                              List<ClothingItem> rainItems) {
        ClothingCatalog c = catalog.getValue();
        if (c == null || worn.isEmpty()) {
            return;
        }
        LocalDate yesterday = Clock.today().minusDays(1);
        WearRecord record = new WearRecord();
        record.date = yesterday.toString();
        // 나중에 넣는 기록은 활동 시간을 모른다 (null → "시간 미입력")
        // rainy는 아침 카드에서 비를 물어볼지 정하는 값인데, 이미 이 카드에서 물었으므로 false
        record.rainy = false;
        wearRepository.saveOutfit(record, OutfitPicker.toRecordItems(worn, c), true, null);
        if (!smellItems.isEmpty()) {
            careRepository.record(yesterday, LaundryCalculator.CARE_SMELL,
                    CareDialogs.idsOf(smellItems), null);
        }
        if (!rainItems.isEmpty()) {
            careRepository.record(yesterday, LaundryCalculator.CARE_RAIN,
                    CareDialogs.idsOf(rainItems), null);
        }
        settings.setStayHome(yesterday, false);
        settings.setCardAnswered(yesterday);
        recompute();
    }

    // ─────────────────────────── 어제 비 맞았어? ───────────────────────────

    /** 어제 입은 옷 중 비 맞음에 해당하는 옷 (아우터·하의) */
    public List<ClothingItem> rainCandidates() {
        ClothingCatalog c = catalog.getValue();
        if (c == null) {
            return new ArrayList<>();
        }
        return CareDialogs.candidates(LaundryCalculator.CARE_RAIN, laundry.getRecords(),
                Clock.today().minusDays(1), laundry.getCloset(), c, null);
    }

    /** "맞았어" → 고른 옷에 비 맞음 기록 (게이지 +20%) */
    public void saveRain(List<ClothingItem> items) {
        LocalDate yesterday = Clock.today().minusDays(1);
        careRepository.record(yesterday, LaundryCalculator.CARE_RAIN, CareDialogs.idsOf(items),
                null);
        settings.setCardAnswered(yesterday);
        recompute();
    }

    /** "안 맞았어" → 카드만 닫는다 */
    public void noRain() {
        settings.setCardAnswered(Clock.today().minusDays(1));
        recompute();
    }

    // ─────────────────────────── 냄새 빠졌어? ───────────────────────────

    /** cleared: 빠졌어(깨끗함) / 아직 남아(하루 더 환기) */
    public void answerSmell(ClothingItem item, boolean cleared) {
        careRepository.answerSmell(item.id, cleared, Clock.today());
    }

    @Override
    protected void onCleared() {
        executor.shutdown();
    }
}
