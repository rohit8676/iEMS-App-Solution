package com.example.mes;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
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
import com.example.mes.components.RoundedProgressBar;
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
    private RoundedProgressBar progressBar;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_iqc);

        initViews();
        setupListeners();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!com.example.mes.api.login.role.hasAccess(UserSession.getUserRole(this), "iqc")) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Access Denied")
                    .setMessage("You do not have permission to access IQC Rejection.")
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, which) -> finish())
                    .show();
            return;
        }
        if (etScanInput != null) {
            etScanInput.setShowSoftInputOnFocus(false);
            etScanInput.requestFocus();
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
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
        progressBar = findViewById(R.id.progressBar);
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
                    String text = s != null ? s.toString() : "";
                    if (text.contains("\n") || text.contains("\r")) {
                        if (scanRunnable != null) {
                            scanHandler.removeCallbacks(scanRunnable);
                        }
                        processScanData();
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {
                    String text = s != null ? s.toString().trim() : "";
                    text = text.replace("\n", "").replace("\r", "").trim();

                    if (scanRunnable != null) {
                        scanHandler.removeCallbacks(scanRunnable);
                    }

                    // Auto-trigger scan if text length >= 3 after 350ms (handles scanners without newline suffix)
                    if (text.length() >= 3) {
                        scanRunnable = () -> processScanData();
                        scanHandler.postDelayed(scanRunnable, 350);
                    }
                }
            });

            etScanInput.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                    processScanData();
                    return true;
                }
                return false;
            });

            etScanInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_UNSPECIFIED
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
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
        scannedIqcNo = scannedIqcNo.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(scannedIqcNo)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        Log.i("IqcApi", "📲 [BARCODE SCANNED] Processing scan input: '" + scannedIqcNo + "'");

        if (progressBar != null) {
            progressBar.show();
        }

        // Fetch item data from server table ve_iqc_items
        IqcApi.fetchIqcItemData(scannedIqcNo, new IqcApi.IqcDataCallback() {
            @Override
            public void onSuccess(List<IqcApi.IqcItem> items) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.i("IqcApi", "🎉 [IQC SUCCESS] Loaded " + items.size() + " items for screen display.");
                displayIqcItems(items);
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("IqcApi", "❌ [IQC FAILURE] " + errorMessage);
                clearIqcCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(null);
                }
                Toast.makeText(IQC.this, errorMessage, Toast.LENGTH_LONG).show();
                if (etScanInput != null) {
                    etScanInput.setText("");
                    etScanInput.requestFocus();
                }
                hideKeyboard();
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

            final int requiredCount = Math.max(1, (int) Math.ceil(item.getRejectedQty() > 0 ? item.getRejectedQty() : item.getReceivedQty()));
            final boolean[] isFormatting = {false};

            // Attach TextWatcher to Multiline Serial Area for Duplicate & Max Quantity Restriction
            if (etSerialTextArea != null) {
                final String[] lastValidText = { etSerialTextArea.getText() != null ? etSerialTextArea.getText().toString() : "" };

                etSerialTextArea.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                        if (!isFormatting[0]) {
                            lastValidText[0] = s != null ? s.toString() : "";
                        }
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (isFormatting[0]) return;

                        String currentText = s != null ? s.toString() : "";
                        String[] lines = currentText.split("\\r?\\n");
                        List<String> validSerials = new ArrayList<>();
                        Set<String> uniqueSerials = new HashSet<>();

                        // Collect serials already used in OTHER cards on the screen (Cross-Card Duplicate Validation)
                        Set<String> globalScannedSerials = new HashSet<>();
                        if (containerIqcItems != null) {
                            for (int c = 0; c < containerIqcItems.getChildCount(); c++) {
                                View otherCard = containerIqcItems.getChildAt(c);
                                if (otherCard != cardView) { // skip current card
                                    TextInputEditText otherEt = otherCard.findViewById(R.id.etSerialTextArea);
                                    if (otherEt != null && otherEt.getText() != null) {
                                        String otherRaw = otherEt.getText().toString();
                                        for (String ol : otherRaw.split("\\r?\\n")) {
                                            String ot = ol.trim();
                                            if (!ot.isEmpty()) {
                                                globalScannedSerials.add(ot.toLowerCase());
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        String duplicateFound = null;
                        boolean quantityExceeded = false;

                        for (String l : lines) {
                            String trimmed = l.trim();
                            if (!trimmed.isEmpty()) {
                                String lower = trimmed.toLowerCase();
                                if (uniqueSerials.contains(lower) || globalScannedSerials.contains(lower)) {
                                    duplicateFound = trimmed;
                                } else if (validSerials.size() >= requiredCount) {
                                    quantityExceeded = true;
                                } else {
                                    uniqueSerials.add(lower);
                                    validSerials.add(trimmed);
                                }
                            }
                        }

                        // Update header count immediately based on validSerials
                        int currentCount = validSerials.size();
                        if (tvSerialHeader != null) {
                            tvSerialHeader.setText("Scan Serial Numbers (" + currentCount + " / " + requiredCount + " scanned):");
                        }

                        // INSTANT BLOCKING: If a duplicate or excess scan is detected, instantly revert to last valid text
                        if (duplicateFound != null || quantityExceeded) {
                            isFormatting[0] = true;
                            etSerialTextArea.setText(lastValidText[0]);
                            etSerialTextArea.setSelection(lastValidText[0].length());
                            isFormatting[0] = false;

                            // Re-update header to last valid count
                            String[] oldLines = lastValidText[0].split("\\r?\\n");
                            int oldValidCount = 0;
                            for (String ol : oldLines) {
                                if (!ol.trim().isEmpty()) oldValidCount++;
                            }
                            if (tvSerialHeader != null) {
                                tvSerialHeader.setText("Scan Serial Numbers (" + oldValidCount + " / " + requiredCount + " scanned):");
                            }

                            if (duplicateFound != null) {
                                Toast.makeText(IQC.this, "Duplicate Serial: '" + duplicateFound + "' already scanned! Scan blocked.", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(IQC.this, "Cannot scan more than " + requiredCount + " serial numbers!", Toast.LENGTH_SHORT).show();
                            }
                            return;
                        }

                        // If a barcode scanner inputs multiple characters at once (count > 1),
                        // automatically append a newline so the cursor moves to the next line.
                        if (count > 1 && s != null) {
                            if (!currentText.endsWith("\n") && !currentText.endsWith("\r")) {
                                isFormatting[0] = true;
                                String updated = currentText + "\n";
                                etSerialTextArea.setText(updated);
                                etSerialTextArea.setSelection(updated.length());
                                lastValidText[0] = updated;
                                isFormatting[0] = false;
                                return;
                            }
                        }

                        // Update last valid text
                        lastValidText[0] = currentText;

                        if (tilSerialTextArea != null) {
                            tilSerialTextArea.setError(null);
                        }

                        // Check database for duplicate serials asynchronously while scanning
                        for (String serial : validSerials) {
                            IqcApi.checkSerialDuplicate(serial, (isDuplicate, existingItemCode) -> {
                                if (isDuplicate) {
                                    Toast.makeText(IQC.this, "Duplicate Serial: '" + serial + "' already exists in database (Item: " + existingItemCode + ")!", Toast.LENGTH_LONG).show();

                                    String currentRaw = etSerialTextArea.getText() != null ? etSerialTextArea.getText().toString() : "";
                                    String[] currentLines = currentRaw.split("\\r?\\n");
                                    List<String> updatedSerials = new ArrayList<>();
                                    for (String cl : currentLines) {
                                        String trimmedCl = cl.trim();
                                        if (!trimmedCl.isEmpty() && !trimmedCl.equalsIgnoreCase(serial)) {
                                            updatedSerials.add(trimmedCl);
                                        }
                                    }

                                    isFormatting[0] = true;
                                    StringBuilder sb = new StringBuilder();
                                    for (String sVal : updatedSerials) {
                                        sb.append(sVal).append("\n");
                                    }
                                    etSerialTextArea.setText(sb.toString());
                                    etSerialTextArea.setSelection(sb.length());
                                    lastValidText[0] = etSerialTextArea.getText() != null ? etSerialTextArea.getText().toString() : "";
                                    isFormatting[0] = false;

                                    if (tilSerialTextArea != null) {
                                        tilSerialTextArea.setError("Serial '" + serial + "' already saved in DB.");
                                    }
                                }
                            });
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
            }

            // Auto-scroll text area to show the latest scanned line
            if (etSerialTextArea != null) {
                etSerialTextArea.post(() -> {
                    if (etSerialTextArea.getLayout() != null) {
                        int scrollAmount = etSerialTextArea.getLayout().getLineTop(etSerialTextArea.getLineCount()) - etSerialTextArea.getHeight();
                        if (scrollAmount > 0) {
                            etSerialTextArea.scrollTo(0, scrollAmount);
                        }
                    }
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

                        if (isSerialized && tvSerialHeader != null) {
                            tvSerialHeader.setText("Scan Serial Numbers (0 / " + requiredCount + " scanned):");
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
        if (progressBar != null) {
            progressBar.show();
        }

        String username = UserSession.getUsername(this);

        // Post the Scanned IQC Rejection Data to database tables ve_iqc_rejection and ve_iqc_rejection_item
        IqcApi_postdata.postIqcRejectionData(scannedData, username, itemList, new IqcApi_postdata.PostCallback() {
            @Override
            public void onSuccess(String message) {
                if (btnSubmit != null) {
                    btnSubmit.setLoading(false);
                }
                if (progressBar != null) {
                    progressBar.hide();
                }
                Toast.makeText(IQC.this, message, Toast.LENGTH_LONG).show();
                clearInput();
            }

            @Override
            public void onFailure(String errorMessage) {
                if (btnSubmit != null) {
                    btnSubmit.setLoading(false);
                }
                if (progressBar != null) {
                    progressBar.hide();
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
