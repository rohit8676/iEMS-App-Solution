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

import com.example.mes.api.login.UserSession;
import com.example.mes.api.rm_rack.rm_rack_api;
import com.example.mes.components.CustomButton;
import com.example.mes.components.RoundedProgressBar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

public class RM_rack extends BaseActivity {

    private ImageView btnBack;
    private TextInputLayout tilScanBatch;
    private TextInputEditText etScanBatch;
    private LinearLayout containerRmContent;
    private View layoutBottomActions;
    private CustomButton btnSubmit;
    private MaterialButton btnClear;
    private RoundedProgressBar progressBar;

    private MaterialAutoCompleteTextView actvAssignRack;
    private TextInputLayout tilAssignRack;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;
    private List<String> activeRacks = new ArrayList<>();
    private rm_rack_api.RmBatchItem currentBatchItem = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_rm_rack);

        initViews();
        setupListeners();
        loadActiveRacks();
        setupAutoFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!com.example.mes.api.login.role.hasAccess(UserSession.getUserRole(this), "rm")) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Access Denied")
                    .setMessage("You do not have permission to access RM Rack Mapping.")
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, which) -> finish())
                    .show();
            return;
        }
        if (etScanBatch != null) {
            etScanBatch.setShowSoftInputOnFocus(false);
            etScanBatch.requestFocus();
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        hideKeyboard();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btnBack);
        tilScanBatch = findViewById(R.id.tilScanBatch);
        etScanBatch = findViewById(R.id.etScanBatch);
        containerRmContent = findViewById(R.id.containerRmContent);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnClear = findViewById(R.id.btnClear);
        progressBar = findViewById(R.id.progressBar);
    }

    private void setupAutoFocus() {
        if (etScanBatch != null) {
            etScanBatch.setShowSoftInputOnFocus(false);
            etScanBatch.requestFocus();
            hideKeyboard();
        }
    }

    private void loadActiveRacks() {
        if (progressBar != null) {
            progressBar.show();
        }
        rm_rack_api.fetchActiveRacks(new rm_rack_api.RackListCallback() {
            @Override
            public void onSuccess(List<String> racks) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                activeRacks = racks;
                Log.i("RM_rack", "Loaded " + activeRacks.size() + " active racks from ve_racks.");
                if (actvAssignRack != null) {
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(RM_rack.this, android.R.layout.simple_dropdown_item_1line, activeRacks);
                    actvAssignRack.setAdapter(adapter);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("RM_rack", "Failed to load active racks: " + errorMessage);
            }
        });
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        if (etScanBatch != null) {
            etScanBatch.setShowSoftInputOnFocus(false);

            etScanBatch.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    hideKeyboard();
                }
            });

            etScanBatch.setOnClickListener(v -> hideKeyboard());

            etScanBatch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (tilScanBatch != null) {
                        tilScanBatch.setError(null);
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

            etScanBatch.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                    processScanData();
                    return true;
                }
                return false;
            });

            etScanBatch.setOnEditorActionListener((v, actionId, event) -> {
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
            btnSubmit.setOnClickListener(v -> assignBatchRack());
        }

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> clearInput());
        }
    }

    private void processScanData() {
        hideKeyboard();
        String scannedBatch = etScanBatch != null && etScanBatch.getText() != null ? etScanBatch.getText().toString().trim() : "";
        scannedBatch = scannedBatch.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(scannedBatch)) {
            if (tilScanBatch != null) {
                tilScanBatch.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        Log.i("RM_rack", "📲 [BATCH BARCODE SCANNED] Processing scan input: '" + scannedBatch + "'");

        if (progressBar != null) {
            progressBar.show();
        }

        rm_rack_api.fetchBatchData(scannedBatch, new rm_rack_api.BatchDataCallback() {
            @Override
            public void onSuccess(rm_rack_api.RmBatchItem batchItem) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.i("RM_rack", "🎉 [BATCH SUCCESS] Loaded batch: " + batchItem.getBatchNo());
                currentBatchItem = batchItem;
                displayBatchDetails(batchItem);
                if (layoutBottomActions != null) {
                    layoutBottomActions.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Log.e("RM_rack", "❌ [BATCH FAILURE] " + errorMessage);
                clearBatchCard();
                if (tilScanBatch != null) {
                    tilScanBatch.setError(null);
                }
                Toast.makeText(RM_rack.this, errorMessage, Toast.LENGTH_LONG).show();
                if (etScanBatch != null) {
                    etScanBatch.setText("");
                    etScanBatch.requestFocus();
                }
                hideKeyboard();
            }
        });
    }

    private void displayBatchDetails(rm_rack_api.RmBatchItem batchItem) {
        if (containerRmContent == null) return;

        containerRmContent.removeAllViews();
        View cardView = LayoutInflater.from(this).inflate(R.layout.item_rm_rack_card, containerRmContent, false);

        TextView tvBatchNo = cardView.findViewById(R.id.tvBatchNo);
        TextView tvItemDetails = cardView.findViewById(R.id.tvItemDetails);
        TextView tvQtyUom = cardView.findViewById(R.id.tvQtyUom);
        TextView tvBinLocation = cardView.findViewById(R.id.tvBinLocation);
        tilAssignRack = cardView.findViewById(R.id.tilAssignRack);
        actvAssignRack = cardView.findViewById(R.id.actvAssignRack);

        if (tvBatchNo != null) {
            tvBatchNo.setText(batchItem.getBatchNo());
        }

        if (tvItemDetails != null) {
            tvItemDetails.setText(batchItem.getItemCode() + " - " + batchItem.getItemName());
        }

        if (tvQtyUom != null) {
            String formattedQty = (batchItem.getQty() % 1 == 0)
                    ? String.valueOf((int) batchItem.getQty())
                    : String.valueOf(batchItem.getQty());
            tvQtyUom.setText(formattedQty + " " + batchItem.getUom());
        }

        if (tvBinLocation != null) {
            tvBinLocation.setText(batchItem.getBinLocation());
        }

        if (actvAssignRack != null) {
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, activeRacks);
            actvAssignRack.setAdapter(adapter);

            if (!TextUtils.isEmpty(batchItem.getAssignedRack())) {
                actvAssignRack.setText(batchItem.getAssignedRack(), false);
            }
        }

        containerRmContent.addView(cardView);
    }

    private void assignBatchRack() {
        if (currentBatchItem == null) {
            Toast.makeText(this, "No batch data loaded", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedRack = actvAssignRack != null && actvAssignRack.getText() != null ? actvAssignRack.getText().toString().trim() : "";
        if (TextUtils.isEmpty(selectedRack)) {
            if (tilAssignRack != null) {
                tilAssignRack.setError("Please select an active rack");
            }
            return;
        }

        if (tilAssignRack != null) {
            tilAssignRack.setError(null);
        }

        if (progressBar != null) {
            progressBar.show();
        }

        rm_rack_api.updateBatchRack(currentBatchItem.getBatchNo(), selectedRack, new rm_rack_api.UpdateCallback() {
            @Override
            public void onSuccess(String message) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Toast.makeText(RM_rack.this, message, Toast.LENGTH_LONG).show();
                clearInput();
            }

            @Override
            public void onFailure(String errorMessage) {
                if (progressBar != null) {
                    progressBar.hide();
                }
                Toast.makeText(RM_rack.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void clearBatchCard() {
        currentBatchItem = null;
        if (containerRmContent != null) {
            containerRmContent.removeAllViews();
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
    }

    private void clearInput() {
        clearBatchCard();
        if (etScanBatch != null) {
            etScanBatch.setText("");
            etScanBatch.requestFocus();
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
}
