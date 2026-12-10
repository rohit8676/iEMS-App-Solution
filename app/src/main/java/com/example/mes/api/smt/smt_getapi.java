package com.example.mes.api.smt;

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

public class smt_getapi {

    private static final String TAG = "smt_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class SmtItem {
        private final String itemCode;
        private final String itemName;
        private final String uom;

        private boolean isSelected = false;
        private boolean isSerialized = false;
        private double rejectionQty = 1.0;
        private List<String> serialNumbers = new ArrayList<>();

        public SmtItem(String itemCode, String itemName, String uom) {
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
        public void setSerialized(boolean isSerialized) { this.isSerialized = isSerialized; }

        public double getRejectionQty() { return rejectionQty; }
        public void setRejectionQty(double rejectionQty) { this.rejectionQty = rejectionQty; }

        public List<String> getSerialNumbers() { return serialNumbers; }
        public void setSerialNumbers(List<String> serialNumbers) { this.serialNumbers = serialNumbers; }
    }

    public static class SmtRejectionData {
        private final String reqNo;
        private final String reqDate;
        private final String bomCode;
        private final String partNumber;
        private final String targetPcbQty;
        private final List<SmtItem> items;

        public SmtRejectionData(String reqNo, String reqDate, String bomCode, String partNumber, String targetPcbQty, List<SmtItem> items) {
            this.reqNo = reqNo != null ? reqNo.trim() : "";
            this.reqDate = reqDate != null ? reqDate.trim() : "N/A";
            this.bomCode = bomCode != null ? bomCode.trim() : "N/A";
            this.partNumber = partNumber != null ? partNumber.trim() : "N/A";
            this.targetPcbQty = targetPcbQty != null ? targetPcbQty.trim() : "0";
            this.items = items != null ? items : new ArrayList<>();
        }

        public String getReqNo() { return reqNo; }
        public String getReqDate() { return reqDate; }
        public String getBomCode() { return bomCode; }
        public String getPartNumber() { return partNumber; }
        public String getTargetPcbQty() { return targetPcbQty; }
        public List<SmtItem> getItems() { return items; }
    }

    public interface SmtDataCallback {
        void onSuccess(SmtRejectionData rejectionData);
        void onFailure(String errorMessage);
    }

    public static void fetchSmtRequisitionData(final String scannedReqNo, final String processName, final SmtDataCallback callback) {
        final String cleanReqNo = scannedReqNo != null ? scannedReqNo.trim() : "";

        if (cleanReqNo.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid Requisition No (req_no)."));
            return;
        }

        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;
            List<SmtItem> items = new ArrayList<>();

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to establish database connection."));
                    return;
                }

                // Removed header duplicate check on req_no so that saved requisitions can still be loaded successfully.

                // 1. Fetch Header Details from ve_rm_requisitions
                String headerQuery = "SELECT TOP 1 [req_no], [req_date], [bom_code], [part_number], [target_pcb_qty] " +
                        "FROM [iEMS].[dbo].[ve_rm_requisitions] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?)))";

                String reqDate = "N/A";
                String bomCode = "N/A";
                String partNumber = "N/A";
                String targetPcbQty = "0";

                try (PreparedStatement headerStmt = connection.prepareStatement(headerQuery)) {
                    headerStmt.setString(1, cleanReqNo);
                    try (ResultSet headerRs = headerStmt.executeQuery()) {
                        if (headerRs.next()) {
                            reqDate = getResultSetString(headerRs, "req_date");
                            bomCode = getResultSetString(headerRs, "bom_code");
                            partNumber = getResultSetString(headerRs, "part_number");
                            targetPcbQty = getResultSetString(headerRs, "target_pcb_qty");
                        }
                    }
                }

                // 2. Fetch Requisition Items from ve_rm_requisition_items
                String query = "SELECT i.[item_code], i.[item_name], i.[uom] " +
                        "FROM [iEMS].[dbo].[ve_rm_requisitions] r " +
                        "INNER JOIN [iEMS].[dbo].[ve_rm_requisition_items] i ON r.[id] = i.[req_id] " +
                        "WHERE LOWER(RTRIM(LTRIM(r.[req_no]))) = LOWER(RTRIM(LTRIM(?)))";

                try {
                    statement = connection.prepareStatement(query);
                    statement.setString(1, cleanReqNo);
                    resultSet = statement.executeQuery();
                } catch (SQLException e) {
                    Log.w(TAG, "Query with uom failed, trying fallback: " + e.getMessage());
                    String fallbackQuery = "SELECT i.[item_code], i.[item_name] " +
                            "FROM [iEMS].[dbo].[ve_rm_requisitions] r " +
                            "INNER JOIN [iEMS].[dbo].[ve_rm_requisition_items] i ON r.[id] = i.[req_id] " +
                            "WHERE LOWER(RTRIM(LTRIM(r.[req_no]))) = LOWER(RTRIM(LTRIM(?)))";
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

                    items.add(new SmtItem(itemCode, itemName, uom));
                }

                SmtRejectionData rejectionData = new SmtRejectionData(
                        cleanReqNo, reqDate, bomCode, partNumber, targetPcbQty, items
                );

                mainHandler.post(() -> callback.onSuccess(rejectionData));

            } catch (Exception e) {
                Log.e(TAG, "Error fetching SMT requisition data: ", e);
                mainHandler.post(() -> callback.onFailure("Error fetching SMT data: " + e.getMessage()));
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
