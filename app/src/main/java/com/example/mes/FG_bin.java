package com.example.mes;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class FG_bin extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilScanFgBin;
    private TextInputEditText etScanFgBin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_fg_bin);

        initViews();
        setupListeners();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (etScanFgBin != null) {
            etScanFgBin.setShowSoftInputOnFocus(false);
            etScanFgBin.requestFocus();
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        hideKeyboard();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btnBack);
        tilScanFgBin = findViewById(R.id.tilScanFgBin);
        etScanFgBin = findViewById(R.id.etScanFgBin);
    }

    private void setupAutoFocus() {
        if (etScanFgBin != null) {
            etScanFgBin.setShowSoftInputOnFocus(false);
            etScanFgBin.requestFocus();
            hideKeyboard();
        }
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        if (etScanFgBin != null) {
            etScanFgBin.setShowSoftInputOnFocus(false);

            etScanFgBin.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    hideKeyboard();
                }
            });

            etScanFgBin.setOnClickListener(v -> hideKeyboard());

            etScanFgBin.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanFgBin != null) {
                        tilScanFgBin.setError(null);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etScanFgBin.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    hideKeyboard();
                    return true;
                }
                return false;
            });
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
}
