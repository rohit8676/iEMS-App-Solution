package com.example.mes.api.smt;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class smt_production_postapi {

    private static final String TAG = "smt_production_postapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void postSmtProductionData(
            final String scannedReqNo,
            final String reqDate,
            final String bomCode,
            final String partNumber,
            final String targetPcbQty,
            final String processName,
            final String createdBy,
            final String serialNumber,
            final String status,
            final PostCallback callback
    ) {
        if (scannedReqNo == null || scannedReqNo.trim().isEmpty()) {
            postFailure(callback, "Requisition number is invalid.");
            return;
        }

        if (serialNumber == null || serialNumber.trim().isEmpty()) {
            postFailure(callback, "Serial number is invalid.");
            return;
        }

        executor.execute(() -> {
            Connection connection = null;
            try {
                connection = DatabaseConnection.getConnection();
                if (connection == null) {
                    postFailure(callback, "Failed to connect to SQL Server database.");
                    return;
                }

                connection.setAutoCommit(true);
                ensureTablesExist(connection);

                final String cleanReqNo = scannedReqNo.trim();
                final String cleanReqDate = reqDate != null ? reqDate.trim() : "";
                final String cleanBomCode = bomCode != null ? bomCode.trim() : "";
                final String cleanPartNo = partNumber != null ? partNumber.trim() : "N/A";
                final String cleanTargetQty = targetPcbQty != null ? targetPcbQty.trim() : "0";
                final String cleanSerial = serialNumber.trim();
                final String cleanStatus = status != null ? status.trim() : "OK";
                String currentProcess = processName != null ? processName : "X-ray";

                connection.setAutoCommit(false);

                // 1. Check if header already exists in ve_smt_production for the same req_no and process_name
                String checkHeaderSql = "SELECT TOP 1 [id] " +
                        "FROM [iEMS].[dbo].[ve_smt_production] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "  AND LOWER(RTRIM(LTRIM([process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                int productionId = -1;
                try (PreparedStatement stmtHeaderCheck = connection.prepareStatement(checkHeaderSql)) {
                    stmtHeaderCheck.setString(1, cleanReqNo);
                    stmtHeaderCheck.setString(2, currentProcess);
                    try (ResultSet rsHeader = stmtHeaderCheck.executeQuery()) {
                        if (rsHeader.next()) {
                            productionId = rsHeader.getInt("id");
                        }
                    }
                }

                // 2. If header does not exist, insert new header into ve_smt_production
                if (productionId == -1) {
                    String insertHeaderSql = "INSERT INTO [iEMS].[dbo].[ve_smt_production] " +
                            "([req_no], [req_date], [bom_code], [part_number], [target_pcb_qty], [process_name], [created_by], [created_at]) " +
                            "OUTPUT INSERTED.id " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, GETDATE())";

                    try (PreparedStatement headerStmt = connection.prepareStatement(insertHeaderSql)) {
                        headerStmt.setString(1, cleanReqNo);
                        headerStmt.setString(2, cleanReqDate);
                        headerStmt.setString(3, cleanBomCode);
                        headerStmt.setString(4, cleanPartNo);
                        headerStmt.setString(5, cleanTargetQty);
                        headerStmt.setString(6, currentProcess);
                        headerStmt.setString(7, createdBy != null ? createdBy : "System");
                        try (ResultSet rs = headerStmt.executeQuery()) {
                            if (rs.next()) {
                                productionId = rs.getInt(1);
                            }
                        }
                    }
                }

                if (productionId == -1) {
                    rollbackQuietly(connection);
                    postFailure(callback, "Failed to get or create SMT Production ID.");
                    return;
                }

                // 3. Validate duplicate serial number in ve_smt_production_items for this production_id
                String checkSerialSql = "SELECT TOP 1 [id] " +
                        "FROM [iEMS].[dbo].[ve_smt_production_items] " +
                        "WHERE [production_id] = ? AND [serial_number] = ?";

                try (PreparedStatement stmtSerial = connection.prepareStatement(checkSerialSql)) {
                    stmtSerial.setInt(1, productionId);
                    stmtSerial.setString(2, cleanSerial);
                    try (ResultSet rsSerial = stmtSerial.executeQuery()) {
                        if (rsSerial.next()) {
                            rollbackQuietly(connection);
                            postFailure(callback, "Duplicate Serial Number! Serial '" + cleanSerial + "' has already been saved for this Requisition and Process.");
                            return;
                        }
                    }
                }

                // 4. Insert item into ve_smt_production_items with production_id, serial_number, and status
                String insertItemSql = "INSERT INTO [iEMS].[dbo].[ve_smt_production_items] " +
                        "([production_id], [serial_number], [status], [created_at]) " +
                        "VALUES (?, ?, ?, GETDATE())";

                try (PreparedStatement itemStmt = connection.prepareStatement(insertItemSql)) {
                    itemStmt.setInt(1, productionId);
                    itemStmt.setString(2, cleanSerial);
                    itemStmt.setString(3, cleanStatus);
                    itemStmt.executeUpdate();
                }

                connection.commit();
                postSuccess(callback, "SMT Production Serial [" + cleanSerial + " - " + cleanStatus + "] Saved Successfully!");

            } catch (Exception e) {
                rollbackQuietly(connection);
                Log.e(TAG, "SQL Error while posting SMT Production Data", e);
                postFailure(callback, "Database error: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createHeaderTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_smt_production]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_smt_production] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [req_date] NVARCHAR(100) NULL, " +
                "    [bom_code] NVARCHAR(100) NULL, " +
                "    [part_number] NVARCHAR(100) NULL, " +
                "    [target_pcb_qty] NVARCHAR(100) NULL, " +
                "    [process_name] NVARCHAR(100) NULL, " +
                "    [created_by] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE() " +
                "); " +
                "END";

        String createItemTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_smt_production_items]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_smt_production_items] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [production_id] INT NULL, " +
                "    [serial_number] NVARCHAR(100) NULL, " +
                "    [status] NVARCHAR(50) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    FOREIGN KEY ([production_id]) REFERENCES [dbo].[ve_smt_production]([id]) ON DELETE CASCADE " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createHeaderTableSql);
            stmt.executeUpdate(createItemTableSql);
        }

        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_smt_production] ADD [req_date] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_smt_production] ADD [bom_code] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_smt_production] ADD [target_pcb_qty] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_smt_production_items] ADD [status] NVARCHAR(50) NULL");
        } catch (SQLException ignored) {}
    }

    private static void rollbackQuietly(Connection connection) {
        if (connection != null) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {}
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {}
        }
    }

    private static void postSuccess(final PostCallback callback, final String message) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onSuccess(message));
    }

    private static void postFailure(final PostCallback callback, final String errorMessage) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onFailure(errorMessage));
    }
}
