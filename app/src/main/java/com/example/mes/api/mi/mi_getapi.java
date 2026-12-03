package com.example.mes.api.mi;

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

public class mi_getapi {

    private static final String TAG = "mi_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class MiItem {
        private final String itemCode;
        private final String itemName;
        private final String uom;

        private boolean isSelected = false;
        private boolean isSerialized = false;
        private double rejectionQty = 1.0;
        private List<String> serialNumbers = new ArrayList<>();

        public MiItem(String itemCode, String itemName, String uom) {
            this.itemCode = itemCode != null ? itemCode.trim() : "N/A";
            this.itemName = itemName != null ? itemName.trim() : "N/A";
            this.uom = uom != null && !uom.trim().isEmpty() ? uom.trim() : "Pcs";
        }

        public String getItemCode() { return itemCode; }
        public String getItemName() { return itemName; }
        public String getUom() { return uom; }

        public boolean isSelected() { return isSelected; }
        public void setSelected(boolean selected) { isSelected = selected; }

        public boolean isSerialized() { return isSerialized; }
        public void setSerialized(boolean serialized) { isSerialized = serialized; }

        public double getRejectionQty() { return rejectionQty; }
        public void setRejectionQty(double rejectionQty) { this.rejectionQty = rejectionQty; }

        public List<String> getSerialNumbers() { return serialNumbers; }
        public void setSerialNumbers(List<String> serialNumbers) { this.serialNumbers = serialNumbers; }
    }

    public interface MiDataCallback {
        void onSuccess(List<MiItem> items);
        void onFailure(String errorMessage);
    }

    public static void fetchMiRequisitionData(final String scannedReqNo, final String processName, final MiDataCallback callback) {
        final String cleanReqNo = scannedReqNo != null ? scannedReqNo.trim() : "";
        final String cleanProcess = processName != null ? processName.trim() : "AOI";

        if (cleanReqNo.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid Requisition No (req_no)."));
            return;
        }

        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;
            List<MiItem> items = new ArrayList<>();

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to establish database connection."));
                    return;
                }

                // Validate if already saved in ve_mi_rejection for same req_no and process_name
                String checkExistingSql = "SELECT TOP 1 [id] FROM [iEMS].[dbo].[ve_mi_rejection] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "  AND LOWER(RTRIM(LTRIM([process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement checkStmt = connection.prepareStatement(checkExistingSql)) {
                    checkStmt.setString(1, cleanReqNo);
                    checkStmt.setString(2, cleanProcess);
                    try (ResultSet checkRs = checkStmt.executeQuery()) {
                        if (checkRs.next()) {
                            mainHandler.post(() -> callback.onFailure("Duplicate Entry! Requisition No '" + cleanReqNo + "' has already been saved for MI process '" + cleanProcess + "'."));
                            return;
                        }
                    }
                } catch (SQLException ignored) {
                    // Table might not exist yet; will be created on post
                }

                String query = "SELECT i.[item_code], i.[item_name], i.[uom] " +
                        "FROM [iEMS].[dbo].[ve_rm_requisitions] r " +
                        "INNER JOIN [iEMS].[dbo].[ve_rm_requisition_items] i ON r.[id] = i.[req_id] " +
                        "WHERE r.[req_no] = ?";

                try {
                    statement = connection.prepareStatement(query);
                    statement.setString(1, cleanReqNo);
                    resultSet = statement.executeQuery();
                } catch (SQLException e) {
                    Log.w(TAG, "Query with uom failed, trying fallback: " + e.getMessage());
                    String fallbackQuery = "SELECT i.[item_code], i.[item_name] " +
                            "FROM [iEMS].[dbo].[ve_rm_requisitions] r " +
                            "INNER JOIN [iEMS].[dbo].[ve_rm_requisition_items] i ON r.[id] = i.[req_id] " +
                            "WHERE r.[req_no] = ?";
                    statement = connection.prepareStatement(fallbackQuery);
                    statement.setString(1, cleanReqNo);
                    resultSet = statement.executeQuery();
                }

                while (resultSet.next()) {
                    String itemCode = getResultSetString(resultSet, "item_code");
                    String itemName = getResultSetString(resultSet, "item_name");
                    String uom = "Pcs";
                    try {
                        uom = getResultSetString(resultSet, "uom");
                    } catch (Exception ignored) {}

                    items.add(new MiItem(itemCode, itemName, uom));
                }

                if (!items.isEmpty()) {
                    mainHandler.post(() -> callback.onSuccess(items));
                } else {
                    mainHandler.post(() -> callback.onFailure("No requisition items found for req_no: " + cleanReqNo));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching MI requisition data: ", e);
                mainHandler.post(() -> callback.onFailure("Error fetching MI data: " + e.getMessage()));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static String getResultSetString(ResultSet rs, String columnName) {
        try {
            String val = rs.getString(columnName);
            if (val != null && !val.trim().isEmpty()) {
                return val.trim();
            }
        } catch (Exception ignored) {}
        return "N/A";
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {}
        }
    }
}
