package com.example.mes;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.mes.components.CustomButton;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class IQC extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilScanInput;
    private TextInputEditText etScanInput;
    private MaterialCardView cardResultContainer;
    private TextView tvScannedCode;
    private View layoutBottomActions;
    private CustomButton btnSubmit;
    private MaterialButton btnClear;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_iqc);

        initViews();
        setupListeners();
        setupAutoFocus();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btnBack);
        tilScanInput = findViewById(R.id.tilScanInput);
        etScanInput = findViewById(R.id.etScanInput);
        cardResultContainer = findViewById(R.id.cardResultContainer);
        tvScannedCode = findViewById(R.id.tvScannedCode);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnClear = findViewById(R.id.btnClear);
    }

    private void setupAutoFocus() {
        if (etScanInput != null) {
            etScanInput.requestFocus();
            etScanInput.postDelayed(() -> {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etScanInput, 0);
                }
            }, 200);
        }
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        if (etScanInput != null) {
            etScanInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanInput != null) {
                        tilScanInput.setError(null);
                    }
                    String text = s != null ? s.toString().trim() : "";
                    if (!TextUtils.isEmpty(text)) {
                        showDataComponents(text);
                    } else {
                        hideDataComponents();
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etScanInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    String text = etScanInput.getText() != null ? etScanInput.getText().toString().trim() : "";
                    if (!TextUtils.isEmpty(text)) {
                        showDataComponents(text);
                        hideKeyboard();
                    } else if (tilScanInput != null) {
                        tilScanInput.setError(getString(R.string.error_empty_scan));
                    }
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

    private void showDataComponents(String scannedData) {
        if (cardResultContainer != null) {
            cardResultContainer.setVisibility(View.VISIBLE);
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.VISIBLE);
        }
        if (tvScannedCode != null) {
            tvScannedCode.setText(getString(R.string.scanned_data_format, scannedData));
        }
    }

    private void hideDataComponents() {
        if (cardResultContainer != null) {
            cardResultContainer.setVisibility(View.GONE);
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
        if (tvScannedCode != null) {
            tvScannedCode.setText("");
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

        if (btnSubmit != null) {
            btnSubmit.setLoading(true);
        }

        etScanInput.postDelayed(() -> {
            if (btnSubmit != null) {
                btnSubmit.setLoading(false);
            }
            Toast.makeText(IQC.this, "IQC Inspection Submitted Successfully!", Toast.LENGTH_SHORT).show();
            clearInput();
        }, 1000);
    }

    private void clearInput() {
        if (etScanInput != null) {
            etScanInput.setText("");
            etScanInput.requestFocus();
        }
        if (tilScanInput != null) {
            tilScanInput.setError(null);
        }
        hideDataComponents();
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
}