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

import com.example.mes.api.smt.smt_getapi;
import com.example.mes.components.CustomButton;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

public class SMT extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilSelectProcess;
    private MaterialAutoCompleteTextView actvSelectProcess;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private LinearLayout containerSmtItems;
    private View layoutBottomActions;
    private CustomButton btnSubmit;
    private MaterialButton btnClear;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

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
    }

    private void setupDropdown() {
        if (actvSelectProcess != null) {
            String[] processes = new String[]{"SPI", "AOI"};
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, processes);
            actvSelectProcess.setAdapter(adapter);
            actvSelectProcess.setText("SPI", false); // Default selection
            actvSelectProcess.setDropDownHeight(dpToPx(120)); // Compact dropdown popup list height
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
        hideKeyboard();
        String scannedReqNo = etScanInput != null && etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";
        final String finalReqNo = scannedReqNo.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(finalReqNo)) {
            if (tilScanInput != null) {
                tilScanInput.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        Log.i("SMT", "📲 [REQUISITION SCANNED] Processing req_no: '" + finalReqNo + "'");

        smt_getapi.fetchSmtRequisitionData(finalReqNo, new smt_getapi.SmtDataCallback() {
            @Override
            public void onSuccess(List<smt_getapi.SmtItem> items) {
                Log.i("SMT", "🎉 [SMT SUCCESS] Loaded " + items.size() + " items for requisition: " + finalReqNo);
                displaySmtItems(items);
                if (layoutBottomActions != null) {
                    layoutBottomActions.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e("SMT", "❌ [SMT FAILURE] " + errorMessage);
                clearSmtCards();
                if (tilScanInput != null) {
                    tilScanInput.setError(errorMessage);
                }
            }
        });
    }

    private void displaySmtItems(List<smt_getapi.SmtItem> items) {
        if (containerSmtItems == null) return;

        containerSmtItems.removeAllViews();

        for (smt_getapi.SmtItem item : items) {
            View cardView = LayoutInflater.from(this).inflate(R.layout.item_smt_card, containerSmtItems, false);

            TextView tvItemDetails = cardView.findViewById(R.id.tvItemDetails);

            if (tvItemDetails != null) {
                tvItemDetails.setText(item.getItemCode() + " - " + item.getItemName());
            }

            containerSmtItems.addView(cardView);
        }
    }

    private void submitSmt() {
        Toast.makeText(this, "SMT Requisition Submitted Successfully!", Toast.LENGTH_SHORT).show();
        clearInput();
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
        clearSmtCards();
        if (etScanInput != null) {
            etScanInput.setText("");
            etScanInput.requestFocus();
        }
        hideKeyboard();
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
