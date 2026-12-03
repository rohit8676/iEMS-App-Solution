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
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class smt_postapi {

    private static final String TAG = "smt_postapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void postSmtRejectionData(
            final String scannedReqNo,
            final String processName,
            final String createdBy,
            final List<smt_getapi.SmtItem> items,
            final PostCallback callback
    ) {
        if (scannedReqNo == null || scannedReqNo.trim().isEmpty()) {
            postFailure(callback, "Requisition number is invalid.");
            return;
        }

        if (items == null || items.isEmpty()) {
            postFailure(callback, "No items available to post.");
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

                // 1. Ensure tables exist
                connection.setAutoCommit(true);
                ensureTablesExist(connection);

                final String cleanReqNo = scannedReqNo.trim();

                // 2a. Validate duplicate in ve_smt_rejection for the same process
                String checkHeaderSql = "SELECT TOP 1 [id], [req_no] " +
                        "FROM [iEMS].[dbo].[ve_smt_rejection] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "  AND LOWER(RTRIM(LTRIM([process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                String currentProcess = processName != null ? processName : "SPI";

                try (PreparedStatement stmtHeader = connection.prepareStatement(checkHeaderSql)) {
                    stmtHeader.setString(1, cleanReqNo);
                    stmtHeader.setString(2, currentProcess);
                    try (ResultSet rsHeader = stmtHeader.executeQuery()) {
                        if (rsHeader.next()) {
                            postFailure(callback, "Duplicate Entry! Rejection data for Requisition No '" + cleanReqNo + "' has already been saved for process '" + currentProcess + "'.");
                            return;
                        }
                    }
                }

                // 2b. Validate duplicate Serial Numbers in ve_smt_rejection_items for the same process
                String checkSerialSql = "SELECT TOP 1 i.[item_code], i.[serial_numbers] " +
                        "FROM [iEMS].[dbo].[ve_smt_rejection_items] i " +
                        "INNER JOIN [iEMS].[dbo].[ve_smt_rejection] h ON i.[rejection_id] = h.[id] " +
                        "WHERE i.[serial_numbers] = ? " +
                        "  AND LOWER(RTRIM(LTRIM(h.[process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement stmtSerial = connection.prepareStatement(checkSerialSql)) {
                    for (smt_getapi.SmtItem item : items) {
                        if (item.isSerialized() && item.getSerialNumbers() != null) {
                            for (String sn : item.getSerialNumbers()) {
                                if (sn != null && !sn.trim().isEmpty()) {
                                    stmtSerial.setString(1, sn.trim());
                                    stmtSerial.setString(2, currentProcess);
                                    try (ResultSet rsSerial = stmtSerial.executeQuery()) {
                                        if (rsSerial.next()) {
                                            String existingItem = rsSerial.getString("item_code");
                                            postFailure(callback, "Duplicate Serial Number! Serial '" + sn.trim() + "' (Item: " + existingItem + ") has already been saved in SMT rejection for process '" + currentProcess + "'.");
                                            return;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Start database transaction
                connection.setAutoCommit(false);

                // 4. Insert into ve_smt_rejection (Header Table)
                String insertHeaderSql = "INSERT INTO [iEMS].[dbo].[ve_smt_rejection] " +
                        "([req_no], [process_name], [created_by], [created_at]) " +
                        "OUTPUT INSERTED.id " +
                        "VALUES (?, ?, ?, GETDATE())";

                int rejectionId = -1;
                try (PreparedStatement headerStmt = connection.prepareStatement(insertHeaderSql)) {
                    headerStmt.setString(1, cleanReqNo);
                    headerStmt.setString(2, processName != null ? processName : "SPI");
                    headerStmt.setString(3, createdBy != null ? createdBy : "System");

                    try (ResultSet rs = headerStmt.executeQuery()) {
                        if (rs.next()) {
                            rejectionId = rs.getInt(1);
                        }
                    }
                }

                if (rejectionId <= 0) {
                    try (Statement idStmt = connection.createStatement();
                         ResultSet rsId = idStmt.executeQuery("SELECT SCOPE_IDENTITY()")) {
                        if (rsId.next()) {
                            rejectionId = rsId.getInt(1);
                        }
                    }
                }

                if (rejectionId <= 0) {
                    connection.rollback();
                    postFailure(callback, "Failed to generate SMT Rejection ID.");
                    return;
                }

                Log.d(TAG, "Created ve_smt_rejection Header ID: " + rejectionId);

                // 5. Insert child items into ve_smt_rejection_items (Detail Table)
                String insertItemSql = "INSERT INTO [iEMS].[dbo].[ve_smt_rejection_items] " +
                        "([rejection_id], [req_no], [item_code], [item_name], [rejection_qty], " +
                        "[serialization_type], [serial_numbers], [uom], [created_at]) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, GETDATE())";

                try (PreparedStatement itemStmt = connection.prepareStatement(insertItemSql)) {
                    for (smt_getapi.SmtItem item : items) {
                        if (item.isSerialized() && item.getSerialNumbers() != null && !item.getSerialNumbers().isEmpty()) {
                            for (String sn : item.getSerialNumbers()) {
                                if (sn != null && !sn.trim().isEmpty()) {
                                    itemStmt.setInt(1, rejectionId);
                                    itemStmt.setString(2, cleanReqNo);
                                    itemStmt.setString(3, item.getItemCode());
                                    itemStmt.setString(4, item.getItemName());
                                    itemStmt.setDouble(5, item.getRejectionQty());
                                    itemStmt.setString(6, "Serialized");
                                    itemStmt.setString(7, sn.trim());
                                    itemStmt.setString(8, item.getUom());
                                    itemStmt.addBatch();
                                }
                            }
                        } else {
                            itemStmt.setInt(1, rejectionId);
                            itemStmt.setString(2, cleanReqNo);
                            itemStmt.setString(3, item.getItemCode());
                            itemStmt.setString(4, item.getItemName());
                            itemStmt.setDouble(5, item.getRejectionQty());
                            itemStmt.setString(6, "Non-Serialized");
                            itemStmt.setString(7, null);
                            itemStmt.setString(8, item.getUom());
                            itemStmt.addBatch();
                        }
                    }
                    itemStmt.executeBatch();
                }

                connection.commit();
                Log.d(TAG, "Successfully saved SMT Rejection Data to ve_smt_rejection & ve_smt_rejection_items for: " + cleanReqNo);
                postSuccess(callback, "SMT Rejection Data Saved Successfully into ve_smt_rejection!");

            } catch (Exception e) {
                Log.e(TAG, "SQL Error while posting SMT Rejection Data", e);
                rollbackQuietly(connection);
                postFailure(callback, "Database error: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createHeaderTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_smt_rejection]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_smt_rejection] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [process_name] NVARCHAR(100) NULL, " +
                "    [created_by] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE() " +
                "); " +
                "END";

        String createItemTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_smt_rejection_items]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_smt_rejection_items] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [rejection_id] INT NULL, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [item_code] NVARCHAR(100) NULL, " +
                "    [item_name] NVARCHAR(255) NULL, " +
                "    [rejection_qty] DECIMAL(18,2) NULL, " +
                "    [serialization_type] NVARCHAR(50) NULL, " +
                "    [serial_numbers] NVARCHAR(MAX) NULL, " +
                "    [uom] NVARCHAR(50) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    FOREIGN KEY ([rejection_id]) REFERENCES [dbo].[ve_smt_rejection]([id]) ON DELETE CASCADE " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createHeaderTableSql);
            stmt.executeUpdate(createItemTableSql);
        }

        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_smt_rejection_items] ADD [uom] NVARCHAR(50) NULL");
        } catch (SQLException ignored) {
            // Column already exists
        }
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
