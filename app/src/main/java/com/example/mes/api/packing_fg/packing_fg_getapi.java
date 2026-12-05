package com.example.mes.api.packing_fg;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class packing_fg_getapi {

    private static final String TAG = "packing_fg_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class PdiInspectionItem {
        private final int id;
        private final String pdiNo;
        private final String pdiDate;
        private final int reqId;
        private final String reqNo;
        private final int poId;
        private final String poNumber;
        private final String partNumber;
        private final String customerCode;
        private final double passedQty;
        private final double rejectedQty;

        public PdiInspectionItem(
                int id,
                String pdiNo,
                String pdiDate,
                int reqId,
                String reqNo,
                int poId,
                String poNumber,
                String partNumber,
                String customerCode,
                double passedQty,
                double rejectedQty
        ) {
            this.id = id;
            this.pdiNo = pdiNo != null ? pdiNo.trim() : "N/A";
            this.pdiDate = pdiDate != null ? pdiDate.trim() : "";
            this.reqId = reqId;
            this.reqNo = reqNo != null ? reqNo.trim() : "N/A";
            this.poId = poId;
            this.poNumber = poNumber != null ? poNumber.trim() : "N/A";
            this.partNumber = partNumber != null ? partNumber.trim() : "N/A";
            this.customerCode = customerCode != null ? customerCode.trim() : "N/A";
            this.passedQty = passedQty;
            this.rejectedQty = rejectedQty;
        }

        public int getId() { return id; }
        public String getPdiNo() { return pdiNo; }
        public String getPdiDate() { return pdiDate; }
        public int getReqId() { return reqId; }
        public String getReqNo() { return reqNo; }
        public int getPoId() { return poId; }
        public String getPoNumber() { return poNumber; }
        public String getPartNumber() { return partNumber; }
        public String getCustomerCode() { return customerCode; }
        public double getPassedQty() { return passedQty; }
        public double getRejectedQty() { return rejectedQty; }
    }

    public static class BinItem {
        private final String binCode;
        private final String binName;
        private final double capacityPcs;
        private final double currentQty;

        public BinItem(String binCode, String binName, double capacityPcs, double currentQty) {
            this.binCode = binCode != null ? binCode.trim() : "N/A";
            this.binName = binName != null ? binName.trim() : this.binCode;
            this.capacityPcs = capacityPcs;
            this.currentQty = currentQty;
        }

        public String getBinCode() { return binCode; }
        public String getBinName() { return binName; }
        public double getCapacityPcs() { return capacityPcs; }
        public double getCurrentQty() { return currentQty; }
        public double getAvailableQty() { return Math.max(0, capacityPcs - currentQty); }

        @Override
        public String toString() {
            return binCode + " - " + binName + " (Avl: " + (int)getAvailableQty() + " / Cap: " + (int)capacityPcs + ")";
        }
    }

    public interface PdiDataCallback {
        void onSuccess(PdiInspectionItem item);
        void onFailure(String errorMessage);
    }

    public static class BinListCallback {
        public void onSuccess(List<BinItem> bins) {}
        public void onSuccessStrings(List<String> binStrings) {}
        public void onFailure(String errorMessage) {}
    }

    public static void fetchAvailableBins(final BinListCallback callback) {
        executor.execute(() -> {
            List<BinItem> binItems = new ArrayList<>();
            List<String> binStrings = new ArrayList<>();

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to connect to database."));
                    return;
                }

                ensureTablesExist(connection);

                String query = "SELECT [bin_code], [bin_name], [capacity_pcs], [current_qty] " +
                        "FROM [iEMS].[dbo].[ve_bins] " +
                        "WHERE LOWER(RTRIM(LTRIM([status]))) = 'active' " +
                        "  AND (LOWER(RTRIM(LTRIM([current_status]))) = 'available' OR [current_status] IS NULL)";

                try (Statement stmt = connection.createStatement();
                     ResultSet rs = stmt.executeQuery(query)) {
                    while (rs.next()) {
                        String binCode = rs.getString("bin_code");
                        String binName = rs.getString("bin_name");
                        double capacity = rs.getDouble("capacity_pcs");
                        double currentQty = rs.getDouble("current_qty");

                        BinItem bin = new BinItem(binCode, binName, capacity, currentQty);
                        binItems.add(bin);
                        binStrings.add(bin.toString());
                    }
                }

                mainHandler.post(() -> {
                    callback.onSuccess(binItems);
                    callback.onSuccessStrings(binStrings);
                });

            } catch (Exception e) {
                Log.e(TAG, "Error fetching available bins", e);
                mainHandler.post(() -> callback.onFailure("Error fetching bins: " + e.getMessage()));
            }
        });
    }

    public static void fetchPdiInspectionData(final String scannedNo, final PdiDataCallback callback) {
        final String cleanNo = scannedNo != null ? scannedNo.trim() : "";
        if (cleanNo.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid PDI No or Requisition No."));
            return;
        }

        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to connect to database."));
                    return;
                }

                ensureTablesExist(connection);

                String query = "SELECT TOP 1 [id], [pdi_no], [pdi_date], [req_id], [req_no], [po_id], [po_number], [part_number], [customer_code], [passed_qty], [rejected_qty] " +
                        "FROM [iEMS].[dbo].[ve_pdi_inspections] " +
                        "WHERE LOWER(RTRIM(LTRIM([pdi_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "   OR LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?)))";

                statement = connection.prepareStatement(query);
                statement.setString(1, cleanNo);
                statement.setString(2, cleanNo);
                resultSet = statement.executeQuery();

                if (resultSet.next()) {
                    int id = resultSet.getInt("id");
                    String pdiNo = resultSet.getString("pdi_no");
                    String pdiDate = resultSet.getString("pdi_date");
                    int reqId = resultSet.getInt("req_id");
                    String reqNo = resultSet.getString("req_no");
                    int poId = resultSet.getInt("po_id");
                    String poNumber = resultSet.getString("po_number");
                    String partNumber = resultSet.getString("part_number");
                    String customerCode = resultSet.getString("customer_code");
                    double passedQty = resultSet.getDouble("passed_qty");
                    double rejectedQty = resultSet.getDouble("rejected_qty");

                    PdiInspectionItem item = new PdiInspectionItem(
                            id, pdiNo, pdiDate, reqId, reqNo, poId, poNumber, partNumber, customerCode, passedQty, rejectedQty
                    );

                    mainHandler.post(() -> callback.onSuccess(item));
                } else {
                    mainHandler.post(() -> callback.onFailure("No PDI inspection record found for: " + cleanNo));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching PDI inspection data", e);
                mainHandler.post(() -> callback.onFailure("Error fetching PDI data: " + e.getMessage()));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createPdiTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_pdi_inspections]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_pdi_inspections] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [pdi_no] NVARCHAR(100) NULL, " +
                "    [pdi_date] DATETIME DEFAULT GETDATE(), " +
                "    [req_id] INT NULL, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [po_id] INT NULL, " +
                "    [po_number] NVARCHAR(100) NULL, " +
                "    [part_number] NVARCHAR(100) NULL, " +
                "    [customer_code] NVARCHAR(100) NULL, " +
                "    [passed_qty] DECIMAL(18,2) NULL, " +
                "    [rejected_qty] DECIMAL(18,2) NULL " +
                "); " +
                "END";

        String createBinsTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_bins]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_bins] ( " +
                "    [bin_code] NVARCHAR(100) PRIMARY KEY, " +
                "    [bin_name] NVARCHAR(100) NULL, " +
                "    [bin_type] NVARCHAR(50) NULL, " +
                "    [customer_code] NVARCHAR(100) NULL, " +
                "    [capacity_pcs] DECIMAL(18,2) NULL, " +
                "    [current_status] NVARCHAR(50) DEFAULT 'Available', " +
                "    [current_location] NVARCHAR(100) NULL, " +
                "    [current_part_number] NVARCHAR(100) NULL, " +
                "    [current_qty] DECIMAL(18,2) DEFAULT 0, " +
                "    [status] NVARCHAR(50) DEFAULT 'active', " +
                "    [updated_at] DATETIME DEFAULT GETDATE() " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createPdiTableSql);
            stmt.executeUpdate(createBinsTableSql);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {}
        }
    }
}
