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

import com.example.mes.api.bin_track.getapi;
import com.example.mes.api.bin_track.postapi;
import com.example.mes.api.login.UserSession;
import com.example.mes.api.packing_fg.packing_fg_getapi;
import com.example.mes.api.packing_fg.packing_fg_postapi;
import com.example.mes.components.CustomButton;
import com.example.mes.components.CustomDataCard;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

public class FG_bin extends BaseActivity {

    private ImageView btnBack;
    private View layoutSelection;
    private View layoutScanContent;
    private CustomDataCard cardPackingStation;
    private CustomDataCard cardBinTracking;
    private TextView tvModeTitle;
    private MaterialButton btnBackToOptions;

    private TextInputLayout tilScanFgBin;
    private TextInputEditText etScanFgBin;
    private LinearLayout containerPackingContent;
    private View layoutBottomActions;
    private CustomButton btnSubmitPacking;
    private MaterialButton btnClear;

    private String currentMode = "";
    private List<String> binStrings = new ArrayList<>();
    private packing_fg_getapi.PdiInspectionItem currentPdiItem = null;

    private MaterialAutoCompleteTextView actvAssignBin;
    private TextInputLayout tilAssignBin;
    private TextInputLayout tilPackedQty;
    private TextInputEditText etPackedQty;
    private TextInputEditText etRemarks;

    private final android.os.Handler scanHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable scanRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(R.layout.activity_fg_bin);

        initViews();
        setupListeners();
        loadAvailableBins();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!com.example.mes.api.login.role.hasAccess(UserSession.getUserRole(this), "fg")) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Access Denied")
                    .setMessage("You do not have permission to access Packing and FG.")
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, which) -> finish())
                    .show();
            return;
        }
        if (layoutScanContent != null && layoutScanContent.getVisibility() == View.VISIBLE) {
            focusScanInput();
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        hideKeyboard();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btnBack);
        layoutSelection = findViewById(R.id.layoutSelection);
        layoutScanContent = findViewById(R.id.layoutScanContent);
        cardPackingStation = findViewById(R.id.cardPackingStation);
        cardBinTracking = findViewById(R.id.cardBinTracking);
        tvModeTitle = findViewById(R.id.tvModeTitle);
        btnBackToOptions = findViewById(R.id.btnBackToOptions);

        tilScanFgBin = findViewById(R.id.tilScanFgBin);
        etScanFgBin = findViewById(R.id.etScanFgBin);
        containerPackingContent = findViewById(R.id.containerPackingContent);
        layoutBottomActions = findViewById(R.id.layoutBottomActions);
        btnSubmitPacking = findViewById(R.id.btnSubmitPacking);
        btnClear = findViewById(R.id.btnClear);
    }

    private void loadAvailableBins() {
        packing_fg_getapi.fetchAvailableBins(new packing_fg_getapi.BinListCallback() {
            @Override
            public void onSuccessStrings(List<String> strings) {
                binStrings = strings;
                Log.i("FG_bin", "Loaded " + binStrings.size() + " available bins from ve_bins.");
                if (actvAssignBin != null) {
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(FG_bin.this, android.R.layout.simple_dropdown_item_1line, binStrings);
                    actvAssignBin.setAdapter(adapter);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e("FG_bin", "Failed to load bins: " + errorMessage);
            }
        });
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (layoutScanContent != null && layoutScanContent.getVisibility() == View.VISIBLE) {
                    showSelectionView();
                } else {
                    finish();
                }
            });
        }

        if (cardPackingStation != null) {
            cardPackingStation.setOnClickListener(v -> selectMode("Packing Station"));
        }

        if (cardBinTracking != null) {
            cardBinTracking.setOnClickListener(v -> selectMode("Bin Tracking"));
        }

        if (btnBackToOptions != null) {
            btnBackToOptions.setOnClickListener(v -> showSelectionView());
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

            etScanFgBin.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                    processScanData();
                    return true;
                }
                return false;
            });

            etScanFgBin.setOnEditorActionListener((v, actionId, event) -> {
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

        if (btnSubmitPacking != null) {
            btnSubmitPacking.setOnClickListener(v -> savePackingLot());
        }

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> clearInput());
        }
    }

    private void selectMode(String mode) {
        currentMode = mode;
        if (tvModeTitle != null) {
            tvModeTitle.setText(mode);
        }
        if (tilScanFgBin != null) {
            tilScanFgBin.setHint(mode.equals("Packing Station") ? "Scan PDI No or Req No" : "Scan Bin Code");
        }
        if (layoutSelection != null) {
            layoutSelection.setVisibility(View.GONE);
        }
        if (layoutScanContent != null) {
            layoutScanContent.setVisibility(View.VISIBLE);
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
        clearInput();
    }

    private void showSelectionView() {
        currentMode = "";
        clearInput();
        if (layoutScanContent != null) {
            layoutScanContent.setVisibility(View.GONE);
        }
        if (layoutSelection != null) {
            layoutSelection.setVisibility(View.VISIBLE);
        }
        hideKeyboard();
    }

    private void processScanData() {
        hideKeyboard();
        String scannedNo = etScanFgBin != null && etScanFgBin.getText() != null ? etScanFgBin.getText().toString().trim() : "";
        scannedNo = scannedNo.replace("\n", "").replace("\r", "").trim();

        if (TextUtils.isEmpty(scannedNo)) {
            if (tilScanFgBin != null) {
                tilScanFgBin.setError(getString(R.string.error_empty_scan));
            }
            return;
        }

        if (currentMode.equals("Bin Tracking")) {
            Log.i("FG_bin", "📲 [BIN TRACK SCANNED] Processing bin code: '" + scannedNo + "'");
            getapi.fetchBinDetails(scannedNo, new getapi.BinCallback() {
                @Override
                public void onSuccess(getapi.BinDetails binDetails) {
                    Log.i("FG_bin", "🎉 [BIN TRACK SUCCESS] Loaded bin: " + binDetails.getBinCode());
                    displayBinTrackingDetails(binDetails);
                }

                @Override
                public void onFailure(String errorMessage) {
                    Log.e("FG_bin", "❌ [BIN TRACK FAILURE] " + errorMessage);
                    clearPackingCard();
                    Toast.makeText(FG_bin.this, errorMessage, Toast.LENGTH_LONG).show();
                    if (etScanFgBin != null) {
                        etScanFgBin.setText("");
                        etScanFgBin.requestFocus();
                    }
                    hideKeyboard();
                }
            });
            return;
        }

        Log.i("FG_bin", "📲 [PDI SCANNED] Processing scan input: '" + scannedNo + "'");

        packing_fg_getapi.fetchPdiInspectionData(scannedNo, new packing_fg_getapi.PdiDataCallback() {
            @Override
            public void onSuccess(packing_fg_getapi.PdiInspectionItem pdiItem) {
                Log.i("FG_bin", "🎉 [PDI SUCCESS] Loaded PDI: " + pdiItem.getPdiNo());
                currentPdiItem = pdiItem;
                displayPackingDetails(pdiItem);
                if (layoutBottomActions != null) {
                    layoutBottomActions.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e("FG_bin", "❌ [PDI FAILURE] " + errorMessage);
                clearPackingCard();
                Toast.makeText(FG_bin.this, errorMessage, Toast.LENGTH_LONG).show();
                if (etScanFgBin != null) {
                    etScanFgBin.setText("");
                    etScanFgBin.requestFocus();
                }
                hideKeyboard();
            }
        });
    }

    private void displayPackingDetails(packing_fg_getapi.PdiInspectionItem pdiItem) {
        if (containerPackingContent == null) return;

        containerPackingContent.removeAllViews();
        View cardView = LayoutInflater.from(this).inflate(R.layout.item_packing_card, containerPackingContent, false);

        TextView tvPdiDetails = cardView.findViewById(R.id.tvPdiDetails);
        TextView tvPartCustomerDetails = cardView.findViewById(R.id.tvPartCustomerDetails);
        TextView tvPassedQtyInfo = cardView.findViewById(R.id.tvPassedQtyInfo);
        tilAssignBin = cardView.findViewById(R.id.tilAssignBin);
        actvAssignBin = cardView.findViewById(R.id.actvAssignBin);
        tilPackedQty = cardView.findViewById(R.id.tilPackedQty);
        etPackedQty = cardView.findViewById(R.id.etPackedQty);
        etRemarks = cardView.findViewById(R.id.etRemarks);

        if (tvPdiDetails != null) {
            tvPdiDetails.setText("PDI No: " + pdiItem.getPdiNo() + " | Req No: " + pdiItem.getReqNo());
        }

        if (tvPartCustomerDetails != null) {
            tvPartCustomerDetails.setText("Part: " + pdiItem.getPartNumber() + " | Cust: " + pdiItem.getCustomerCode() + " | PO: " + pdiItem.getPoNumber());
        }

        if (tvPassedQtyInfo != null) {
            double passed = pdiItem.getPassedQty();
            tvPassedQtyInfo.setText("Passed Qty: " + (passed % 1 == 0 ? (int)passed : passed));
        }

        if (actvAssignBin != null) {
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, binStrings);
            actvAssignBin.setAdapter(adapter);
        }

        if (etPackedQty != null) {
            etPackedQty.setText(String.valueOf(pdiItem.getPassedQty() % 1 == 0 ? (int)pdiItem.getPassedQty() : pdiItem.getPassedQty()));
        }

        containerPackingContent.addView(cardView);
    }

    private void displayBinTrackingDetails(getapi.BinDetails bin) {
        if (containerPackingContent == null) return;

        containerPackingContent.removeAllViews();
        View cardView = LayoutInflater.from(this).inflate(R.layout.item_bin_track_card, containerPackingContent, false);

        TextView tvBinCodeTitle = cardView.findViewById(R.id.tvBinCodeTitle);
        TextView tvBinStatusBadge = cardView.findViewById(R.id.tvBinStatusBadge);
        TextView tvBinTypeLoc = cardView.findViewById(R.id.tvBinTypeLoc);
        TextView tvBinCapacityQty = cardView.findViewById(R.id.tvBinCapacityQty);
        TextView tvBinOccupiedMaterial = cardView.findViewById(R.id.tvBinOccupiedMaterial);
        MaterialButton btnMarkAvailable = cardView.findViewById(R.id.btnMarkAvailable);

        if (tvBinCodeTitle != null) {
            tvBinCodeTitle.setText(bin.getBinCode() + " - " + bin.getBinName());
        }

        boolean isOccupied = bin.getCurrentStatus() != null && bin.getCurrentStatus().equalsIgnoreCase("Occupied");

        if (tvBinStatusBadge != null) {
            tvBinStatusBadge.setText(bin.getCurrentStatus());
            tvBinStatusBadge.setBackgroundColor(ContextCompat.getColor(this, isOccupied ? R.color.error : R.color.primary));
        }

        if (tvBinTypeLoc != null) {
            tvBinTypeLoc.setText("Type: " + bin.getBinType() + " | Location: " + bin.getCurrentLocation());
        }

        if (tvBinCapacityQty != null) {
            double cap = bin.getCapacityPcs();
            double cur = bin.getCurrentQty();
            tvBinCapacityQty.setText("Capacity: " + (cap % 1 == 0 ? (int)cap : cap) + " Pcs | Current Qty: " + (cur % 1 == 0 ? (int)cur : cur) + " Pcs");
        }

        if (tvBinOccupiedMaterial != null) {
            if (isOccupied && bin.getCurrentPartNumber() != null && !bin.getCurrentPartNumber().isEmpty()) {
                tvBinOccupiedMaterial.setVisibility(View.VISIBLE);
                tvBinOccupiedMaterial.setText("Occupied Material Part: " + bin.getCurrentPartNumber() + " (Qty: " + bin.getCurrentQty() + ")");
            } else {
                tvBinOccupiedMaterial.setVisibility(View.GONE);
            }
        }

        if (btnMarkAvailable != null) {
            btnMarkAvailable.setOnClickListener(v -> markBinAsAvailable(bin.getBinCode()));
        }

        containerPackingContent.addView(cardView);
    }

    private void markBinAsAvailable(String binCode) {
        postapi.markBinAvailable(binCode, new postapi.PostCallback() {
            @Override
            public void onSuccess(String message) {
                Toast.makeText(FG_bin.this, message, Toast.LENGTH_LONG).show();
                // Refresh bin details
                getapi.fetchBinDetails(binCode, new getapi.BinCallback() {
                    @Override
                    public void onSuccess(getapi.BinDetails binDetails) {
                        displayBinTrackingDetails(binDetails);
                    }

                    @Override
                    public void onFailure(String errorMessage) {}
                });
            }

            @Override
            public void onFailure(String errorMessage) {
                Toast.makeText(FG_bin.this, "Failed to update bin: " + errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void savePackingLot() {
        if (currentPdiItem == null) {
            Toast.makeText(this, "No PDI inspection record loaded.", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedBinStr = actvAssignBin != null && actvAssignBin.getText() != null ? actvAssignBin.getText().toString().trim() : "";
        if (TextUtils.isEmpty(selectedBinStr)) {
            if (tilAssignBin != null) {
                tilAssignBin.setError("Please select an available bin");
            }
            return;
        }

        if (tilAssignBin != null) {
            tilAssignBin.setError(null);
        }

        String binCode = selectedBinStr.split(" - ")[0].trim();

        double packedQty = 0;
        try {
            String qtyStr = etPackedQty != null && etPackedQty.getText() != null ? etPackedQty.getText().toString().trim() : "0";
            packedQty = Double.parseDouble(qtyStr);
        } catch (Exception ignored) {}

        if (packedQty <= 0) {
            if (tilPackedQty != null) {
                tilPackedQty.setError("Enter valid packed quantity");
            }
            return;
        }

        if (tilPackedQty != null) {
            tilPackedQty.setError(null);
        }

        String remarks = etRemarks != null && etRemarks.getText() != null ? etRemarks.getText().toString().trim() : "";
        String packedBy = UserSession.getUsername(this);

        packing_fg_postapi.postPackingLot(currentPdiItem, binCode, packedQty, remarks, packedBy, new packing_fg_postapi.PostCallback() {
            @Override
            public void onSuccess(String message) {
                Toast.makeText(FG_bin.this, message, Toast.LENGTH_LONG).show();
                clearInput();
            }

            @Override
            public void onFailure(String errorMessage) {
                Toast.makeText(FG_bin.this, "Failed to save: " + errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void clearPackingCard() {
        currentPdiItem = null;
        if (containerPackingContent != null) {
            containerPackingContent.removeAllViews();
        }
        if (layoutBottomActions != null) {
            layoutBottomActions.setVisibility(View.GONE);
        }
    }

    private void clearInput() {
        clearPackingCard();
        if (etScanFgBin != null) {
            etScanFgBin.setText("");
            etScanFgBin.requestFocus();
        }
        if (tilScanFgBin != null) {
            tilScanFgBin.setError(null);
        }
        hideKeyboard();
    }

    private void focusScanInput() {
        if (etScanFgBin != null) {
            etScanFgBin.setShowSoftInputOnFocus(false);
            etScanFgBin.requestFocus();
            hideKeyboard();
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
