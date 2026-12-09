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
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.example.mes.api.login.UserSession;
import com.example.mes.api.smt.smt_getapi;
import com.example.mes.api.smt.smt_postapi;
import com.example.mes.components.CustomButton;
import com.example.mes.components.CustomOptionPopup;
import com.example.mes.components.RoundedProgressBar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SMT_Rejection extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilSelectProcess;
    private MaterialAutoCompleteTextView actvSelectProcess;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerSmtItems;
    private View layoutBottomActions;
    private CustomButton btnSubmit;
    private MaterialButton btnClear;
    private RoundedProgressBar progressBar;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

    private boolean isScanLocked = false;
    private final android.os.Handler scanDelayHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanUnlockRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_smt);

        initViews();
        setupDropdown();
        setupListeners();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!com.example.mes.api.login.role.hasAccess(UserSession.getUserRole(this), "smt")) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Access Denied")
                    .setMessage("You do not have permission to access SMT Production.")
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
        tilSelectProcess = findViewById(R.id.tilSelectProcess);
        actvSelectProcess = findViewById(R.id.actvSelectProcess);
        tilScanInput = findViewById(R.id.tilScanInput);
        etScanInput = findViewById(R.id.etScanInput);
        containerSmtItems = findViewById(R.id.containerSmtItems);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnClear = findViewById(R.id.btnClear);
        progressBar = findViewById(R.id.progressBar);
    }

    private void setupDropdown() {
        if (actvSelectProcess != null) {
            String[] processes = new String[]{"SPI", "AOI"};
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, processes);
            actvSelectProcess.setAdapter(adapter);
            actvSelectProcess.setText("SPI", false); // Default selection
            actvSelectProcess.setDropDownHeight(dpToPx(120)); // Compact dropdown popup list height

            actvSelectProcess.setOnItemClickListener((parent, view, position, id) -> {
                clearInput();
                if (etScanInput != null) {
                    etScanInput.requestFocus();
                }
                hideKeyboard();
            });
        }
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
            btnSubmit.setOnClickListener(v -> submitSmt());
        }

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> clearInput());
        }
    }

    private void processScanData() {
        if (isScanLocked) {
            if (etScanInput != null) {
                etScanInput.setText("");
            }
            return;
        }

        hideKeyboard();
        String scannedReqNo = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";
        final String finalReqNo = scannedReqNo.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(finalReqNo)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        // Lock scanning for 5 seconds
        isScanLocked = true;
        if (etScanInput != null) {
            etScanInput.setEnabled(false);
        }

        scanUnlockRunnable = () -> {
            isScanLocked = false;
            if (etScanInput != null) {
                etScanInput.setEnabled(true);
            }
        };
        scanDelayHandler.postDelayed(scanUnlockRunnable, 5000);

        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "SPI";
        if (processName.isEmpty()) {
            processName = "SPI";
        }

        Log.i("SMT", "📲 [REQUISITION SCANNED] Processing req_no: '" + finalReqNo + "' for process: '" + processName + "'");

        if (progressBar != null) {
            progressBar.show();
        }

        smt_getapi.fetchSmtRequisitionData(finalReqNo, processName, new smt_getapi.SmtDataCallback() {
            @Override
            public void onSuccess(List<smt_getapi.SmtItem> items) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.i("SMT", "🎉 [SMT SUCCESS] Loaded " + items.size() + " items for requisition: " + finalReqNo);
                displaySmtItems(items);
                if (layoutBottomActions != null) {
                    layoutBottomActions.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("SMT", "❌ [SMT FAILURE] " + errorMessage);
                clearSmtCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(null);
                }
                Toast.makeText(SMT_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                if (etScanInput != null) {
                    etScanInput.setText("");
                    etScanInput.requestFocus();
                }
                hideKeyboard();
            }
        });
    }

    private void displaySmtItems(List<smt_getapi.SmtItem> items) {
        if (containerSmtItems == null) return;

        containerSmtItems.removeAllViews();

        for (smt_getapi.SmtItem item : items) {
            View cardView = LayoutInflater.from(this).inflate(R.layout.item_smt_card, containerSmtItems, false);
            cardView.setTag(item);

            MaterialCardView cardSmtItem = cardView.findViewById(R.id.cardSmtItem);
            TextView tvSelectionBadge = cardView.findViewById(R.id.tvSelectionBadge);
            TextView tvItemDetails = cardView.findViewById(R.id.tvItemDetails);
            TextInputLayout tilRejectionQty = cardView.findViewById(R.id.tilRejectionQty);
            TextInputEditText etRejectionQty = cardView.findViewById(R.id.etRejectionQty);

            View layoutSerialInputs = cardView.findViewById(R.id.layoutSerialInputs);
            TextView tvSerialHeader = cardView.findViewById(R.id.tvSerialHeader);
            TextInputLayout tilSerialTextArea = cardView.findViewById(R.id.tilSerialTextArea);
            TextInputEditText etSerialTextArea = cardView.findViewById(R.id.etSerialTextArea);

            if (tvItemDetails != null) {
                tvItemDetails.setText(item.getItemCode() + " - " + item.getItemName());
            }

            TextView tvItemUom = cardView.findViewById(R.id.tvItemUom);
            if (tvItemUom != null) {
                tvItemUom.setText("UOM: " + item.getUom());
            }

            if (etRejectionQty != null) {
                etRejectionQty.setText(String.valueOf((int) item.getRejectionQty()));
                etRejectionQty.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (tilRejectionQty != null) {
                            tilRejectionQty.setError(null);
                        }
                        try {
                            String valStr = s != null ? s.toString().trim() : "";
                            double qty = valStr.isEmpty() ? 0.0 : Double.parseDouble(valStr);
                            item.setRejectionQty(qty);

                            if (item.isSerialized() && tvSerialHeader != null) {
                                int maxQty = (int) qty;
                                tvSerialHeader.setText("Scan Serial Numbers (Max: " + maxQty + "):");
                            }
                        } catch (Exception ignored) {}
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
            }

            if (etSerialTextArea != null) {
                final boolean[] isFormatting = {false};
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

                        String duplicateFound = null;
                        boolean quantityExceeded = false;
                        int maxQty = (int) item.getRejectionQty();

                        for (String l : lines) {
                            String trimmed = l.trim();
                            if (!trimmed.isEmpty()) {
                                String lower = trimmed.toLowerCase();
                                if (uniqueSerials.contains(lower)) {
                                    duplicateFound = trimmed;
                                } else if (validSerials.size() >= maxQty) {
                                    quantityExceeded = true;
                                } else {
                                    uniqueSerials.add(lower);
                                    validSerials.add(trimmed);
                                }
                            }
                        }

                        if (tvSerialHeader != null) {
                            tvSerialHeader.setText("Scan Serial Numbers (" + validSerials.size() + " / " + maxQty + "):");
                        }

                        // Block duplicate or excess scan instantly
                        if (duplicateFound != null || quantityExceeded) {
                            isFormatting[0] = true;
                            etSerialTextArea.setText(lastValidText[0]);
                            etSerialTextArea.setSelection(lastValidText[0].length());
                            isFormatting[0] = false;

                            if (duplicateFound != null) {
                                Toast.makeText(SMT_Rejection.this, "Duplicate Serial: '" + duplicateFound + "' already scanned! Blocked.", Toast.LENGTH_SHORT).show();
                                if (tilSerialTextArea != null) {
                                    tilSerialTextArea.setError("Duplicate: " + duplicateFound);
                                }
                            } else {
                                Toast.makeText(SMT_Rejection.this, "Serial count cannot exceed Rejection Qty (" + maxQty + ")!", Toast.LENGTH_SHORT).show();
                                if (tilSerialTextArea != null) {
                                    tilSerialTextArea.setError("Exceeds max allowed quantity: " + maxQty);
                                }
                            }
                            return;
                        }

                        if (tilSerialTextArea != null) {
                            tilSerialTextArea.setError(null);
                        }

                        // Automatically advance cursor to next line if scanned via hardware barcode scanner (count > 1)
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

                        lastValidText[0] = currentText;
                        item.setSerialNumbers(validSerials);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
            }

            // Click to select Serialized or Non-Serialized
            cardSmtItem.setOnClickListener(v -> new CustomOptionPopup(SMT_Rejection.this)
                    .setTitle("Select Type")
                    .addOption(R.drawable.ic_person, "Serialized")
                    .addOption(R.drawable.ic_person, "Non-Serialized")
                    .setOnOptionSelectedListener((index, optionItem) -> {
                        boolean isSerialized = (index == 0);
                        item.setSelected(true);
                        item.setSerialized(isSerialized);

                        cardSmtItem.setStrokeColor(ContextCompat.getColor(SMT_Rejection.this, R.color.primary));
                        cardSmtItem.setStrokeWidth(dpToPx(2));

                        if (tvSelectionBadge != null) {
                            tvSelectionBadge.setText(isSerialized ? "Serialized" : "Non-Serialized");
                            tvSelectionBadge.setTextColor(ContextCompat.getColor(SMT_Rejection.this, R.color.primary));
                        }

                        // Input fields appear after user selects Serialized or Non-Serialized
                        if (tilRejectionQty != null) {
                            tilRejectionQty.setVisibility(View.VISIBLE);
                        }

                        if (layoutSerialInputs != null) {
                            layoutSerialInputs.setVisibility(isSerialized ? View.VISIBLE : View.GONE);
                        }

                        if (isSerialized && tvSerialHeader != null) {
                            tvSerialHeader.setText("Scan Serial Numbers (Max: " + (int) item.getRejectionQty() + "):");
                            if (etSerialTextArea != null) {
                                etSerialTextArea.requestFocus();
                            }
                        }
                    })
                    .show());

            containerSmtItems.addView(cardView);
        }
    }

    private void submitSmt() {
        hideKeyboard();
        String scannedReqNo = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";
        scannedReqNo = scannedReqNo.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(scannedReqNo)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        if (containerSmtItems == null || containerSmtItems.getChildCount() == 0) {
            Toast.makeText(this, "No SMT items available to submit.", Toast.LENGTH_SHORT).show();
            return;
        }

        List<smt_getapi.SmtItem> itemList = new ArrayList<>();

        for (int i = 0; i < containerSmtItems.getChildCount(); i++) {
            View cardView = containerSmtItems.getChildAt(i);
            smt_getapi.SmtItem item = (smt_getapi.SmtItem) cardView.getTag();
            MaterialCardView cardSmtItem = cardView.findViewById(R.id.cardSmtItem);
            TextInputEditText etRejectionQty = cardView.findViewById(R.id.etRejectionQty);
            TextInputLayout tilSerialTextArea = cardView.findViewById(R.id.tilSerialTextArea);
            TextInputEditText etSerialTextArea = cardView.findViewById(R.id.etSerialTextArea);

            if (item == null) continue;

            // MANDATORY RULE: During saving, ALL items must be selected
            if (!item.isSelected()) {
                if (cardSmtItem != null) {
                    cardSmtItem.setStrokeColor(ContextCompat.getColor(this, R.color.error));
                    cardSmtItem.setStrokeWidth(dpToPx(2));
                }
                Toast.makeText(this, "Item [" + item.getItemCode() + "] must be selected as Serialized or Non-Serialized before submitting.", Toast.LENGTH_LONG).show();
                return;
            }

            double rejQty = 0.0;
            try {
                String qtyStr = etRejectionQty != null && etRejectionQty.getText() != null ? etRejectionQty.getText().toString().trim() : "0";
                rejQty = Double.parseDouble(qtyStr);
            } catch (Exception ignored) {}

            if (rejQty <= 0) {
                Toast.makeText(this, "Please enter a valid Rejection Qty for item " + item.getItemCode(), Toast.LENGTH_LONG).show();
                if (etRejectionQty != null) {
                    etRejectionQty.requestFocus();
                }
                return;
            }
            item.setRejectionQty(rejQty);

            if (item.isSerialized()) {
                String raw = etSerialTextArea != null && etSerialTextArea.getText() != null ? etSerialTextArea.getText().toString() : "";
                String[] lines = raw.split("\\r?\\n");
                List<String> validSerials = new ArrayList<>();
                for (String l : lines) {
                    if (!l.trim().isEmpty()) {
                        validSerials.add(l.trim());
                    }
                }

                int maxQty = (int) rejQty;
                if (validSerials.isEmpty()) {
                    Toast.makeText(this, "Item " + item.getItemCode() + " is serialized. Please scan at least 1 serial number.", Toast.LENGTH_LONG).show();
                    if (tilSerialTextArea != null) {
                        tilSerialTextArea.setError("Serial numbers required");
                    }
                    if (etSerialTextArea != null) {
                        etSerialTextArea.requestFocus();
                    }
                    return;
                }

                if (validSerials.size() > maxQty) {
                    Toast.makeText(this, "Item " + item.getItemCode() + ": Serial numbers count (" + validSerials.size() + ") cannot exceed Rejection Qty (" + maxQty + ").", Toast.LENGTH_LONG).show();
                    if (tilSerialTextArea != null) {
                        tilSerialTextArea.setError("Exceeds Rejection Qty of " + maxQty);
                    }
                    if (etSerialTextArea != null) {
                        etSerialTextArea.requestFocus();
                    }
                    return;
                }

                item.setSerialNumbers(validSerials);
            }

            itemList.add(item);
        }

        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "SPI";
        String createdBy = UserSession.getUsername(this);
        if (createdBy == null || createdBy.isEmpty()) {
            createdBy = "System";
        }

        Log.i("SMT", "🚀 [POSTING SMT REJECTION] Saving rejection for req_no: " + scannedReqNo + " with " + itemList.size() + " items.");

        if (progressBar != null) {
            progressBar.show();
        }

        smt_postapi.postSmtRejectionData(scannedReqNo, processName, createdBy, itemList, new smt_postapi.PostCallback() {
            @Override
            public void onSuccess(String message) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Toast.makeText(SMT_Rejection.this, message, Toast.LENGTH_LONG).show();
                clearInput();
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Toast.makeText(SMT_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                Log.e("SMT", "❌ [POST SMT FAILURE] " + errorMessage);
            }
        });
    }

    private void clearSmtCards() {
        if (containerSmtItems != null) {
            containerSmtItems.removeAllViews();
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
    }

    private void clearInput() {
        if (scanUnlockRunnable != null) {
            scanDelayHandler.removeCallbacks(scanUnlockRunnable);
        }
        isScanLocked = false;
        if (etScanInput != null) {
            etScanInput.setEnabled(true);
        }
        clearSmtCards();
        if (etScanInput != null) {
            etScanInput.setText("");
            etScanInput.requestFocus();
        }
        hideKeyboard();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (scanHandler != null && scanRunnable != null) {
            scanHandler.removeCallbacks(scanRunnable);
        }
        if (scanDelayHandler != null && scanUnlockRunnable != null) {
            scanDelayHandler.removeCallbacks(scanUnlockRunnable);
        }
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
