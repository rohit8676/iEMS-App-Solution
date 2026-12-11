package com.example.mes.api.smt;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class smt_production_getapi {

    private static final String TAG = "smt_production_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class ProductionData {
        private final String reqNo;
        private final String reqDate;
        private final String bomCode;
        private final String partNumber;
        private final String targetPcbQty;
        private final String okQty;
        private final String ngQty;

        public ProductionData(String reqNo, String reqDate, String bomCode, String partNumber, String targetPcbQty, String okQty, String ngQty) {
            this.reqNo = reqNo != null ? reqNo.trim() : "";
            this.reqDate = reqDate != null ? reqDate.trim() : "N/A";
            this.bomCode = bomCode != null ? bomCode.trim() : "N/A";
            this.partNumber = partNumber != null ? partNumber.trim() : "N/A";
            this.targetPcbQty = targetPcbQty != null ? targetPcbQty.trim() : "0";
            this.okQty = okQty != null ? okQty.trim() : "0";
            this.ngQty = ngQty != null ? ngQty.trim() : "0";
        }

        public String getReqNo() { return reqNo; }
        public String getReqDate() { return reqDate; }
        public String getBomCode() { return bomCode; }
        public String getPartNumber() { return partNumber; }
        public String getTargetPcbQty() { return targetPcbQty; }
        public String getOkQty() { return okQty; }
        public String getNgQty() { return ngQty; }
    }

    public interface ProductionDataCallback {
        void onSuccess(ProductionData data);
        void onFailure(String errorMessage);
    }

    public static void fetchProductionData(final String scannedReqNo, final String processName, final ProductionDataCallback callback) {
        final String cleanReqNo = scannedReqNo != null ? scannedReqNo.trim() : "";
        final String cleanProcess = processName != null ? processName.trim() : "Acq-PCB";

        if (cleanReqNo.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid Requisition No (req_no)."));
            return;
        }

        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to establish database connection."));
                    return;
                }

                // 1. Fetch Header details from ve_rm_requisitions
                String query = "SELECT TOP 1 [req_no], [req_date], [bom_code], [part_number], [target_pcb_qty] " +
                        "FROM [iEMS].[dbo].[ve_rm_requisitions] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?)))";

                statement = connection.prepareStatement(query);
                statement.setString(1, cleanReqNo);
                resultSet = statement.executeQuery();

                if (resultSet.next()) {
                    String reqNo = resultSet.getString("req_no");
                    String reqDate = resultSet.getString("req_date");
                    String bomCode = resultSet.getString("bom_code");
                    String partNumber = resultSet.getString("part_number");
                    String targetPcbQty = resultSet.getString("target_pcb_qty");

                    // 2. Query OK and NG counts from ve_smt_production_items & ve_smt_production for this process
                    int okCount = 0;
                    int ngCount = 0;

                    String countSql = "SELECT " +
                            "SUM(CASE WHEN LOWER(RTRIM(LTRIM(i.[status]))) = 'ok' THEN 1 ELSE 0 END) AS ok_cnt, " +
                            "SUM(CASE WHEN LOWER(RTRIM(LTRIM(i.[status]))) = 'ng' THEN 1 ELSE 0 END) AS ng_cnt " +
                            "FROM [iEMS].[dbo].[ve_smt_production_items] i " +
                            "INNER JOIN [iEMS].[dbo].[ve_smt_production] h ON i.[production_id] = h.[id] " +
                            "WHERE LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                            "  AND LOWER(RTRIM(LTRIM(h.[process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                    try (PreparedStatement countStmt = connection.prepareStatement(countSql)) {
                        countStmt.setString(1, cleanReqNo);
                        countStmt.setString(2, cleanProcess);
                        try (ResultSet rsCount = countStmt.executeQuery()) {
                            if (rsCount.next()) {
                                okCount = rsCount.getInt("ok_cnt");
                                ngCount = rsCount.getInt("ng_cnt");
                            }
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "Could not fetch OK/NG counts: " + e.getMessage());
                    }

                    ProductionData data = new ProductionData(
                            reqNo != null ? reqNo : cleanReqNo,
                            reqDate != null ? reqDate : "N/A",
                            bomCode != null ? bomCode : "N/A",
                            partNumber != null ? partNumber : "N/A",
                            targetPcbQty != null ? targetPcbQty : "0",
                            String.valueOf(okCount),
                            String.valueOf(ngCount)
                    );

                    mainHandler.post(() -> callback.onSuccess(data));
                } else {
                    mainHandler.post(() -> callback.onFailure("No requisition record found in ve_rm_requisitions for req_no: " + cleanReqNo));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching SMT Production data from ve_rm_requisitions: ", e);
                mainHandler.post(() -> callback.onFailure("Error fetching SMT Production data: " + e.getMessage()));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {}
        }
    }
}
