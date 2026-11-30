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

    private static final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private static final Handler mainHandler =
            new Handler(Looper.getMainLooper());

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
            this.uom = uom != null && !uom.trim().isEmpty() ? uom.trim() : "Pcs";
            this.itemCategory = itemCategory != null && !itemCategory.trim().isEmpty() ? itemCategory.trim() : "N/A";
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
    // FETCH IQC ITEMS BY IQC NO OR INWARD NO
    // ==========================================

    public static void fetchIqcItemData(
            final String scannedNumber,
            final IqcDataCallback callback
    ) {

        final String cleanNumber =
                scannedNumber != null
                        ? scannedNumber.trim()
                        : "";

        if (cleanNumber.isEmpty()) {
            postFailure(
                    callback,
                    "Please scan a valid IQC or Inward Number."
            );
            return;
        }

        executor.execute(() -> {

            List<IqcItem> itemList = new ArrayList<>();

            boolean inspectionFound = false;

            // ==========================================
            // SQL QUERY
            // Supports BOTH IQC NO and INWARD NO
            // ==========================================

            String query =
                    "SELECT " +

                            "i.id AS iqc_id, " +
                            "i.iqc_no, " +
                            "i.iqc_date, " +
                            "i.inward_id, " +
                            "i.inward_no, " +
                            "i.grn_no, " +
                            "i.customer_code, " +
                            "i.overall_decision, " +

                            "d.id AS iqc_item_id, " +
                            "d.item_code, " +
                            "d.item_name, " +
                            "d.lot_batch_no, " +
                            "d.received_qty, " +
                            "d.sample_checked_qty, " +
                            "d.accepted_qty, " +
                            "d.rejected_qty, " +
                            "d.uom, " +
                            "d.decision, " +
                            "d.rejection_reason, " +
                            "d.visual_check, " +
                            "d.solderability_check, " +
                            "d.item_category, " +
                            "d.mpn, " +
                            "d.reel_count " +

                            "FROM [iEMS].[dbo].[ve_iqc_inspections] i " +

                            "LEFT JOIN [iEMS].[dbo].[ve_iqc_items] d " +
                            "ON i.id = d.iqc_id " +

                            "WHERE (i.iqc_no = ? OR i.inward_no = ?) " +

                            "ORDER BY i.id, d.id";

            try (Connection connection =
                         DatabaseConnection.getConnection()) {

                if (connection == null) {

                    postFailure(
                            callback,
                            "Failed to connect to SQL Server database."
                    );

                    return;
                }

                Log.d(TAG,
                        "Scanning IQC / Inward Number: "
                                + cleanNumber
                );

                try (PreparedStatement stmt =
                             connection.prepareStatement(query)) {

                    // First parameter: IQC Number
                    stmt.setString(1, cleanNumber);

                    // Second parameter: Inward Number
                    stmt.setString(2, cleanNumber);

                    try (ResultSet rs = stmt.executeQuery()) {

                        while (rs.next()) {

                            inspectionFound = true;

                            String iqcId =
                                    rs.getString("iqc_id");

                            String iqcNo =
                                    rs.getString("iqc_no");

                            String inwardNo =
                                    rs.getString("inward_no");

                            Log.d(TAG,
                                    "Inspection Found: IQC="
                                            + iqcNo
                                            + " | Inward="
                                            + inwardNo
                                            + " | ID="
                                            + iqcId
                            );

                            // ==========================================
                            // CHECK CHILD ITEM
                            // ==========================================

                            Object itemId =
                                    rs.getObject("iqc_item_id");

                            if (itemId == null) {
                                continue;
                            }

                            // ==========================================
                            // FETCH ITEM DETAILS (INCLUDING QTY, UOM, CATEGORY)
                            // ==========================================

                            String itemCode =
                                    rs.getString("item_code");

                            String itemName =
                                    rs.getString("item_name");

                            double rejectedQty =
                                    rs.getDouble("rejected_qty");

                            if (rs.wasNull()) {
                                rejectedQty = 0.0;
                            }

                            double receivedQty =
                                    rs.getDouble("received_qty");

                            if (rs.wasNull()) {
                                receivedQty = 0.0;
                            }

                            String uom =
                                    rs.getString("uom");

                            if (uom == null || uom.trim().isEmpty()) {
                                uom = "Pcs";
                            }

                            String itemCategory =
                                    rs.getString("item_category");

                            if (itemCategory == null || itemCategory.trim().isEmpty()) {
                                itemCategory = "N/A";
                            }

                            String rejectionMessage =
                                    rs.getString("rejection_reason");

                            if (rejectionMessage == null ||
                                    rejectionMessage.trim().isEmpty()) {

                                if (rejectedQty > 0) {

                                    String formattedQty =
                                            (rejectedQty % 1 == 0)
                                                    ? String.valueOf(
                                                    (int) rejectedQty
                                            )
                                                    : String.valueOf(
                                                    rejectedQty
                                            );

                                    rejectionMessage =
                                            "Rejected Qty: "
                                                    + formattedQty
                                                    + " "
                                                    + uom;

                                } else {

                                    rejectionMessage =
                                            "No Rejection Data";
                                }
                            }

                            // ==========================================
                            // FILTER AND LOAD ONLY REJECTED ITEMS
                            // ==========================================

                            if (rejectedQty > 0) {

                                itemList.add(
                                        new IqcItem(
                                                itemCode,
                                                itemName,
                                                rejectedQty,
                                                receivedQty,
                                                uom,
                                                itemCategory,
                                                rejectionMessage
                                        )
                                );

                                Log.d(TAG,
                                        "Rejected Item Loaded: "
                                                + itemCode
                                                + " | "
                                                + itemName
                                                + " | Rejected: "
                                                + rejectedQty
                                                + " "
                                                + uom
                                                + " | Type: "
                                                + itemCategory
                                );

                            } else {

                                Log.d(TAG,
                                        "Skipping non-rejected item: "
                                                + itemCode
                                                + " (Rejected Qty: "
                                                + rejectedQty
                                                + ")"
                                );
                            }
                        }
                    }
                }

                // ==========================================
                // FINAL VALIDATION
                // ==========================================

                if (!inspectionFound) {

                    postFailure(
                            callback,
                            "No IQC Inspection found for: "
                                    + cleanNumber
                    );

                } else if (itemList.isEmpty()) {

                    postFailure(
                            callback,
                            "No Rejection Data found for: "
                                    + cleanNumber
                    );

                } else {

                    Log.d(TAG,
                            "Total Rejected Items Loaded: "
                                    + itemList.size()
                    );

                    postSuccess(callback, itemList);
                }

            } catch (ClassNotFoundException e) {

                Log.e(TAG, "JDBC Driver Error", e);

                postFailure(
                        callback,
                        "Database driver error."
                );

            } catch (SQLException e) {

                Log.e(TAG, "SQL Query Error", e);

                postFailure(
                        callback,
                        "Database query error: "
                                + e.getMessage()
                );

            } catch (Exception e) {

                Log.e(TAG, "General Error", e);

                postFailure(
                        callback,
                        "Error fetching IQC data: "
                                + e.getMessage()
                );
            }
        });
    }

    // ==========================================
    // SUCCESS CALLBACK
    // ==========================================

    private static void postSuccess(
            final IqcDataCallback callback,
            final List<IqcItem> items
    ) {

        if (callback == null) return;

        mainHandler.post(() ->
                callback.onSuccess(items)
        );
    }

    // ==========================================
    // FAILURE CALLBACK
    // ==========================================

    private static void postFailure(
            final IqcDataCallback callback,
            final String errorMessage
    ) {

        if (callback == null) return;

        mainHandler.post(() ->
                callback.onFailure(errorMessage)
        );
    }
}
