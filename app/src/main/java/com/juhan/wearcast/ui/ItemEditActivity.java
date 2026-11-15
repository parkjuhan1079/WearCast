package com.juhan.wearcast.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.juhan.wearcast.R;
import com.juhan.wearcast.data.db.ClothingItem;
import com.juhan.wearcast.data.db.WearRecord;
import com.juhan.wearcast.databinding.ActivityItemEditBinding;
import com.juhan.wearcast.domain.BottomGrade;
import com.juhan.wearcast.domain.ClothingCatalog;
import com.juhan.wearcast.domain.LaundryCalculator;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * 옷 상세 / 등록 / 수정 화면 (기능 4·7번).
 * - EXTRA_ITEM_ID 없이 열면: 새 옷 등록. 대분류 → 세부 종류 → 색 창이 차례로 뜬다
 *   (첫 실행 세팅의 "다른 옷 추가"와 같은 순서·같은 창).
 * - EXTRA_ITEM_ID로 열면: 그 옷의 상세(정보·게이지·관리법·착용 기록). "수정"을 누르면 입력 화면.
 */
public class ItemEditActivity extends AppCompatActivity {

    public static final String EXTRA_ITEM_ID = "item_id";

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    private ActivityItemEditBinding binding;
    private ItemEditViewModel viewModel;
    private ClothingCatalog catalog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityItemEditBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        viewModel = new ViewModelProvider(this).get(ItemEditViewModel.class);
        viewModel.start(getIntent().getLongExtra(EXTRA_ITEM_ID, 0));

        binding.toolbar.setNavigationOnClickListener(v -> goBack());
        // 휴대폰의 뒤로 가기도 goBack()으로: 수정 중이면 상세로 돌아간다.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goBack();
            }
        });

        setUpDetailButtons();
        setUpFormButtons();

        // 세부 종류 표를 다 읽어야 이름을 보여줄 수 있으므로, 표가 온 뒤에 나머지를 관찰한다.
        viewModel.getCatalog().observe(this, loaded -> {
            if (loaded == null || catalog != null) {
                return;
            }
            catalog = loaded;
            viewModel.getItem().observe(this, this::onItemChanged);
            viewModel.getEditing().observe(this, editing -> render());
            viewModel.getWearRecords().observe(this, this::showWearRecords);
            // 게이지가 다시 계산되면(미리 세탁함·게이지 조정 등) 상세를 다시 그린다
            viewModel.getLaundry().observe(this, states -> render());
            render();
            if (viewModel.isNew() && !viewModel.pickersShown) {
                viewModel.pickersShown = true;
                startNewItemPickers();
            }
        });
        viewModel.getFinished().observe(this, done -> {
            if (Boolean.TRUE.equals(done)) {
                finish();
            }
        });
    }

    /** DB의 옷이 바뀌면(수정 저장 직후 등) 상세를 다시 그린다. 지워졌으면 화면을 닫는다. */
    private void onItemChanged(ClothingItem item) {
        if (!viewModel.isNew() && item == null) {
            finish();
            return;
        }
        render();
    }

    /**
     * 뒤로 가기 (툴바 화살표·휴대폰 뒤로 가기·취소 버튼).
     * 11단계: 저장하지 않은 입력이 있으면 바로 버리지 않고 "저장하지 않고 나갈까요?"를 먼저 묻는다.
     */
    private void goBack() {
        if (viewModel.hasUnsavedChanges()) {
            Dialogs.show(this, new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.item_discard_title)
                    .setMessage(R.string.item_discard_message)
                    .setNegativeButton(R.string.item_discard_keep, null)
                    .setPositiveButton(R.string.item_discard_confirm, (d, w) -> discard())
                    .create());
        } else {
            discard();
        }
    }

    /** 입력을 버린다: 수정 중이면 상세로, 새 옷 등록이나 상세 화면이면 화면을 닫는다. */
    private void discard() {
        if (!viewModel.isNew() && Boolean.TRUE.equals(viewModel.getEditing().getValue())) {
            viewModel.cancelEditing(); // 저장하지 않고 상세로
        } else {
            finish();
        }
    }

    /** 지금 상태에 맞게 상세 또는 입력 화면을 보여준다. */
    private void render() {
        if (catalog == null) {
            return;
        }
        boolean editing = Boolean.TRUE.equals(viewModel.getEditing().getValue());
        binding.detailLayout.setVisibility(editing ? View.GONE : View.VISIBLE);
        binding.formLayout.setVisibility(editing ? View.VISIBLE : View.GONE);
        if (viewModel.isNew()) {
            binding.toolbar.setTitle(R.string.item_title_new);
        } else {
            binding.toolbar.setTitle(editing ? R.string.item_title_edit : R.string.item_title_detail);
        }
        if (editing) {
            showForm();
        } else {
            ClothingItem item = viewModel.getItem().getValue();
            if (item != null) {
                showDetail(item);
            }
        }
    }

    // ═════════════════════════════ 상세 ═════════════════════════════

    private void setUpDetailButtons() {
        binding.editButton.setOnClickListener(v -> {
            ClothingItem item = viewModel.getItem().getValue();
            if (item != null) {
                viewModel.startEditing(item);
                binding.memoEdit.setText(viewModel.memo);
            }
        });
        binding.deleteButton.setOnClickListener(v -> {
            ClothingItem item = viewModel.getItem().getValue();
            if (item == null) {
                return;
            }
            Dialogs.show(this, new MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.closet_delete_title,
                            catalog.displayName(item.subType, item.color, item.warmthAdj)))
                    .setMessage(R.string.closet_delete_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete, (d, w) -> viewModel.delete())
                    .create());
        });

        // 세탁 게이지 손으로 고치기 (기능 8번)
        binding.washedButton.setOnClickListener(v -> {
            viewModel.markWashed();
            Toast.makeText(this, R.string.item_washed_toast, Toast.LENGTH_SHORT).show();
        });
        binding.stillOkButton.setOnClickListener(v -> {
            viewModel.markStillOk();
            Toast.makeText(this, R.string.item_still_ok_toast, Toast.LENGTH_SHORT).show();
        });
        binding.adjustGaugeButton.setOnClickListener(v -> showGaugeDialog());

        // 9단계: 냄새·비·땀·얼룩 기록 (이 옷 + 오늘 입은 옷이 체크된 창)
        CareDialogs.bindButtons(binding.careButtons, this::recordCare);
        // 9단계: 환기 중인 옷 "냄새 빠졌어?"
        binding.smellGoneButton.setOnClickListener(v -> {
            viewModel.answerSmell(true);
            Toast.makeText(this, R.string.card_smell_gone_toast, Toast.LENGTH_SHORT).show();
        });
        binding.smellStillButton.setOnClickListener(v -> {
            viewModel.answerSmell(false);
            Toast.makeText(this, R.string.card_smell_still_toast, Toast.LENGTH_SHORT).show();
        });
    }

    private void recordCare(String type) {
        if (catalog == null) {
            return;
        }
        CareDialogs.pick(this, catalog, type, viewModel.careCandidates(type), picked -> {
            viewModel.recordCare(type, picked);
            Toast.makeText(this, R.string.care_saved, Toast.LENGTH_SHORT).show();
            CareDialogs.showGuide(this, catalog, type, picked);
        });
    }

    /** 게이지 조정: 슬라이더로 0~100%를 골라 저장한다. */
    private void showGaugeDialog() {
        Slider slider = new Slider(this);
        slider.setValueFrom(0);
        slider.setValueTo(100);
        slider.setStepSize(5);
        // 지금 게이지를 5% 단위로 맞춰서 처음 위치로 (stepSize와 안 맞으면 Slider가 오류를 낸다)
        int now = ClothingStatus.gaugePercent(viewModel.laundryResult());
        slider.setValue(Math.round(now / 5f) * 5);
        slider.setLabelFormatter(value -> Math.round(value) + "%");

        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(slider);

        Dialogs.show(this, new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.item_adjust_gauge)
                .setMessage(R.string.item_adjust_gauge_message)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.item_adjust_save,
                        (d, w) -> viewModel.setGauge(Math.round(slider.getValue())))
                .create());
    }

    private void showDetail(ClothingItem item) {
        ClothingCatalog.SubType subType = catalog.subType(item.subType);
        ClothingCatalog.Material material = catalog.material(item.subType, item.material);
        ClothingCatalog.ColorInfo color = catalog.color(item.color);

        binding.detailName.setText(catalog.displayName(item.subType, item.color, item.warmthAdj));
        binding.detailCategory.setText(catalog.categoryName(item.category));
        binding.detailSwatch.setBackground(OnboardingClosetAdapter.makeSwatch(this, color));

        // 세탁 게이지 (착용 기록으로 계산한 값 + 보정값)
        if (ClothingStatus.isManaged(item)) {
            LaundryCalculator.Result r = viewModel.laundryResult();
            int gauge = ClothingStatus.gaugePercent(r);
            binding.detailGauge.setVisibility(View.VISIBLE);
            binding.detailGauge.setProgress(gauge);
            binding.detailGauge.setIndicatorColor(ClothingStatus.gaugeColor(this, r));
            String text = getString(R.string.item_gauge_text, gauge,
                    getString(ClothingStatus.labelRes(r)), item.wearLimit);
            if (r != null && r.readyDate != null) {
                // 세탁 중: "11월 10일 (화)에 깨끗해져요"
                text += "\n" + getString(R.string.item_ready_date,
                        r.readyDate.format(DATE_FORMAT));
            }
            if (r != null && r.status == LaundryCalculator.Status.AIRING) {
                text += "\n" + getString(R.string.care_airing_guide); // 환기 방법
            }
            binding.detailGaugeText.setText(text);
            binding.gaugeButtons.setVisibility(View.VISIBLE);
            binding.careCard.setVisibility(View.VISIBLE);
            binding.smellCheckRow.setVisibility(r != null && r.askSmellCheck
                    ? View.VISIBLE : View.GONE);
        } else {
            binding.detailGauge.setVisibility(View.GONE);
            binding.detailGaugeText.setText(R.string.item_gauge_not_managed);
            binding.gaugeButtons.setVisibility(View.GONE);
            binding.careCard.setVisibility(View.GONE); // 신발·액세서리는 냄새·오염 관리 안 함
            binding.smellCheckRow.setVisibility(View.GONE);
        }

        // 정보: "이름표  값" 한 줄씩
        StringBuilder info = new StringBuilder();
        appendLine(info, R.string.item_field_subtype, subType != null ? subType.name : item.subType);
        appendLine(info, R.string.item_field_color, color != null ? color.name : item.color);
        appendLine(info, R.string.item_field_material, material != null ? material.name : item.material);
        if (subType != null && ClothingCatalog.usesThickness(subType)) {
            appendLine(info, R.string.item_field_thickness,
                    ClothingPickers.thicknessLabel(this, subType, item.warmthAdj));
        }
        if (subType != null && ClothingCatalog.usesWarmth(subType)) {
            appendLine(info, R.string.item_field_warmth,
                    String.valueOf(ClothingCatalog.warmth(subType, item.warmthAdj)));
        } else if (subType != null && BottomGrade.isPants(subType)) {
            // 바지는 보온 지수 대신 등급과 적정 체감 범위 (종류·소재·두께로 계산)
            int grade = BottomGrade.of(subType, item.material, item.warmthAdj);
            appendLine(info, R.string.item_field_grade, BottomGrade.name(grade));
            appendLine(info, R.string.item_field_range, BottomGrade.rangeText(grade));
        }
        if (subType != null && (ClothingCatalog.usesThickness(subType) || subType.underOnly)) {
            appendLine(info, R.string.item_field_traits, traitsText(subType));
        }
        if (item.memo != null) {
            appendLine(info, R.string.item_field_memo, item.memo);
        }
        binding.detailInfo.setText(info);

        // 관리법: 세탁 방법(+ 소재별 설명), 보관법
        StringBuilder care = new StringBuilder();
        if (ClothingStatus.isManaged(item)) {
            appendLine(care, R.string.item_care_wash, ClothingStatus.washText(catalog, item));
            // 건조 기간: 세탁기 1일 / 울·손세탁·패딩 2일 / 드라이는 찾아올 때까지 (습도 80% 이상 +1일)
            appendLine(care, R.string.item_care_dry, dryText(item));
        }
        if (subType != null) {
            appendLine(care, R.string.item_care_storage, subType.storageFor(material));
        }
        binding.detailCare.setText(care);
    }

    /** "세탁 후 1일이면 말라요 (습도 80% 이상이면 +1일)" / 드라이는 "찾아오면 바로 입을 수 있어요" */
    private String dryText(ClothingItem item) {
        if (LaundryCalculator.WASH_DRY.equals(item.washMethod)) {
            return getString(R.string.item_care_dry_cleaning);
        }
        int days = LaundryCalculator.dryingDays(LaundryStates.toItem(item, catalog), null);
        return getString(R.string.item_care_dry_days, days);
    }

    private void appendLine(StringBuilder sb, int labelRes, String value) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(getString(labelRes)).append("   ").append(value);
    }

    /**
     * 착용 기록: "• 11월 8일 (일)" 한 줄씩, 최근 날짜가 위로. 없으면 안내 문구.
     * 9단계: 줄을 누르면 그 기록을 고치거나 지울 수 있다 (게이지는 자동으로 다시 계산).
     */
    private void showWearRecords(List<WearRecord> records) {
        binding.detailWearList.removeAllViews();
        if (records == null || records.isEmpty()) {
            binding.detailWear.setText(R.string.item_wear_empty);
            return;
        }
        binding.detailWear.setText(getString(R.string.item_wear_tap_hint, records.size()));
        // 누르면 물결 효과가 나는 테마 배경 (?attr/selectableItemBackground)
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        int pad = Math.round(8 * getResources().getDisplayMetrics().density);
        for (int i = records.size() - 1; i >= 0; i--) {
            WearRecord record = records.get(i);
            TextView row = new TextView(this);
            String text = "• " + formatDate(record.date);
            if (record.seq > 1) {
                text += " (" + record.seq + ")"; // 하루 두 번째 코디부터 순번 표시
            }
            row.setText(text);
            row.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            row.setPadding(0, pad, 0, pad);
            row.setBackgroundResource(ripple.resourceId);
            row.setOnClickListener(v -> showRecordMenu(record));
            binding.detailWearList.addView(row);
        }
    }

    /** 착용 기록 하나: 수정 / 삭제 */
    private void showRecordMenu(WearRecord record) {
        String[] options = {getString(R.string.outfit_record_edit), getString(R.string.delete)};
        Dialogs.show(this, new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.record_menu_title, formatDate(record.date)))
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        editRecord(record);
                    } else {
                        confirmDeleteRecord(record);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create());
    }

    private void editRecord(WearRecord record) {
        if (catalog == null) {
            return;
        }
        OutfitPicker.show(this, R.string.record_edit_title, catalog, viewModel.getCloset(),
                viewModel.getLaundry().getValue(), viewModel.itemIdsOfRecord(record.id),
                picked -> {
                    viewModel.editRecord(record.id, picked);
                    Toast.makeText(this, R.string.record_saved, Toast.LENGTH_SHORT).show();
                });
    }

    private void confirmDeleteRecord(WearRecord record) {
        Dialogs.show(this, new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.outfit_record_delete_title)
                .setMessage(R.string.outfit_record_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    viewModel.deleteRecord(record.id);
                    Toast.makeText(this, R.string.record_deleted, Toast.LENGTH_SHORT).show();
                })
                .create());
    }

    private static String formatDate(String isoDate) {
        try {
            return LocalDate.parse(isoDate).format(DATE_FORMAT);
        } catch (DateTimeParseException e) {
            return isoDate;
        }
    }

    // ═════════════════════════════ 등록·수정 입력 ═════════════════════════════

    /**
     * 새 옷 등록: 대분류 → 세부 종류 → 색 순서로 창을 띄운다 (첫 실행 세팅의 "다른 옷 추가"와 같다).
     * 대분류나 세부 종류에서 취소하면 등록할 옷이 없으므로 화면을 닫는다.
     */
    private void startNewItemPickers() {
        ClothingPickers.pickCategory(this, catalog, categoryId -> {
            viewModel.setCategory(categoryId);
            ClothingPickers.pickSubType(this, catalog, categoryId, subType -> {
                viewModel.setSubType(catalog, subType);
                showForm();
                // 하의 발열 내의처럼 기본 색이 있는 옷은 색이 이미 들어가 있으므로 창을 띄우지 않는다
                // (색 칸을 눌러 바꿀 수는 있다).
                if (viewModel.colorId != null) {
                    return;
                }
                // 색을 고르면 이어서 두께 (신발·액세서리는 두께 없음)
                pickColor(() -> {
                    if (ClothingCatalog.usesThickness(subType)) {
                        ClothingPickers.pickThickness(this, subType, adj -> {
                            viewModel.setThickness(adj);
                            showForm();
                        }, null);
                    }
                });
            }, this::finish);
        }, this::finish);
    }

    private void setUpFormButtons() {
        binding.categoryButton.setOnClickListener(v ->
                ClothingPickers.pickCategory(this, catalog, categoryId -> {
                    viewModel.setCategory(categoryId);
                    showForm();
                    // 대분류가 바뀌면 세부 종류도 바로 고르게 한다.
                    if (viewModel.subTypeId == null) {
                        pickSubType();
                    }
                }, null));
        binding.subTypeButton.setOnClickListener(v -> pickSubType());
        binding.colorButton.setOnClickListener(v -> pickColor());
        binding.materialButton.setOnClickListener(v -> {
            ClothingCatalog.SubType subType = currentSubType();
            if (subType == null) {
                return;
            }
            ClothingPickers.pickMaterial(this, catalog, subType, material -> {
                viewModel.setMaterial(catalog, material);
                showForm();
            });
        });
        binding.washButton.setOnClickListener(v ->
                ClothingPickers.pickWashMethod(this, catalog, method -> {
                    viewModel.setWashMethod(catalog, method);
                    showForm();
                }));

        binding.thicknessButton.setOnClickListener(v -> {
            ClothingCatalog.SubType subType = currentSubType();
            if (subType == null) {
                return;
            }
            ClothingPickers.pickThickness(this, subType, adj -> {
                viewModel.setThickness(adj);
                showForm();
            }, null);
        });
        binding.countMinus.setOnClickListener(v -> {
            viewModel.changeCount(-1);
            showForm();
        });
        binding.countPlus.setOnClickListener(v -> {
            viewModel.changeCount(+1);
            showForm();
        });

        // TextWatcher: 글자를 칠 때마다 불린다 → 메모를 ViewModel에 바로 저장 (화면 회전 대비)
        binding.memoEdit.setText(viewModel.memo);
        binding.memoEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                viewModel.memo = s.toString();
            }
        });

        binding.saveButton.setOnClickListener(v -> {
            binding.saveButton.setEnabled(false); // 두 번 눌러 두 번 저장되지 않게
            viewModel.save();
        });
        binding.cancelButton.setOnClickListener(v -> goBack());
    }

    private ClothingCatalog.SubType currentSubType() {
        return viewModel.subTypeId != null ? catalog.subType(viewModel.subTypeId) : null;
    }

    private void pickSubType() {
        if (viewModel.categoryId == null) {
            return;
        }
        ClothingPickers.pickSubType(this, catalog, viewModel.categoryId, subType -> {
            viewModel.setSubType(catalog, subType);
            showForm();
        }, null);
    }

    private void pickColor() {
        pickColor(null);
    }

    /** 색 고르기. then이 있으면 색을 고른 뒤에 이어서 실행한다 (새 옷 등록의 두께 고르기). */
    private void pickColor(Runnable then) {
        ClothingCatalog.SubType subType = currentSubType();
        if (subType == null) {
            return;
        }
        ClothingCatalog.Material material = subType.material(viewModel.materialId);
        ClothingPickers.pickColor(this, catalog, subType, material, color -> {
            viewModel.colorId = color.id;
            showForm();
            if (then != null) {
                then.run();
            }
        }, null);
    }

    /** 입력 칸들을 ViewModel의 값(draft)으로 채운다. 값을 바꿀 때마다 다시 부른다. */
    private void showForm() {
        if (catalog == null) {
            return;
        }
        ClothingCatalog.SubType subType = currentSubType();
        ClothingCatalog.Material material = subType != null ? subType.material(viewModel.materialId) : null;
        String notChosen = getString(R.string.item_not_chosen);

        binding.categoryButton.setText(viewModel.categoryId != null
                ? catalog.categoryName(viewModel.categoryId) : notChosen);
        binding.subTypeButton.setText(subType != null ? subType.name : notChosen);
        binding.subTypeButton.setEnabled(viewModel.categoryId != null);

        ClothingCatalog.ColorInfo color = catalog.color(viewModel.colorId);
        if (color != null) {
            // 색 이름 앞에 그 색의 ● 표시
            SpannableString label = new SpannableString("●  " + color.name);
            label.setSpan(new ForegroundColorSpan(Color.parseColor(color.hex)), 0, 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            binding.colorButton.setText(label);
        } else {
            binding.colorButton.setText(notChosen);
        }
        binding.colorButton.setEnabled(subType != null);

        binding.materialButton.setText(material != null ? material.name : notChosen);
        binding.materialButton.setEnabled(subType != null && subType.materials.size() > 1);

        binding.washButton.setText(viewModel.washMethod != null
                ? catalog.washMethodName(viewModel.washMethod) : notChosen);
        binding.washButton.setEnabled(subType != null);
        if (material == null) {
            binding.washHint.setText("");
        } else if (viewModel.washManual) {
            binding.washHint.setText(getString(R.string.item_wash_manual,
                    catalog.washMethodName(material.washMethod)));
        } else {
            binding.washHint.setText(R.string.item_wash_auto);
        }

        // 두께: 신발·액세서리·하의 발열 내의는 숨긴다.
        // 아래 안내: 상체 옷은 "보온 지수 N", 바지는 "사계절 긴바지 · 적정 체감 6° ~ 25°"
        boolean showThickness = subType != null && ClothingCatalog.usesThickness(subType);
        binding.thicknessRow.setVisibility(showThickness ? View.VISIBLE : View.GONE);
        binding.warmthHint.setVisibility(showThickness ? View.VISIBLE : View.GONE);
        if (showThickness) {
            binding.thicknessButton.setText(
                    ClothingPickers.thicknessLabel(this, subType, viewModel.warmthAdj));
            if (BottomGrade.isPants(subType)) {
                int grade = BottomGrade.of(subType, viewModel.materialId, viewModel.warmthAdj);
                binding.warmthHint.setText(getString(R.string.item_grade_hint,
                        BottomGrade.name(grade), BottomGrade.rangeText(grade)));
            } else {
                binding.warmthHint.setText(getString(R.string.item_warmth_hint,
                        ClothingCatalog.warmth(subType, viewModel.warmthAdj)));
            }
        }

        // 수량은 새로 등록할 때만 (이미 있는 옷은 한 벌씩 따로 저장되어 있다)
        binding.countRow.setVisibility(viewModel.isNew() ? View.VISIBLE : View.GONE);
        binding.countText.setText(getString(R.string.item_count, viewModel.count));
        binding.countMinus.setEnabled(viewModel.count > 1);
        binding.countPlus.setEnabled(viewModel.count < ItemEditViewModel.MAX_COUNT);

        // 저장 버튼: 빠진 값이 있으면 안내하고 막는다.
        if (subType == null) {
            binding.formHint.setText(R.string.item_need_subtype);
        } else if (viewModel.colorId == null) {
            binding.formHint.setText(R.string.item_need_color);
        } else {
            binding.formHint.setText("");
        }
        binding.saveButton.setEnabled(viewModel.canSave());
    }


    /** 세부 종류 특성: 방풍 · 중간 레이어 가능 · 받쳐 입기 가능 · 항상 받쳐 입기 */
    private String traitsText(ClothingCatalog.SubType subType) {
        StringBuilder sb = new StringBuilder();
        if (subType.windproof) addTrait(sb, R.string.trait_windproof);
        if (subType.midLayer) addTrait(sb, R.string.trait_mid_layer);
        if (subType.underOnly) {
            addTrait(sb, R.string.trait_under_only);
        } else if (subType.underLayer) {
            addTrait(sb, R.string.trait_under_layer);
        }
        if (ClothingCatalog.LAYER_ALWAYS.equals(subType.layerUnder)) {
            addTrait(sb, R.string.trait_always_layered);
        } else if (ClothingCatalog.LAYER_WHEN_COLD.equals(subType.layerUnder)) {
            addTrait(sb, R.string.trait_layered_when_cold);
        }
        return sb.length() > 0 ? sb.toString() : getString(R.string.trait_none);
    }

    private void addTrait(StringBuilder sb, int res) {
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        sb.append(getString(res));
    }
}
