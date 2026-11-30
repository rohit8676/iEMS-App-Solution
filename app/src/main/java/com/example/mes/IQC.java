package com.example.mes;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.example.mes.api.iqc.IqcApi;
import com.example.mes.api.iqc.IqcApi_postdata;
import com.example.mes.api.login.UserSession;
import com.example.mes.components.CustomButton;
import com.example.mes.components.CustomOptionPopup;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class IQC extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerIqcItems;
    private View layoutBottomActions;
    private CustomButton btnSubmit;
    private MaterialButton btnClear;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_iqc);

        initViews();
        setupListeners();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (etScanInput != null) {
            etScanInput.setShowSoftInputOnFocus(false);
            etScanInput.requestFocus();
        }
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        hideKeyboard();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btnBack);
        tilScanInput = findViewById(R.id.tilScanInput);
        etScanInput = findViewById(R.id.etScanInput);
        containerIqcItems = findViewById(R.id.containerIqcItems);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnClear = findViewById(R.id.btnClear);
    }

    private void setupAutoFocus() {
        if (etScanInput != null) {
            etScanInput.setShowSoftInputOnFocus(false);
            etScanInput.requestFocus();
            hideKeyboard();
        }
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        if (etScanInput != null) {
            etScanInput.setShowSoftInputOnFocus(false);

            etScanInput.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    hideKeyboard();
                }
            });

            etScanInput.setOnClickListener(v -> hideKeyboard());

            etScanInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanInput != null) {
                        tilScanInput.setError(null);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etScanInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    processScanData();
                    return true;
                }
                return false;
            });
        }

        if (btnSubmit != null) {
            btnSubmit.setOnClickListener(v -> submitInspection());
        }

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> clearInput());
        }
    }

    private void processScanData() {
        hideKeyboard();
        String scannedIqcNo = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";

        if (TextUtils.isEmpty(scannedIqcNo)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        // Fetch item data from server table ve_iqc_items
        IqcApi.fetchIqcItemData(scannedIqcNo, new IqcApi.IqcDataCallback() {
            @Override
            public void onSuccess(List<IqcApi.IqcItem> items) {
                displayIqcItems(items);
            }

            @Override
            public void onFailure(String errorMessage) {
                clearIqcCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(errorMessage);
                }
            }
        });
    }

    private void displayIqcItems(List<IqcApi.IqcItem> items) {
        if (containerIqcItems == null) return;

        containerIqcItems.removeAllViews();

        for (IqcApi.IqcItem item : items) {
            View cardView = LayoutInflater.from(this).inflate(R.layout.item_iqc_card, containerIqcItems, false);

            MaterialCardView cardIqcItem = cardView.findViewById(R.id.cardIqcItem);
            TextView tvSelectionBadge = cardView.findViewById(R.id.tvSelectionBadge);
            TextView tvItemCode = cardView.findViewById(R.id.tvItemCode);
            TextView tvItemName = cardView.findViewById(R.id.tvItemName);
            TextView tvItemCategory = cardView.findViewById(R.id.tvItemCategory);
            TextView tvRejectionStatus = cardView.findViewById(R.id.tvRejectionStatus);

            View layoutSerialInputs = cardView.findViewById(R.id.layoutSerialInputs);
            TextView tvSerialHeader = cardView.findViewById(R.id.tvSerialHeader);
            TextInputLayout tilSerialTextArea = cardView.findViewById(R.id.tilSerialTextArea);
            TextInputEditText etSerialTextArea = cardView.findViewById(R.id.etSerialTextArea);

            if (tvItemCode != null) {
                tvItemCode.setText(item.getItemCode());
            }

            if (tvItemName != null) {
                tvItemName.setText(item.getItemName());
            }

            if (tvItemCategory != null) {
                tvItemCategory.setText(item.getItemCategory() + " | UOM: " + item.getUom());
            }

            if (tvRejectionStatus != null) {
                String formattedQty = (item.getRejectedQty() % 1 == 0)
                        ? String.valueOf((int) item.getRejectedQty())
                        : String.valueOf(item.getRejectedQty());

                String msg = item.getRejectionMessage();
                String statusText = "Rejected Qty: " + formattedQty + " " + item.getUom();

                if (msg != null && !msg.trim().isEmpty() && !msg.startsWith("Rejected Qty:") && !msg.equalsIgnoreCase("No Rejection Data")) {
                    statusText += " (" + msg.trim() + ")";
                }

                tvRejectionStatus.setText(statusText);
                tvRejectionStatus.setTextColor(ContextCompat.getColor(this, R.color.error));
            }

            cardView.setTag(item);

            final int requiredCount = Math.max(1, (int) Math.ceil(item.getRejectedQty()));
            final boolean[] isFormatting = {false};

            // Attach TextWatcher to Multiline Serial Area for Duplicate & Max Quantity Restriction
            if (etSerialTextArea != null) {
                etSerialTextArea.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (isFormatting[0]) return;

                        String raw = s != null ? s.toString() : "";
                        String[] lines = raw.split("\\r?\\n");

                        List<String> validSerials = new ArrayList<>();
                        Set<String> uniqueSerials = new HashSet<>();
                        String duplicateFound = null;
                        boolean quantityExceeded = false;

                        for (String l : lines) {
                            String trimmed = l.trim();
                            if (!trimmed.isEmpty()) {
                                String lower = trimmed.toLowerCase();
                                if (uniqueSerials.contains(lower)) {
                                    duplicateFound = trimmed;
                                } else if (validSerials.size() >= requiredCount) {
                                    quantityExceeded = true;
                                } else {
                                    uniqueSerials.add(lower);
                                    validSerials.add(trimmed);
                                }
                            }
                        }

                        // If a duplicate or excess scan is detected, rewrite clean text area
                        if (duplicateFound != null || quantityExceeded) {
                            isFormatting[0] = true;

                            StringBuilder sb = new StringBuilder();
                            for (String serial : validSerials) {
                                sb.append(serial).append("\n");
                            }

                            etSerialTextArea.setText(sb.toString());
                            etSerialTextArea.setSelection(sb.length());
                            isFormatting[0] = false;

                            if (duplicateFound != null) {
                                Toast.makeText(IQC.this, "Duplicate Serial: '" + duplicateFound + "' already scanned!", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(IQC.this, "Cannot scan more than " + requiredCount + " serial numbers!", Toast.LENGTH_SHORT).show();
                            }
                        }

                        int currentCount = validSerials.size();

                        if (tvSerialHeader != null) {
                            tvSerialHeader.setText("Scan Serial Numbers (" + currentCount + " / " + requiredCount + " scanned):");
                        }

                        if (tilSerialTextArea != null) {
                            tilSerialTextArea.setError(null);
                        }

                        // Auto-scroll text area to show the latest scanned line
                        etSerialTextArea.post(() -> {
                            if (etSerialTextArea.getLayout() != null) {
                                int scrollAmount = etSerialTextArea.getLayout().getLineTop(etSerialTextArea.getLineCount()) - etSerialTextArea.getHeight();
                                if (scrollAmount > 0) {
                                    etSerialTextArea.scrollTo(0, scrollAmount);
                                }
                            }
                        });
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
            }

            // Handle Card Selection via Popup
            cardIqcItem.setOnClickListener(v -> new CustomOptionPopup(IQC.this)
                    .setTitle(getString(R.string.select_serialization_type))
                    .addOption(R.drawable.ic_person, getString(R.string.serialized))
                    .addOption(R.drawable.ic_person, getString(R.string.non_serialized))
                    .setOnOptionSelectedListener((index, optionItem) -> {
                        boolean isSerialized = (index == 0);
                        item.setSelected(true);
                        item.setSerialized(isSerialized);

                        cardIqcItem.setStrokeColor(ContextCompat.getColor(IQC.this, R.color.primary));
                        cardIqcItem.setStrokeWidth(dpToPx(2));

                        if (tvSelectionBadge != null) {
                            tvSelectionBadge.setText(isSerialized ? R.string.serialized : R.string.non_serialized);
                            tvSelectionBadge.setTextColor(ContextCompat.getColor(IQC.this, R.color.primary));
                        }

                        if (layoutSerialInputs != null) {
                            layoutSerialInputs.setVisibility(isSerialized ? View.VISIBLE : View.GONE);
                        }

                        if (isSerialized && etSerialTextArea != null) {
                            etSerialTextArea.requestFocus();
                            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(etSerialTextArea, 0);
                            }
                        }
                    })
                    .show());

            containerIqcItems.addView(cardView);
        }

        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.VISIBLE);
        }
    }

    private void clearIqcCards() {
        if (containerIqcItems != null) {
            containerIqcItems.removeAllViews();
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
    }

    private void submitInspection() {
        hideKeyboard();
        String scannedData = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";

        if (TextUtils.isEmpty(scannedData)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        if (containerIqcItems == null || containerIqcItems.getChildCount() == 0) {
            Toast.makeText(this, "No IQC items available to submit.", Toast.LENGTH_SHORT).show();
            return;
        }

        List<IqcApi.IqcItem> itemList = new ArrayList<>();

        // Validate that ALL scanned items MUST be selected as Serialized or Non-Serialized
        for (int i = 0; i < containerIqcItems.getChildCount(); i++) {
            View cardView = containerIqcItems.getChildAt(i);
            IqcApi.IqcItem item = (IqcApi.IqcItem) cardView.getTag();
            MaterialCardView cardIqcItem = cardView.findViewById(R.id.cardIqcItem);
            TextInputLayout tilSerialTextArea = cardView.findViewById(R.id.tilSerialTextArea);
            TextInputEditText etSerialTextArea = cardView.findViewById(R.id.etSerialTextArea);

            if (item == null) continue;

            if (!item.isSelected()) {
                if (cardIqcItem != null) {
                    cardIqcItem.setStrokeColor(ContextCompat.getColor(this, R.color.error));
                    cardIqcItem.setStrokeWidth(dpToPx(2));
                }
                Toast.makeText(this, "Item [" + item.getItemCode() + "] must be selected as Serialized or Non-Serialized before submitting.", Toast.LENGTH_LONG).show();
                return; // Restrict submission!
            }

            // If marked as Serialized, validate serial numbers in text area
            if (item.isSerialized()) {
                int requiredCount = Math.max(1, (int) Math.ceil(item.getRejectedQty()));

                String raw = etSerialTextArea != null && etSerialTextArea.getText() != null ? etSerialTextArea.getText().toString() : "";
                String[] lines = raw.split("\\r?\\n");
                List<String> validSerials = new ArrayList<>();
                for (String l : lines) {
                    if (!l.trim().isEmpty()) {
                        validSerials.add(l.trim());
                    }
                }

                int enteredCount = validSerials.size();

                if (enteredCount < requiredCount) {
                    Toast.makeText(this, "Item " + item.getItemCode() + ": Required " + requiredCount + " serial numbers, but scanned " + enteredCount + ". Please scan all " + requiredCount + " serials.", Toast.LENGTH_LONG).show();
                    if (tilSerialTextArea != null) {
                        tilSerialTextArea.setError("Requires " + requiredCount + " serial numbers. Currently: " + enteredCount);
                    }
                    if (etSerialTextArea != null) {
                        etSerialTextArea.requestFocus();
                    }
                    return; // Restrict submission!
                }

                if (enteredCount > requiredCount) {
                    Toast.makeText(this, "Item " + item.getItemCode() + ": Exceeded required quantity (" + requiredCount + "). Please remove extra serial numbers.", Toast.LENGTH_LONG).show();
                    if (tilSerialTextArea != null) {
                        tilSerialTextArea.setError("Exceeded required quantity of " + requiredCount);
                    }
                    if (etSerialTextArea != null) {
                        etSerialTextArea.requestFocus();
                    }
                    return; // Restrict submission!
                }

                // Save valid serial numbers into item model
                item.setSerialNumbers(validSerials);
            }

            itemList.add(item);
        }

        // Show loading state
        if (btnSubmit != null) {
            btnSubmit.setLoading(true);
        }

        String username = UserSession.getUsername(this);

        // Post the Scanned IQC Rejection Data to database tables ve_iqc_rejection and ve_iqc_rejection_item
        IqcApi_postdata.postIqcRejectionData(scannedData, username, itemList, new IqcApi_postdata.PostCallback() {
            @Override
            public void onSuccess(String message) {
                if (btnSubmit != null) {
                    btnSubmit.setLoading(false);
                }
                Toast.makeText(IQC.this, message, Toast.LENGTH_LONG).show();
                clearInput();
            }

            @Override
            public void onFailure(String errorMessage) {
                if (btnSubmit != null) {
                    btnSubmit.setLoading(false);
                }
                Toast.makeText(IQC.this, "Failed to submit: " + errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void clearInput() {
        if (etScanInput != null) {
            etScanInput.setText("");
            etScanInput.requestFocus();
        }
        if (tilScanInput != null) {
            tilScanInput.setError(null);
        }
        clearIqcCards();
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}