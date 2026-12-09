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

import com.example.mes.api.login.UserSession;
import com.example.mes.api.smt.smt_production_getapi;
import com.example.mes.api.smt.smt_production_postapi;
import com.example.mes.components.CustomOptionPopup;
import com.example.mes.components.RoundedProgressBar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class SMT_Production extends BaseActivity {

    private ImageView btnBack;
    private MaterialAutoCompleteTextView actvSelectProcess;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerSmtItems;
    private View layoutSerialScanContainer;
    private TextInputLayout tilScanSerial;
    private TextInputEditText etScanSerial;
    private MaterialButton btnClear;
    private RoundedProgressBar progressBar;

    private smt_production_getapi.ProductionData currentProductionData = null;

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
        setContentView(R.layout.activity_smt_production);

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
        actvSelectProcess = findViewById(R.id.actvSelectProcess);
        tilScanInput = findViewById(R.id.tilScanInput);
        etScanInput = findViewById(R.id.etScanInput);
        containerSmtItems = findViewById(R.id.containerSmtItems);
        layoutSerialScanContainer = findViewById(R.id.layoutSerialScanContainer);
        tilScanSerial = findViewById(R.id.tilScanSerial);
        etScanSerial = findViewById(R.id.etScanSerial);
        btnClear = findViewById(R.id.btnClear);
        progressBar = findViewById(R.id.progressBar);

        TextView tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        TextView tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle);
        if (tvHeaderTitle != null) tvHeaderTitle.setText("SMT Production");
        if (tvHeaderSubtitle != null) tvHeaderSubtitle.setText("SMT Production Entry (X-ray)");
    }

    private void setupDropdown() {
        if (actvSelectProcess != null) {
            String[] processes = new String[]{"X-ray"};
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, processes);
            actvSelectProcess.setAdapter(adapter);
            actvSelectProcess.setText("X-ray", false);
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
                            if (etScanSerial != null) {
                                etScanSerial.setEnabled(false);
                            }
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
                        if (etScanSerial != null) {
                            etScanSerial.setEnabled(false);
                        }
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
                            fetchProductionData(cleanReqNo);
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
                                fetchProductionData(currentText);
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
                        fetchProductionData(reqNo);
                    }
                    return true;
                }
                return false;
            });
        }
    }

    private void fetchProductionData(String reqNo) {
        Log.i("SMT_Production", "📲 [REQUISITION SCANNED] Fetching req_no from ve_rm_requisitions for: '" + reqNo + "'");

        if (progressBar != null) {
            progressBar.show();
        }

        smt_production_getapi.fetchProductionData(reqNo, new smt_production_getapi.ProductionDataCallback() {
            @Override
            public void onSuccess(smt_production_getapi.ProductionData data) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                currentProductionData = data;
                Log.i("SMT_Production", "🎉 [SUCCESS] Loaded req_no: " + data.getReqNo() + ", part: " + data.getPartNumber() + ", bom: " + data.getBomCode());
                displayProductionContent(data);
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("SMT_Production", "❌ [FAILURE] " + errorMessage);
                clearContent();
                Toast.makeText(SMT_Production.this, errorMessage, Toast.LENGTH_LONG).show();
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

    private void displayProductionContent(smt_production_getapi.ProductionData data) {
        if (containerSmtItems == null) return;
        containerSmtItems.removeAllViews();

        View cardView = LayoutInflater.from(this).inflate(R.layout.item_smt_production_card, containerSmtItems, false);

        TextView tvReqNoValue = cardView.findViewById(R.id.tvReqNoValue);
        TextView tvReqDateValue = cardView.findViewById(R.id.tvReqDateValue);
        TextView tvBomCodeValue = cardView.findViewById(R.id.tvBomCodeValue);
        TextView tvPartNoValue = cardView.findViewById(R.id.tvPartNoValue);
        TextView tvTargetPcbQtyValue = cardView.findViewById(R.id.tvTargetPcbQtyValue);

        if (tvReqNoValue != null) tvReqNoValue.setText(data.getReqNo());
        if (tvReqDateValue != null) tvReqDateValue.setText(data.getReqDate());
        if (tvBomCodeValue != null) tvBomCodeValue.setText(data.getBomCode());
        if (tvPartNoValue != null) tvPartNoValue.setText(data.getPartNumber());
        if (tvTargetPcbQtyValue != null) tvTargetPcbQtyValue.setText(data.getTargetPcbQty());

        containerSmtItems.addView(cardView);

        // Show serial scan input container on screen and auto focus
        if (layoutSerialScanContainer != null) {
            layoutSerialScanContainer.setVisibility(View.VISIBLE);
        }
        if (etScanSerial != null) {
            etScanSerial.setText("");
            etScanSerial.setEnabled(true);
            etScanSerial.setShowSoftInputOnFocus(false);
            etScanSerial.requestFocus();
        }
        hideKeyboard();
    }

    private void processScannedSerial(String serialNo) {
        if (currentProductionData == null) {
            Toast.makeText(this, "Please scan a valid Requisition No first.", Toast.LENGTH_SHORT).show();
            unlockSerialScanner();
            return;
        }

        if (serialNo.isEmpty()) {
            unlockSerialScanner();
            return;
        }

        // Show CustomOptionPopup for OK / NG status selection before saving
        new CustomOptionPopup(SMT_Production.this)
                .setTitle("Select Status for Serial: " + serialNo)
                .addOption(R.drawable.ic_person, "OK")
                .addOption(R.drawable.ic_person, "NG")
                .setOnOptionSelectedListener((index, optionItem) -> {
                    String status = (index == 0) ? "OK" : "NG";
                    saveSerialWithStatus(serialNo, status);
                })
                .show();
    }

    private void saveSerialWithStatus(String serialNo, String status) {
        String processName = actvSelectProcess != null && actvSelectProcess.getText() != null ? actvSelectProcess.getText().toString().trim() : "X-ray";
        String createdBy = UserSession.getUsername(this);
        if (createdBy == null || createdBy.isEmpty()) {
            createdBy = "System";
        }

        Log.i("SMT_Production", "🚀 [POSTING SMT PRODUCTION SERIAL] Saving serial: " + serialNo + " (Status: " + status + ") for req_no: " + currentProductionData.getReqNo());

        if (progressBar != null) {
            progressBar.show();
        }

        smt_production_postapi.postSmtProductionData(
                currentProductionData.getReqNo(),
                currentProductionData.getReqDate(),
                currentProductionData.getBomCode(),
                currentProductionData.getPartNumber(),
                currentProductionData.getTargetPcbQty(),
                processName,
                createdBy,
                serialNo,
                status,
                new smt_production_postapi.PostCallback() {
                    @Override
                    public void onSuccess(String message) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(SMT_Production.this, message, Toast.LENGTH_LONG).show();
                        unlockSerialScanner();
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        if (progressBar != null) {
                            progressBar.hide();
                        }
                        Toast.makeText(SMT_Production.this, errorMessage, Toast.LENGTH_LONG).show();
                        Log.e("SMT_Production", "❌ [POST SERIAL FAILURE] " + errorMessage);
                        if (tilScanSerial != null) {
                            tilScanSerial.setError(errorMessage);
                        }
                        unlockSerialScanner();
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

    private void clearContent() {
        currentProductionData = null;
        if (containerSmtItems != null) {
            containerSmtItems.removeAllViews();
        }
        if (layoutSerialScanContainer != null) {
            layoutSerialScanContainer.setVisibility(View.GONE);
        }
        if (etScanSerial != null) {
            etScanSerial.setText("");
        }
    }

    private void clearInput() {
        if (scanUnlockRunnable != null) {
            scanDelayHandler.removeCallbacks(scanUnlockRunnable);
        }
        isScanLocked = false;
        isSerialScanLocked = false;
        if (etScanInput != null) {
            etScanInput.setEnabled(true);
        }
        clearContent();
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
