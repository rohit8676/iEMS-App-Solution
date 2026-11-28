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

import com.example.mes.api.IqcApi;
import com.example.mes.components.CustomButton;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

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
        setContentView(R.layout.activity_iqc);

        initViews();
        setupListeners();
        setupAutoFocus();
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

            TextView tvItemCode = cardView.findViewById(R.id.tvItemCode);
            TextView tvItemName = cardView.findViewById(R.id.tvItemName);
            TextView tvRejectionStatus = cardView.findViewById(R.id.tvRejectionStatus);

            if (tvItemCode != null) {
                tvItemCode.setText(item.getItemCode());
            }

            if (tvItemName != null) {
                tvItemName.setText(item.getItemName());
            }

            if (tvRejectionStatus != null) {
                tvRejectionStatus.setText(item.getRejectionMessage());
                tvRejectionStatus.setTextColor(ContextCompat.getColor(this, R.color.error));
            }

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
}