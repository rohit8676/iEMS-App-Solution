package com.example.mes.api.iqc;

import com.example.mes.api.DatabaseConnection;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class IqcApi {

    private static final String TAG = "IqcApi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    // ==========================================
    // IQC ITEM MODEL
    // ==========================================

    public static class IqcItem {

        private final String itemCode;
        private final String itemName;
        private final double rejectedQty;
        private final double receivedQty;
        private final String uom;
        private final String itemCategory;
        private final String rejectionMessage;

        private boolean isSelected = false;
        private boolean isSerialized = false;
        private List<String> serialNumbers = new ArrayList<>();

        public IqcItem(
                String itemCode,
                String itemName,
                double rejectedQty,
                double receivedQty,
                String uom,
                String itemCategory,
                String rejectionMessage
        ) {
            this.itemCode = itemCode;
            this.itemName = itemName;
            this.rejectedQty = rejectedQty;
            this.receivedQty = receivedQty;

            this.uom = uom != null && !uom.trim().isEmpty()
                    ? uom.trim() : "Pcs";

            this.itemCategory = itemCategory != null && !itemCategory.trim().isEmpty()
                    ? itemCategory.trim() : "N/A";

            this.rejectionMessage = rejectionMessage;
        }

        public IqcItem(
                String itemCode,
                String itemName,
                double rejectedQty,
                String rejectionMessage
        ) {
            this(itemCode, itemName, rejectedQty, 0.0, "Pcs", "N/A", rejectionMessage);
        }

        public String getItemCode() {
            return itemCode != null && !itemCode.trim().isEmpty()
                    ? itemCode : "N/A";
        }

        public String getItemName() {
            return itemName != null && !itemName.trim().isEmpty()
                    ? itemName : "N/A";
        }

        public double getRejectedQty() {
            return rejectedQty;
        }

        public double getReceivedQty() {
            return receivedQty;
        }

        public String getUom() {
            return uom;
        }

        public String getItemCategory() {
            return itemCategory;
        }

        public String getRejectionMessage() {
            return rejectionMessage != null
                    ? rejectionMessage : "No Rejection Data";
        }

        public boolean isSelected() {
            return isSelected;
        }

        public void setSelected(boolean selected) {
            isSelected = selected;
        }

        public boolean isSerialized() {
            return isSerialized;
        }

        public void setSerialized(boolean serialized) {
            isSerialized = serialized;
        }

        public List<String> getSerialNumbers() {
            return serialNumbers;
        }

        public void setSerialNumbers(List<String> serialNumbers) {
            this.serialNumbers = serialNumbers;
        }
    }

    // ==========================================
    // CALLBACK INTERFACE
    // ==========================================

    public interface IqcDataCallback {
        void onSuccess(List<IqcItem> items);
        void onFailure(String errorMessage);
    }

    // ==========================================
    // FETCH REJECTED ITEMS BY INWARD NO OR IQC NO
    // ==========================================

    public static void fetchIqcItemData(
            final String scannedNumber,
            final IqcDataCallback callback
    ) {
        final String cleanNumber = scannedNumber != null ? scannedNumber.trim() : "";

        if (cleanNumber.isEmpty()) {
            Log.e(TAG, "❌ [FETCH ERROR] Empty scan input.");
            postFailure(callback, "Please scan a valid IQC or Inward Number.");
            return;
        }

        Log.i(TAG, "🔍 [FETCH START] Scanning Barcode/Number: '" + cleanNumber + "'");

        executor.execute(() -> {
            try (Connection connection = DatabaseConnection.getConnection()) {

                if (connection == null) {
                    Log.e(TAG, "❌ [DB ERROR] DatabaseConnection returned NULL.");
                    postFailure(callback, "Failed to connect to SQL Server database.");
                    return;
                }

                Log.i(TAG, "🔌 [DB CONNECTED] Connection established successfully. Searching for: '" + cleanNumber + "'");

                // Check if already saved in ve_iqc_rejection by inward_no or iqc_no
                String checkExistingRejectionSql = "SELECT TOP 1 [id], [inward_no], [iqc_no] FROM [iEMS].[dbo].[ve_iqc_rejection] " +
                        "WHERE LOWER(RTRIM(LTRIM([inward_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "   OR LOWER(RTRIM(LTRIM([iqc_no]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement checkRejStmt = connection.prepareStatement(checkExistingRejectionSql)) {
                    checkRejStmt.setString(1, cleanNumber);
                    checkRejStmt.setString(2, cleanNumber);
                    try (ResultSet checkRejRs = checkRejStmt.executeQuery()) {
                        if (checkRejRs.next()) {
                            Log.w(TAG, "⚠️ [DUPLICATE REJECTION] Rejection data already saved for inward/iqc no: " + cleanNumber);
                            postFailure(callback, "Duplicate Entry! Rejection data for Inward/IQC No '" + cleanNumber + "' has already been saved.");
                            return;
                        }
                    }
                }

                // ==========================================
                // STEP 1 & 2: FIND INWARD & VERIFY STATUS == 'iqc_completed'
                // ==========================================
                String inwardCheckSql =
                        "SELECT TOP 1 w.id AS inward_id, w.inward_no, w.inward_status " +
                        "FROM [iEMS].[dbo].[ve_inwards] w " +
                        "LEFT JOIN [iEMS].[dbo].[ve_iqc_inspections] i ON w.id = i.inward_id " +
                        "WHERE LOWER(RTRIM(LTRIM(w.inward_no))) = LOWER(RTRIM(LTRIM(?))) " +
                        "   OR LOWER(RTRIM(LTRIM(i.iqc_no))) = LOWER(RTRIM(LTRIM(?))) " +
                        "   OR LOWER(RTRIM(LTRIM(i.inward_no))) = LOWER(RTRIM(LTRIM(?)))";

                Integer inwardId = null;
                String inwardNo = null;
                String inwardStatus = null;

                try (PreparedStatement checkStmt = connection.prepareStatement(inwardCheckSql)) {
                    checkStmt.setString(1, cleanNumber);
                    checkStmt.setString(2, cleanNumber);
                    checkStmt.setString(3, cleanNumber);

                    try (ResultSet rsCheck = checkStmt.executeQuery()) {
                        if (rsCheck.next()) {
                            inwardId = rsCheck.getInt("inward_id");
                            inwardNo = rsCheck.getString("inward_no");
                            inwardStatus = rsCheck.getString("inward_status");
                        }
                    }
                }

                if (inwardId == null || inwardId <= 0) {
                    Log.e(TAG, "❌ [INWARD NOT FOUND] No inward record found for scanned number: '" + cleanNumber + "'");
                    postFailure(callback, "No inward record found for: " + cleanNumber);
                    return;
                }

                String cleanStatus = inwardStatus != null ? inwardStatus.trim().toLowerCase() : "";
                Log.i(TAG, "📋 [INWARD STATUS CHECK] Inward No: '" + inwardNo + "' | Status: '" + inwardStatus + "'");

                if (!"iqc_completed".equals(cleanStatus)) {
                    Log.w(TAG, "⚠️ [INWARD NOT COMPLETED] Inward '" + inwardNo + "' is not IQC completed (Status: " + inwardStatus + ")");
                    postFailure(callback, "Inward No '" + (inwardNo != null ? inwardNo : cleanNumber) + "' is not IQC Completed yet (Status: " + (inwardStatus != null ? inwardStatus : "Unknown") + ").");
                    return;
                }

                // ==========================================
                // STEP 3, 4 & 5: FETCH REJECTED ITEMS (rejected_qty > 0)
                // ==========================================
                String fetchRejectedSql =
                        "SELECT DISTINCT " +
                        "    d.id AS iqc_item_id, " +
                        "    d.item_code, " +
                        "    d.item_name, " +
                        "    d.received_qty, " +
                        "    d.rejected_qty, " +
                        "    d.uom, " +
                        "    d.rejection_reason, " +
                        "    d.item_category " +
                        "FROM [iEMS].[dbo].[ve_inwards] w " +
                        "INNER JOIN [iEMS].[dbo].[ve_iqc_inspections] i ON w.id = i.inward_id " +
                        "INNER JOIN [iEMS].[dbo].[ve_iqc_items] d ON i.id = d.iqc_id " +
                        "WHERE w.id = ? " +
                        "  AND ISNULL(d.rejected_qty, 0) > 0 " +
                        "ORDER BY d.id";

                List<IqcItem> itemList = new ArrayList<>();

                try (PreparedStatement itemStmt = connection.prepareStatement(fetchRejectedSql)) {
                    itemStmt.setInt(1, inwardId);

                    try (ResultSet rsItems = itemStmt.executeQuery()) {
                        int rowCount = 0;
                        while (rsItems.next()) {
                            rowCount++;

                            String itemCode = safeGetString(rsItems, "item_code", "N/A");
                            String itemName = safeGetString(rsItems, "item_name", "N/A");

                            if ("N/A".equals(itemCode) && "N/A".equals(itemName)) {
                                continue;
                            }

                            double rejectedQty = safeGetDouble(rsItems, "rejected_qty");
                            double receivedQty = safeGetDouble(rsItems, "received_qty");

                            // ==========================================
                            // STEP 6: MANDATORY JAVA VALIDATION
                            // ==========================================
                            if (rejectedQty <= 0) {
                                Log.w(TAG, "   [ROW " + rowCount + "] Skipped item with rejected_qty <= 0: " + rejectedQty);
                                continue;
                            }

                            String uom = safeGetString(rsItems, "uom", "Pcs");
                            String itemCategory = safeGetString(rsItems, "item_category", "N/A");
                            String rejectionReason = safeGetString(rsItems, "rejection_reason", null);

                            String formattedRejected = (rejectedQty % 1 == 0) ? String.valueOf((int) rejectedQty) : String.valueOf(rejectedQty);

                            String rejectionMessage;
                            if (rejectionReason != null && !rejectionReason.trim().isEmpty()) {
                                rejectionMessage = rejectionReason.trim() + " (Rejected Qty: " + formattedRejected + " " + uom + ")";
                            } else {
                                rejectionMessage = "Rejected Qty: " + formattedRejected + " " + uom;
                            }

                            IqcItem item = new IqcItem(
                                    itemCode,
                                    itemName,
                                    rejectedQty,
                                    receivedQty,
                                    uom,
                                    itemCategory,
                                    rejectionMessage
                            );

                            itemList.add(item);

                            Log.i(TAG, "📦 [REJECTED ITEM - ROW " + rowCount + "] Code='" + itemCode + "' | Name='" + itemName +
                                    "' | RejectedQty=" + rejectedQty + " | ReceivedQty=" + receivedQty + " | UOM='" + uom + "'");
                        }
                    }
                }

                // ==========================================
                // FINAL CALLBACK & LOGGING
                // ==========================================
                if (itemList.isEmpty()) {
                    Log.e(TAG, "❌ [FETCH RESULT] No rejected items found for Inward No: '" + inwardNo + "'");
                    postFailure(callback, "No rejected items found for Inward No: " + (inwardNo != null ? inwardNo : cleanNumber));
                } else {
                    Log.i(TAG, "✅ [FETCH SUCCESS] Successfully retrieved " + itemList.size() + " rejected items for Inward No: '" + inwardNo + "'");
                    postSuccess(callback, itemList);
                }

            } catch (ClassNotFoundException e) {
                Log.e(TAG, "❌ [JDBC DRIVER ERROR]", e);
                postFailure(callback, "Database driver error: " + e.getMessage());
            } catch (SQLException e) {
                Log.e(TAG, "❌ [SQL ERROR]", e);
                postFailure(callback, "Database query error: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "❌ [GENERAL ERROR]", e);
                postFailure(callback, "Error fetching IQC data: " + e.getMessage());
            }
        });
    }

    public interface DuplicateCheckCallback {
        void onResult(boolean isDuplicate, String existingItemCode);
    }

    public static void checkSerialDuplicate(
            final String serialNumber,
            final DuplicateCheckCallback callback
    ) {
        final String cleanSerial = serialNumber != null ? serialNumber.trim() : "";
        if (cleanSerial.isEmpty()) {
            if (callback != null) callback.onResult(false, null);
            return;
        }

        executor.execute(() -> {
            String sql = "SELECT TOP 1 [item_code], [created_at] " +
                    "FROM [iEMS].[dbo].[ve_iqc_rejection_item] " +
                    "WHERE [serial_numbers] LIKE ?";

            try (Connection connection = DatabaseConnection.getConnection();
                 PreparedStatement stmt = connection.prepareStatement(sql)) {
                stmt.setString(1, "%" + cleanSerial + "%");
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        String itemCode = safeGetString(rs, "item_code", "Unknown");
                        if (callback != null) {
                            mainHandler.post(() -> callback.onResult(true, itemCode));
                        }
                        return;
                    }
                }
                if (callback != null) {
                    mainHandler.post(() -> callback.onResult(false, null));
                }
            } catch (Exception e) {
                Log.e(TAG, "❌ [DB ERROR] Error checking serial duplicate: " + e.getMessage(), e);
                if (callback != null) {
                    mainHandler.post(() -> callback.onResult(false, null));
                }
            }
        });
    }

    private static String safeGetString(
            ResultSet rs,
            String columnName,
            String defaultValue
    ) {
        try {
            String val = rs.getString(columnName);
            return (val != null && !val.trim().isEmpty())
                    ? val.trim()
                    : defaultValue;
        } catch (SQLException ignored) {
            return defaultValue;
        }
    }

    private static double safeGetDouble(
            ResultSet rs,
            String columnName
    ) {
        try {
            double val = rs.getDouble(columnName);
            return rs.wasNull() ? 0.0 : val;
        } catch (SQLException ignored) {
            return 0.0;
        }
    }

    private static void postSuccess(
            final IqcDataCallback callback,
            final List<IqcItem> items
    ) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onSuccess(items));
    }

    private static void postFailure(
            final IqcDataCallback callback,
            final String errorMessage
    ) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onFailure(errorMessage));
    }
}
