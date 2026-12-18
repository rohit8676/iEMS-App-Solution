package com.example.mes;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.mes.api.login.UserSession;
import com.example.mes.api.mi.mi_production_getapi;
import com.example.mes.api.mi.mi_production_postapi;
import com.example.mes.components.RoundedProgressBar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

public class MI_Production extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilSelectProcess;
    private MaterialAutoCompleteTextView actvSelectProcess;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerMiItems;
    private View layoutSerialScanContainer;
    private TextInputLayout tilScanSerial;
    private TextInputEditText etScanSerial;
    private MaterialButton btnClear;
    private View layoutLoadingOverlay;
    private RoundedProgressBar progressBar;
    private TextView tvLoadingMessage;

    private mi_production_getapi.ProductionData currentProductionData = null;
    private List<mi_production_getapi.ProcessInfo> currentProcessInfos = new ArrayList<>();
    private String selectedProcessName = "";
    private String selectedStage = "";

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

    private boolean isScanLocked = false;
    private final android.os.Handler scanDelayHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanUnlockRunnable;

    private boolean isSerialScanLocked = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_mi_production);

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
                    .setMessage("You do not have permission to access MI Production.")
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
        layoutSerialScanContainer = findViewById(R.id.layoutSerialScanContainer);
        tilScanSerial = findViewById(R.id.tilScanSerial);
        etScanSerial = findViewById(R.id.etScanSerial);
        btnClear = findViewById(R.id.btnClear);
        layoutLoadingOverlay = findViewById(R.id.layoutLoadingOverlay);
        progressBar = findViewById(R.id.progressBar);
        tvLoadingMessage = findViewById(R.id.tvLoadingMessage);

        TextView tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        TextView tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle);
        if (tvHeaderTitle != null) tvHeaderTitle.setText("Production");
        if (tvHeaderSubtitle != null) tvHeaderSubtitle.setText("Production Entry");
    }

    private void setupDropdown() {
        if (tilSelectProcess != null) {
            tilSelectProcess.setHint("Scan Req No");
            tilSelectProcess.setEnabled(false);
        }
        if (actvSelectProcess != null) {
            actvSelectProcess.setAdapter(null);
            actvSelectProcess.setText("", false);
            actvSelectProcess.setDropDownHeight(dpToPx(160));

            actvSelectProcess.setOnItemClickListener((parent, view, position, id) -> {
                if (position >= 0 && position < currentProcessInfos.size()) {
                    mi_production_getapi.ProcessInfo selectedInfo = currentProcessInfos.get(position);
                    selectedProcessName = selectedInfo.getProcessName();
                    selectedStage = selectedInfo.getStage();
                }
                if (currentProductionData != null && etScanInput != null) {
                    processScannedRequisition(currentProductionData.getReqNo());
                }
                if (etScanSerial != null) {
                    etScanSerial.requestFocus();
                }
                hideKeyboard();
            });
        }
    }

    private void updateDynamicProcesses(List<mi_production_getapi.ProcessInfo> processInfos) {
        if (actvSelectProcess == null) {
            return;
        }
        currentProcessInfos = processInfos != null ? new ArrayList<>(processInfos) : new ArrayList<>();
        if (currentProcessInfos.isEmpty()) {
            selectedProcessName = "";
            selectedStage = "";
            actvSelectProcess.setAdapter(null);
            actvSelectProcess.setText("", false);
            if (tilSelectProcess != null) {
                tilSelectProcess.setHint("No Process");
                tilSelectProcess.setEnabled(false);
            }
            return;
        }

        if (tilSelectProcess != null) {
            tilSelectProcess.setHint(getString(R.string.select_process_hint));
            tilSelectProcess.setEnabled(true);
        }

        String[] displayLabels = new String[currentProcessInfos.size()];
        for (int i = 0; i < currentProcessInfos.size(); i++) {
            displayLabels[i] = currentProcessInfos.get(i).getDisplayLabel();
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, displayLabels);
        actvSelectProcess.setAdapter(adapter);

        mi_production_getapi.ProcessInfo matchedInfo = null;
        for (mi_production_getapi.ProcessInfo info : currentProcessInfos) {
            if (info.getProcessName().equalsIgnoreCase(selectedProcessName)
                    && (selectedStage.isEmpty() || info.getStage().equalsIgnoreCase(selectedStage))) {
                matchedInfo = info;
                break;
            }
        }
        if (matchedInfo == null) {
            matchedInfo = currentProcessInfos.get(0);
        }
        selectedProcessName = matchedInfo.getProcessName();
        selectedStage = matchedInfo.getStage();
        actvSelectProcess.setText(matchedInfo.getDisplayLabel(), false);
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

        if (etScanSerial != null) {
            etScanSerial.setShowSoftInputOnFocus(false);

            etScanSerial.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    hideKeyboard();
                }
            });

            etScanSerial.setOnClickListener(v -> hideKeyboard());

            etScanSerial.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanSerial != null) {
                        tilScanSerial.setError(null);
                    }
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
                            processScannedSerial(cleanSerial);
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
                        processScannedSerial(serialNo);
                    }
                    return true;
                }
                return false;
            });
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
        String processName = selectedProcessName != null ? selectedProcessName.trim() : "";
        Log.i("MI_Production", "📲 [REQUISITION SCANNED] Processing req_no: '" + reqNo + "' for process: " + processName);

        showLoading("Fetching requisition...");

        mi_production_getapi.fetchProductionData(reqNo, processName, new mi_production_getapi.ProductionDataCallback() {
            @Override
            public void onSuccess(mi_production_getapi.ProductionData data) {
                hideLoading();
                currentProductionData = data;
                Log.i("MI_Production", "🎉 [MI PROD SUCCESS] Loaded requisition: " + reqNo);
                updateDynamicProcesses(data.getProcessInfos());
                displayProductionHeader(data);
                if (layoutSerialScanContainer != null) {
                    layoutSerialScanContainer.setVisibility(View.VISIBLE);
                }
                if (data.getProcessInfos() == null || data.getProcessInfos().isEmpty()) {
                    if (tilScanSerial != null) {
                        tilScanSerial.setVisibility(View.GONE);
                    }
                    showCustomToast("No process defined for part number: " + data.getPartNumber(), false);
                } else {
                    if (tilScanSerial != null) {
                        tilScanSerial.setVisibility(View.VISIBLE);
                    }
                    if (etScanSerial != null) {
                        etScanSerial.setEnabled(true);
                        etScanSerial.setText("");
                        etScanSerial.requestFocus();
                    }
                }
                hideKeyboard();
            }

            @Override
            public void onFailure(String errorMessage) {
                hideLoading();
                Log.e("MI_Production", "❌ [MI PROD FAILURE] " + errorMessage);
                clearProductionCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(null);
                }
                showCustomToast(errorMessage, false);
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

    private void displayProductionHeader(mi_production_getapi.ProductionData data) {
        if (containerMiItems == null) return;
        containerMiItems.removeAllViews();

        View headerCardView = LayoutInflater.from(this).inflate(R.layout.item_summary_card, containerMiItems, false);
        TextView tvStageValue = headerCardView.findViewById(R.id.tvStageValue);
        TextView tvReqNoValue = headerCardView.findViewById(R.id.tvReqNoValue);
        TextView tvReqDateValue = headerCardView.findViewById(R.id.tvReqDateValue);
        TextView tvBomCodeValue = headerCardView.findViewById(R.id.tvBomCodeValue);
        TextView tvPartNoValue = headerCardView.findViewById(R.id.tvPartNoValue);
        TextView tvTargetPcbQtyValue = headerCardView.findViewById(R.id.tvTargetPcbQtyValue);
        TextView tvOkQtyValue = headerCardView.findViewById(R.id.tvOkQtyValue);
        TextView tvReworkQtyValue = headerCardView.findViewById(R.id.tvReworkQtyValue);
        TextView tvRejectQtyValue = headerCardView.findViewById(R.id.tvRejectQtyValue);

        if (tvStageValue != null) {
            if (selectedStage != null && !selectedStage.isEmpty()) {
                tvStageValue.setText("Stage: " + selectedStage);
                tvStageValue.setVisibility(View.VISIBLE);
            } else {
                tvStageValue.setVisibility(View.GONE);
            }
        }
        if (tvReqNoValue != null) tvReqNoValue.setText(data.getReqNo());
        if (tvReqDateValue != null) tvReqDateValue.setText(data.getReqDate());
        if (tvBomCodeValue != null) tvBomCodeValue.setText(data.getBomCode());
        if (tvPartNoValue != null) tvPartNoValue.setText(data.getPartNumber());
        if (tvTargetPcbQtyValue != null) tvTargetPcbQtyValue.setText(data.getTargetPcbQty());
        if (tvOkQtyValue != null) tvOkQtyValue.setText(data.getOkQty());
        if (tvReworkQtyValue != null) tvReworkQtyValue.setText(data.getReworkQty());
        if (tvRejectQtyValue != null) tvRejectQtyValue.setText(data.getRejectQty());

        containerMiItems.addView(headerCardView);
    }

    private void processScannedSerial(String serialNo) {
        if (currentProductionData == null) {
            showCustomToast("Please scan a valid Requisition No first.", false);
            unlockSerialScanner();
            return;
        }

        if (serialNo.isEmpty()) {
            unlockSerialScanner();
            return;
        }

        String processName = selectedProcessName != null ? selectedProcessName.trim() : "";
        if (processName.isEmpty()) {
            showCustomToast("No process selected for this part number.", false);
            unlockSerialScanner();
            return;
        }

        showLoading("Validating serial...");

        mi_production_postapi.validateSerialForProcess(
                currentProductionData.getReqNo(),
                currentProductionData.getPartNumber(),
                processName,
                serialNo,
                currentProductionData.getAvailableProcesses(),
                new mi_production_postapi.SerialValidationCallback() {
                    @Override
                    public void onValidationSuccess(String message) {
                        hideLoading();
                        showStatusSelectionPopup(serialNo);
                    }

                    @Override
                    public void onValidationFailure(String errorMessage) {
                        hideLoading();
                        showCustomToast(errorMessage, false);
                        if (tilScanSerial != null) {
                            tilScanSerial.setError(errorMessage);
                        }
                        unlockSerialScanner();
                    }
                }
        );
    }

    private void showStatusSelectionPopup(final String serialNo) {
        Dialog dialog = new Dialog(MI_Production.this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View view = LayoutInflater.from(MI_Production.this).inflate(R.layout.dialog_production_status_popup, null);
        dialog.setContentView(view);

        TextView tvPopupSerial = view.findViewById(R.id.tvPopupSerial);
        View optionOk = view.findViewById(R.id.optionOk);
        View optionRework = view.findViewById(R.id.optionRework);
        View optionReject = view.findViewById(R.id.optionReject);
        View layoutRejectInput = view.findViewById(R.id.layoutRejectInput);
        TextInputLayout tilRejectReason = view.findViewById(R.id.tilRejectReason);
        TextInputEditText etRejectReason = view.findViewById(R.id.etRejectReason);
        MaterialButton btnCancelReject = view.findViewById(R.id.btnCancelReject);
        MaterialButton btnSubmitReject = view.findViewById(R.id.btnSubmitReject);

        if (tvPopupSerial != null) {
            tvPopupSerial.setText("Serial: " + serialNo);
        }

        if (optionOk != null) {
            optionOk.setOnClickListener(v -> {
                dialog.dismiss();
                postProductionSerial(serialNo, "OK", "");
            });
        }

        if (optionRework != null) {
            optionRework.setOnClickListener(v -> {
                dialog.dismiss();
                postProductionSerial(serialNo, "Rework", "");
            });
        }

        if (optionReject != null) {
            optionReject.setOnClickListener(v -> {
                if (layoutRejectInput != null) {
                    layoutRejectInput.setVisibility(View.VISIBLE);
                }
                if (etRejectReason != null) {
                    etRejectReason.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(etRejectReason, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
        }

        if (etRejectReason != null) {
            etRejectReason.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilRejectReason != null) {
                        tilRejectReason.setError(null);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        if (btnCancelReject != null) {
            btnCancelReject.setOnClickListener(v -> {
                dialog.dismiss();
                unlockSerialScanner();
            });
        }

        if (btnSubmitReject != null) {
            btnSubmitReject.setOnClickListener(v -> {
                String reason = etRejectReason != null && etRejectReason.getText() != null
                        ? etRejectReason.getText().toString().trim() : "";
                if (reason.isEmpty()) {
                    if (tilRejectReason != null) {
                        tilRejectReason.setError("Please enter reject reason");
                    }
                    if (etRejectReason != null) {
                        etRejectReason.requestFocus();
                    }
                    return;
                }
                dialog.dismiss();
                postProductionSerial(serialNo, "Reject", reason);
            });
        }

        dialog.setOnCancelListener(d -> unlockSerialScanner());
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.88),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            window.setGravity(Gravity.CENTER);
        }
    }

    private void postProductionSerial(String serialNo, String status, String remark) {
        if (currentProductionData == null) {
            showCustomToast("Please scan a valid Requisition No first.", false);
            unlockSerialScanner();
            return;
        }

        String processName = selectedProcessName != null ? selectedProcessName.trim() : "";
        String stageName = selectedStage != null ? selectedStage.trim() : "";
        String createdBy = UserSession.getUsername(this);
        if (createdBy == null || createdBy.isEmpty()) {
            createdBy = "System";
        }

        Log.i("MI_Production", "🚀 [POSTING PROD SERIAL] Saving serial: " + serialNo + " (" + status + ") for req_no: " + currentProductionData.getReqNo() + ", process: " + processName + ", stage: " + stageName);

        showLoading("Saving serial...");

        mi_production_postapi.postMiProductionData(
                currentProductionData.getReqNo(),
                currentProductionData.getReqDate(),
                currentProductionData.getBomCode(),
                currentProductionData.getPartNumber(),
                currentProductionData.getTargetPcbQty(),
                processName,
                stageName,
                createdBy,
                serialNo,
                status,
                remark,
                new mi_production_postapi.PostCallback() {
                    @Override
                    public void onSuccess(String message) {
                        hideLoading();
                        showCustomToast(message, true);
                        if (status.equalsIgnoreCase("OK")) {
                            TextView tvOk = findViewById(R.id.tvOkQtyValue);
                            if (tvOk != null) {
                                try {
                                    int curr = Integer.parseInt(tvOk.getText().toString());
                                    tvOk.setText(String.valueOf(curr + 1));
                                } catch (Exception ignored) {}
                            }
                        } else if (status.equalsIgnoreCase("Rework")) {
                            TextView tvRework = findViewById(R.id.tvReworkQtyValue);
                            if (tvRework != null) {
                                try {
                                    int curr = Integer.parseInt(tvRework.getText().toString());
                                    tvRework.setText(String.valueOf(curr + 1));
                                } catch (Exception ignored) {}
                            }
                        } else if (status.equalsIgnoreCase("Reject") || status.equalsIgnoreCase("NG")) {
                            TextView tvReject = findViewById(R.id.tvRejectQtyValue);
                            if (tvReject != null) {
                                try {
                                    int curr = Integer.parseInt(tvReject.getText().toString());
                                    tvReject.setText(String.valueOf(curr + 1));
                                } catch (Exception ignored) {}
                            }
                        }
                        refreshQtyCounts(currentProductionData.getReqNo(), processName);
                        unlockSerialScanner();
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        hideLoading();
                        showCustomToast(errorMessage, false);
                        Log.e("MI_Production", "❌ [POST SERIAL FAILURE] " + errorMessage);
                        if (tilScanSerial != null) {
                            tilScanSerial.setError(errorMessage);
                        }
                        unlockSerialScanner();
                    }
                }
        );
    }

    private void refreshQtyCounts(final String reqNo, final String processName) {
        mi_production_getapi.fetchProductionData(reqNo, processName, new mi_production_getapi.ProductionDataCallback() {
            @Override
            public void onSuccess(mi_production_getapi.ProductionData data) {
                if (currentProductionData == null
                        || !currentProductionData.getReqNo().equalsIgnoreCase(reqNo)
                        || !selectedProcessName.equalsIgnoreCase(processName)) {
                    return;
                }
                TextView tvOk = findViewById(R.id.tvOkQtyValue);
                TextView tvRework = findViewById(R.id.tvReworkQtyValue);
                TextView tvReject = findViewById(R.id.tvRejectQtyValue);
                if (tvOk != null) tvOk.setText(data.getOkQty());
                if (tvRework != null) tvRework.setText(data.getReworkQty());
                if (tvReject != null) tvReject.setText(data.getRejectQty());
            }

            @Override
            public void onFailure(String errorMessage) {
                // Keep existing UI counts if background sync fails
            }
        });
    }

    private void showLoading(String message) {
        if (tvLoadingMessage != null) {
            tvLoadingMessage.setText(message != null && !message.isEmpty() ? message : "Loading...");
        }
        if (progressBar != null) {
            progressBar.show();
        }
        if (layoutLoadingOverlay != null) {
            layoutLoadingOverlay.setVisibility(View.VISIBLE);
            layoutLoadingOverlay.bringToFront();
        }
    }

    private void hideLoading() {
        if (progressBar != null) {
            progressBar.hide();
        }
        if (layoutLoadingOverlay != null) {
            layoutLoadingOverlay.setVisibility(View.GONE);
        }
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

    private void clearProductionCards() {
        currentProductionData = null;
        currentProcessInfos = new ArrayList<>();
        selectedProcessName = "";
        selectedStage = "";
        if (actvSelectProcess != null) {
            actvSelectProcess.setAdapter(null);
            actvSelectProcess.setText("", false);
        }
        if (tilSelectProcess != null) {
            tilSelectProcess.setHint("Scan Req No");
            tilSelectProcess.setEnabled(false);
        }
        if (containerMiItems != null) {
            containerMiItems.removeAllViews();
        }
        if (tilScanSerial != null) {
            tilScanSerial.setVisibility(View.VISIBLE);
        }
        if (layoutSerialScanContainer != null) {
            layoutSerialScanContainer.setVisibility(View.GONE);
        }
    }

    private void clearInput() {
        if (scanUnlockRunnable != null) {
            scanDelayHandler.removeCallbacks(scanUnlockRunnable);
        }
        isScanLocked = false;
        isSerialScanLocked = false;
        hideLoading();
        if (etScanInput != null) {
            etScanInput.setEnabled(true);
        }
        clearProductionCards();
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
