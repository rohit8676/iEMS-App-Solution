package com.example.mes;

import android.os.Bundle;
import android.text.Editable;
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
import com.example.mes.api.mi.mi_getapi;
import com.example.mes.api.mi.mi_postapi;
import com.example.mes.components.CustomOptionPopup;
import com.example.mes.components.RoundedProgressBar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Collections;

public class MI_Rejection extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilSelectProcess;
    private MaterialAutoCompleteTextView actvSelectProcess;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerMiItems;
    private View layoutBottomActions;
    private MaterialButton btnClear;
    private RoundedProgressBar progressBar;

    private mi_getapi.MiRejectionData currentRejectionData = null;
    private TextInputEditText etScanSerial;
    private TextInputLayout tilScanSerial;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

    private boolean isScanLocked = false;
    private boolean isSerialScanLocked = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_mi);

        initViews();
        setupDropdown();
        setupListeners();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!com.example.mes.api.login.role.hasAccess(UserSession.getUserRole(this), "mi")) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Access Denied")
                    .setMessage("You do not have permission to access MI Rejection.")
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
        containerMiItems = findViewById(R.id.containerMiItems);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
        btnClear = findViewById(R.id.btnClear);
        progressBar = findViewById(R.id.progressBar);

        TextView tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        TextView tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle);
        if (tvHeaderTitle != null) tvHeaderTitle.setText("MI Rejection");
        if (tvHeaderSubtitle != null) tvHeaderSubtitle.setText("MI Rejection Entry");
    }

    private void setupDropdown() {
        if (actvSelectProcess != null) {
            String[] processes = new String[]{"AOI", "Test"};
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, processes);
            actvSelectProcess.setAdapter(adapter);
            actvSelectProcess.setText("AOI", false);
            actvSelectProcess.setDropDownHeight(dpToPx(120));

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

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> clearInput());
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
                public void afterTextChanged(Editable s) {
                    if (isScanLocked) return;
                    String input = s != null ? s.toString() : "";
                    if (input.contains("\n") || input.contains("\r")) {
                        String cleanReqNo = input.replace("\n", "").replace("\r", "").trim();
                        if (!cleanReqNo.isEmpty()) {
                            isScanLocked = true;
                            if (etScanInput != null) {
                                etScanInput.setEnabled(false);
                            }
                            hideKeyboard();
                            processScannedRequisition(cleanReqNo);
                        }
                    } else {
                        if (scanHandler != null && scanRunnable != null) {
                            scanHandler.removeCallbacks(scanRunnable);
                        }
                        scanRunnable = () -> {
                            String currentText = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";
                            currentText = currentText.replace("\n", "").replace("\r", "").trim();
                            if (!currentText.isEmpty() && !isScanLocked) {
                                isScanLocked = true;
                                if (etScanInput != null) {
                                    etScanInput.setEnabled(false);
                                }
                                hideKeyboard();
                                processScannedRequisition(currentText);
                            }
                        };
                        scanHandler.postDelayed(scanRunnable, 600);
                    }
                }
            });

            etScanInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_NEXT || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    String reqNo = etScanInput.getText() != null ? etScanInput.getText().toString().replace("\n", "").replace("\r", "").trim() : "";
                    if (!reqNo.isEmpty() && !isScanLocked) {
                        if (scanHandler != null && scanRunnable != null) {
                            scanHandler.removeCallbacks(scanRunnable);
                        }
                        isScanLocked = true;
                        if (etScanInput != null) {
                            etScanInput.setEnabled(false);
                        }
                        hideKeyboard();
                        processScannedRequisition(reqNo);
                    }
                    return true;
                }
                return false;
            });
        }
    }

    private void processScannedRequisition(String reqNo) {
        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "AOI";
        Log.i("MI_Rejection", "📲 [REQUISITION SCANNED] Processing req_no: '" + reqNo + "' for process: '" + processName + "'");

        if (progressBar != null) {
            progressBar.show();
        }

        mi_getapi.fetchMiRequisitionData(reqNo, processName, new mi_getapi.MiDataCallback() {
            @Override
            public void onSuccess(mi_getapi.MiRejectionData rejectionData) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                currentRejectionData = rejectionData;
                Log.i("MI_Rejection", "🎉 [MI SUCCESS] Loaded header and " + rejectionData.getItems().size() + " items for requisition: " + reqNo);
                displayMiRejectionData(rejectionData);
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("MI_Rejection", "❌ [MI FAILURE] " + errorMessage);
                clearMiCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(null);
                }
                Toast.makeText(MI_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                unlockScanner();
            }
        });
    }

    private void unlockScanner() {
        isScanLocked = false;
        if (etScanInput != null) {
            etScanInput.setEnabled(true);
            etScanInput.requestFocus();
        }
        hideKeyboard();
    }

    private void displayMiRejectionData(mi_getapi.MiRejectionData data) {
        if (containerMiItems == null) return;
        containerMiItems.removeAllViews();

        // 1. Add Requisition Summary Header Card
        View headerCardView = LayoutInflater.from(this).inflate(R.layout.item_smt_production_card, containerMiItems, false);
        TextView tvReqNoValue = headerCardView.findViewById(R.id.tvReqNoValue);
        TextView tvReqDateValue = headerCardView.findViewById(R.id.tvReqDateValue);
        TextView tvBomCodeValue = headerCardView.findViewById(R.id.tvBomCodeValue);
        TextView tvPartNoValue = headerCardView.findViewById(R.id.tvPartNoValue);
        TextView tvTargetPcbQtyValue = headerCardView.findViewById(R.id.tvTargetPcbQtyValue);

        if (tvReqNoValue != null) tvReqNoValue.setText(data.getReqNo());
        if (tvReqDateValue != null) tvReqDateValue.setText(data.getReqDate());
        if (tvBomCodeValue != null) tvBomCodeValue.setText(data.getBomCode());
        if (tvPartNoValue != null) tvPartNoValue.setText(data.getPartNumber());
        if (tvTargetPcbQtyValue != null) tvTargetPcbQtyValue.setText(data.getTargetPcbQty());

        containerMiItems.addView(headerCardView);

        // 2. Add 'Scan PCB Serial Number' Input Card between Requisition Details and Component Cards
        View pcbScanView = LayoutInflater.from(this).inflate(R.layout.item_smt_pcb_scan, containerMiItems, false);
        tilScanSerial = pcbScanView.findViewById(R.id.tilScanSerial);
        etScanSerial = pcbScanView.findViewById(R.id.etScanSerial);

        if (etScanSerial != null) {
            etScanSerial.setText("");
            etScanSerial.setEnabled(true);
            etScanSerial.setShowSoftInputOnFocus(false);
            etScanSerial.requestFocus();

            etScanSerial.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanSerial != null) tilScanSerial.setError(null);
                }

                @Override
                public void afterTextChanged(Editable s) {
                    if (isSerialScanLocked) return;
                    String input = s != null ? s.toString() : "";
                    if (input.contains("\n") || input.contains("\r")) {
                        String cleanSerial = input.replace("\n", "").replace("\r", "").trim();
                        if (!cleanSerial.isEmpty()) {
                            isSerialScanLocked = true;
                            etScanSerial.setEnabled(false);
                            hideKeyboard();
                            processScannedPcbSerial(cleanSerial);
                        }
                    }
                }
            });

            etScanSerial.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_NEXT || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    String serialNo = etScanSerial.getText() != null ? etScanSerial.getText().toString().replace("\n", "").replace("\r", "").trim() : "";
                    if (!serialNo.isEmpty() && !isSerialScanLocked) {
                        isSerialScanLocked = true;
                        etScanSerial.setEnabled(false);
                        hideKeyboard();
                        processScannedPcbSerial(serialNo);
                    }
                    return true;
                }
                return false;
            });
        }

        containerMiItems.addView(pcbScanView);

        // 3. Add Component Rejection Items with individual Save buttons
        for (mi_getapi.MiItem item : data.getItems()) {
            View cardView = LayoutInflater.from(this).inflate(R.layout.item_smt_card, containerMiItems, false);
            cardView.setTag(item);

            MaterialCardView cardMiItem = cardView.findViewById(R.id.cardSmtItem);
            TextView tvSelectionBadge = cardView.findViewById(R.id.tvSelectionBadge);
            TextView tvItemDetails = cardView.findViewById(R.id.tvItemDetails);
            View layoutNonSerializedAction = cardView.findViewById(R.id.layoutNonSerializedAction);
            TextInputLayout tilRejectionQty = cardView.findViewById(R.id.tilRejectionQty);
            TextInputEditText etRejectionQty = cardView.findViewById(R.id.etRejectionQty);

            View layoutSerialInputs = cardView.findViewById(R.id.layoutSerialInputs);
            TextInputLayout tilSerialTextAreaItem = cardView.findViewById(R.id.tilSerialTextArea);
            TextInputEditText etSerialTextAreaItem = cardView.findViewById(R.id.etSerialTextArea);
            MaterialButton btnSaveItem = cardView.findViewById(R.id.btnSaveItem);

            if (layoutNonSerializedAction != null) {
                layoutNonSerializedAction.setVisibility(View.GONE);
            }

            if (tvItemDetails != null) {
                tvItemDetails.setText(item.getItemCode() + " - " + item.getItemName());
            }

            TextView tvItemUom = cardView.findViewById(R.id.tvItemUom);
            if (tvItemUom != null) {
                tvItemUom.setText("UOM: " + item.getUom());
            }

            if (etRejectionQty != null) {
                etRejectionQty.setText("1");
                item.setRejectionQty(1.0);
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
                        } catch (Exception ignored) {}
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
            }

            if (etSerialTextAreaItem != null) {
                etSerialTextAreaItem.setShowSoftInputOnFocus(false);
                etSerialTextAreaItem.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (tilSerialTextAreaItem != null) {
                            tilSerialTextAreaItem.setError(null);
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                        String input = s != null ? s.toString() : "";
                        if (input.contains("\n") || input.contains("\r")) {
                            String cleanSerial = input.replace("\n", "").replace("\r", "").trim();
                            if (!cleanSerial.isEmpty()) {
                                etSerialTextAreaItem.setEnabled(false);
                                hideKeyboard();
                                processScannedComponentSerial(item, cleanSerial, etSerialTextAreaItem, tilSerialTextAreaItem);
                            }
                        }
                    }
                });

                etSerialTextAreaItem.setOnEditorActionListener((v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_NEXT || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                        String serialNo = etSerialTextAreaItem.getText() != null ? etSerialTextAreaItem.getText().toString().replace("\n", "").replace("\r", "").trim() : "";
                        if (!serialNo.isEmpty()) {
                            etSerialTextAreaItem.setEnabled(false);
                            hideKeyboard();
                            processScannedComponentSerial(item, serialNo, etSerialTextAreaItem, tilSerialTextAreaItem);
                        }
                        return true;
                    }
                    return false;
                });
            }

            cardMiItem.setOnClickListener(v -> new CustomOptionPopup(MI_Rejection.this)
                    .setTitle("Select Type")
                    .addOption(R.drawable.ic_person, "Serialized")
                    .addOption(R.drawable.ic_person, "Non-Serialized")
                    .setOnOptionSelectedListener((index, optionItem) -> {
                        for (int c = 0; c < containerMiItems.getChildCount(); c++) {
                            View otherCard = containerMiItems.getChildAt(c);
                            Object otherTag = otherCard.getTag();
                            if (otherTag instanceof mi_getapi.MiItem) {
                                mi_getapi.MiItem otherItem = (mi_getapi.MiItem) otherTag;
                                if (otherItem != item) {
                                    otherItem.setSelected(false);
                                    MaterialCardView otherCardView = otherCard.findViewById(R.id.cardSmtItem);
                                    if (otherCardView != null) {
                                        otherCardView.setStrokeColor(ContextCompat.getColor(MI_Rejection.this, R.color.smt_card_stroke));
                                        otherCardView.setStrokeWidth(dpToPx(1));
                                    }
                                    TextView otherBadge = otherCard.findViewById(R.id.tvSelectionBadge);
                                    if (otherBadge != null) {
                                        otherBadge.setText("Tap to Select Type");
                                        otherBadge.setTextColor(ContextCompat.getColor(MI_Rejection.this, R.color.text_secondary));
                                    }
                                    View otherNonSer = otherCard.findViewById(R.id.layoutNonSerializedAction);
                                    if (otherNonSer != null) otherNonSer.setVisibility(View.GONE);
                                    View otherSer = otherCard.findViewById(R.id.layoutSerialInputs);
                                    if (otherSer != null) otherSer.setVisibility(View.GONE);
                                }
                            }
                        }

                        boolean isSerialized = (index == 0);
                        item.setSelected(true);
                        item.setSerialized(isSerialized);

                        cardMiItem.setStrokeColor(ContextCompat.getColor(MI_Rejection.this, R.color.primary));
                        cardMiItem.setStrokeWidth(dpToPx(2));

                        if (tvSelectionBadge != null) {
                            tvSelectionBadge.setText(isSerialized ? "Serialized" : "Non-Serialized");
                            tvSelectionBadge.setTextColor(ContextCompat.getColor(MI_Rejection.this, R.color.primary));
                        }

                        if (layoutNonSerializedAction != null) {
                            layoutNonSerializedAction.setVisibility(isSerialized ? View.GONE : View.VISIBLE);
                        }

                        if (layoutSerialInputs != null) {
                            layoutSerialInputs.setVisibility(isSerialized ? View.VISIBLE : View.GONE);
                        }

                        if (isSerialized && etSerialTextAreaItem != null) {
                            etSerialTextAreaItem.setShowSoftInputOnFocus(false);
                            etSerialTextAreaItem.requestFocus();
                        }
                    })
                    .show());

            if (btnSaveItem != null) {
                btnSaveItem.setOnClickListener(v -> {
                    hideKeyboard();
                    if (!item.isSelected()) {
                        Toast.makeText(MI_Rejection.this, "Please select type for item " + item.getItemCode(), Toast.LENGTH_SHORT).show();
                        return;
                    }

                    double rejQty = 0.0;
                    try {
                        String qtyStr = etRejectionQty != null && etRejectionQty.getText() != null ? etRejectionQty.getText().toString().trim() : "0";
                        rejQty = Double.parseDouble(qtyStr);
                    } catch (Exception ignored) {}

                    if (rejQty <= 0) {
                        Toast.makeText(MI_Rejection.this, "Please enter a valid Rejection Qty for item " + item.getItemCode(), Toast.LENGTH_SHORT).show();
                        if (etRejectionQty != null) etRejectionQty.requestFocus();
                        return;
                    }
                    item.setRejectionQty(rejQty);

                    String scannedReqNo = currentRejectionData != null ? currentRejectionData.getReqNo() : "";
                    if (scannedReqNo.isEmpty()) {
                        Toast.makeText(MI_Rejection.this, "Requisition number is missing.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "AOI";
                    String createdBy = UserSession.getUsername(this);
                    if (createdBy == null || createdBy.isEmpty()) {
                        createdBy = "System";
                    }

                    if (progressBar != null) {
                        progressBar.show();
                    }

                    mi_postapi.postMiRejectionData(scannedReqNo, processName, createdBy, Collections.singletonList(item), new mi_postapi.PostCallback() {
                        @Override
                        public void onSuccess(String message) {
                            if (progressBar != null) {
                                progressBar.hide();
                            }
                            Toast.makeText(MI_Rejection.this, "Item [" + item.getItemCode() + "] Saved Successfully!", Toast.LENGTH_LONG).show();
                            cardMiItem.setStrokeColor(ContextCompat.getColor(MI_Rejection.this, R.color.primary));
                            cardMiItem.setStrokeWidth(dpToPx(2));
                            btnSaveItem.setEnabled(true);
                            btnSaveItem.setText("Save Item");
                        }

                        @Override
                        public void onFailure(String errorMessage) {
                            if (progressBar != null) {
                                progressBar.hide();
                            }
                            Toast.makeText(MI_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                            Log.e("MI_Rejection", "❌ [POST ITEM FAILURE] " + errorMessage);
                        }
                    });
                });
            }

            containerMiItems.addView(cardView);
        }
    }

    private void processScannedPcbSerial(String serialNo) {
        if (currentRejectionData == null) {
            Toast.makeText(this, "Please scan a valid Requisition No first.", Toast.LENGTH_SHORT).show();
            unlockSerialScanner();
            return;
        }

        if (serialNo.isEmpty()) {
            unlockSerialScanner();
            return;
        }

        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "AOI";
        String createdBy = UserSession.getUsername(this);
        if (createdBy == null || createdBy.isEmpty()) {
            createdBy = "System";
        }

        Log.i("MI_Rejection", "🚀 [POSTING MI REJECTION PCB SERIAL] Saving serial: " + serialNo + " for req_no: " + currentRejectionData.getReqNo() + " (Process: " + processName + ")");

        if (progressBar != null) {
            progressBar.show();
        }

        mi_postapi.postMiRejectionPcbSerial(
                currentRejectionData.getReqNo(),
                processName,
                createdBy,
                serialNo,
                new mi_postapi.PostCallback() {
                    @Override
                    public void onSuccess(String message) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(MI_Rejection.this, "PCB Serial saved: " + serialNo, Toast.LENGTH_SHORT).show();
                        unlockSerialScanner();
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(MI_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                        Log.e("MI_Rejection", "❌ [POST PCB SERIAL FAILURE] " + errorMessage);
                        if (tilScanSerial != null) {
                            tilScanSerial.setError(errorMessage);
                        }
                        unlockSerialScanner();
                    }
                }
        );
    }

    private void processScannedComponentSerial(mi_getapi.MiItem item, String serialNo, TextInputEditText etField, TextInputLayout tilField) {
        if (currentRejectionData == null) {
            Toast.makeText(this, "Please scan a valid Requisition No first.", Toast.LENGTH_SHORT).show();
            unlockComponentScanner(etField);
            return;
        }

        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "AOI";
        String createdBy = UserSession.getUsername(this);
        if (createdBy == null || createdBy.isEmpty()) {
            createdBy = "System";
        }

        Log.i("MI_Rejection", "🚀 [POSTING COMPONENT SERIAL] Saving serial: " + serialNo + " for item [" + item.getItemCode() + "] req_no: " + currentRejectionData.getReqNo() + " (Process: " + processName + ")");

        if (progressBar != null) {
            progressBar.show();
        }

        mi_postapi.postMiRejectionComponentSerial(
                currentRejectionData.getReqNo(),
                processName,
                createdBy,
                item.getItemCode(),
                item.getItemName(),
                item.getUom(),
                serialNo,
                new mi_postapi.PostCallback() {
                    @Override
                    public void onSuccess(String message) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(MI_Rejection.this, "Component Serial saved: " + serialNo, Toast.LENGTH_SHORT).show();
                        unlockComponentScanner(etField);
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(MI_Rejection.this, errorMessage, Toast.LENGTH_LONG).show();
                        Log.e("MI_Rejection", "❌ [POST COMPONENT SERIAL FAILURE] " + errorMessage);
                        if (tilField != null) {
                            tilField.setError(errorMessage);
                        }
                        unlockComponentScanner(etField);
                    }
                }
        );
    }

    private void unlockSerialScanner() {
        isSerialScanLocked = false;
        if (etScanSerial != null) {
            etScanSerial.setEnabled(true);
            etScanSerial.setText("");
            etScanSerial.requestFocus();
        }
        hideKeyboard();
    }

    private void unlockComponentScanner(TextInputEditText etField) {
        if (etField != null) {
            etField.setEnabled(true);
            etField.setText("");
            etField.requestFocus();
        }
        hideKeyboard();
    }

    private void clearMiCards() {
        currentRejectionData = null;
        if (containerMiItems != null) {
            containerMiItems.removeAllViews();
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
    }

    private void clearInput() {
        isScanLocked = false;
        isSerialScanLocked = false;
        if (etScanInput != null) {
            etScanInput.setEnabled(true);
        }
        clearMiCards();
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
