package com.example.mes.api.iqc;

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

public class IqcApi_postdata {

    private static final String TAG = "IqcApi_postdata";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void postIqcRejectionData(
            final String scannedNumber,
            final String createdBy,
            final List<IqcApi.IqcItem> items,
            final PostCallback callback
    ) {
        if (scannedNumber == null || scannedNumber.trim().isEmpty()) {
            postFailure(callback, "Scanned number is invalid.");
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

                // 1. Ensure destination tables ve_iqc_rejection and ve_iqc_rejection_item exist (in auto-commit mode)
                connection.setAutoCommit(true);
                ensureTablesExist(connection);

                final String cleanScannedNo = scannedNumber.trim();

                // 2a. Validate duplicate in ve_iqc_rejection (Header Table)
                String checkHeaderSql = "SELECT TOP 1 [id], [iqc_no], [inward_no], [created_by] " +
                        "FROM [iEMS].[dbo].[ve_iqc_rejection] " +
                        "WHERE LOWER(RTRIM(LTRIM([iqc_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "   OR LOWER(RTRIM(LTRIM([inward_no]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement stmtHeader = connection.prepareStatement(checkHeaderSql)) {
                    stmtHeader.setString(1, cleanScannedNo);
                    stmtHeader.setString(2, cleanScannedNo);
                    try (ResultSet rsHeader = stmtHeader.executeQuery()) {
                        if (rsHeader.next()) {
                            String user = rsHeader.getString("created_by");
                            String userSuffix = (user != null && !user.trim().isEmpty()) ? " by user '" + user.trim() + "'" : "";
                            postFailure(callback, "Duplicate Entry! Rejection data for IQC/Inward No '" + cleanScannedNo + "' has already been saved" + userSuffix + ".");
                            return; // Block duplicate!
                        }
                    }
                }

                // 2b. Validate duplicate in ve_iqc_rejection_item (Detail Table)
                String checkItemSql = "SELECT TOP 1 [id], [iqc_no], [item_code] " +
                        "FROM [iEMS].[dbo].[ve_iqc_rejection_item] " +
                        "WHERE LOWER(RTRIM(LTRIM([iqc_no]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement stmtItem = connection.prepareStatement(checkItemSql)) {
                    stmtItem.setString(1, cleanScannedNo);
                    try (ResultSet rsItem = stmtItem.executeQuery()) {
                        if (rsItem.next()) {
                            postFailure(callback, "Duplicate Entry! Rejection items for IQC/Inward No '" + cleanScannedNo + "' have already been saved.");
                            return; // Block duplicate!
                        }
                    }
                }

                // 2c. Validate duplicate Serial Numbers in ve_iqc_rejection_item
                String checkSerialSql = "SELECT TOP 1 [item_code], [serial_numbers] " +
                        "FROM [iEMS].[dbo].[ve_iqc_rejection_item] " +
                        "WHERE [serial_numbers] = ?";

                try (PreparedStatement stmtSerial = connection.prepareStatement(checkSerialSql)) {
                    for (IqcApi.IqcItem item : items) {
                        if (item.isSerialized() && item.getSerialNumbers() != null) {
                            for (String sn : item.getSerialNumbers()) {
                                if (sn != null && !sn.trim().isEmpty()) {
                                    stmtSerial.setString(1, sn.trim());
                                    try (ResultSet rsSerial = stmtSerial.executeQuery()) {
                                        if (rsSerial.next()) {
                                            String existingItem = rsSerial.getString("item_code");
                                            postFailure(callback, "Duplicate Serial Number! Serial '" + sn.trim() + "' (Item: " + existingItem + ") has already been saved in IQC rejection.");
                                            return; // Block duplicate!
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Start database transaction for saving rejection data
                connection.setAutoCommit(false);

                // 4. Insert into ve_iqc_rejection (Header Table)
                String insertHeaderSql = "INSERT INTO [iEMS].[dbo].[ve_iqc_rejection] " +
                        "([iqc_no], [inward_no], [created_by], [created_at]) " +
                        "OUTPUT INSERTED.id " +
                        "VALUES (?, ?, ?, GETDATE())";

                int rejectionId = -1;
                try (PreparedStatement headerStmt = connection.prepareStatement(insertHeaderSql)) {
                    headerStmt.setString(1, cleanScannedNo);
                    headerStmt.setString(2, cleanScannedNo);
                    headerStmt.setString(3, createdBy != null ? createdBy : "System");

                    try (ResultSet rs = headerStmt.executeQuery()) {
                        if (rs.next()) {
                            rejectionId = rs.getInt(1);
                        }
                    }
                }

                // Fallback method if OUTPUT INSERTED.id is restricted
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
                    postFailure(callback, "Failed to generate Rejection ID.");
                    return;
                }

                Log.d(TAG, "Created ve_iqc_rejection Header ID: " + rejectionId);

                // 5. Insert child items into ve_iqc_rejection_item (Detail Table)
                // If item is serialized, store each serial number in a separate record/row.
                String insertItemSql = "INSERT INTO [iEMS].[dbo].[ve_iqc_rejection_item] " +
                        "([rejection_id], [iqc_no], [item_code], [item_name], [rejected_qty], " +
                        "[serialization_type], [serial_numbers], [uom], [created_at]) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, GETDATE())";

                try (PreparedStatement itemStmt = connection.prepareStatement(insertItemSql)) {
                    for (IqcApi.IqcItem item : items) {
                        if (item.isSerialized() && item.getSerialNumbers() != null && !item.getSerialNumbers().isEmpty()) {
                            for (String sn : item.getSerialNumbers()) {
                                if (sn != null && !sn.trim().isEmpty()) {
                                    itemStmt.setInt(1, rejectionId);
                                    itemStmt.setString(2, cleanScannedNo);
                                    itemStmt.setString(3, item.getItemCode());
                                    itemStmt.setString(4, item.getItemName());
                                    itemStmt.setDouble(5, item.getRejectedQty());
                                    itemStmt.setString(6, "Serialized");
                                    itemStmt.setString(7, sn.trim());
                                    itemStmt.setString(8, item.getUom());
                                    itemStmt.addBatch();
                                }
                            }
                        } else {
                            itemStmt.setInt(1, rejectionId);
                            itemStmt.setString(2, cleanScannedNo);
                            itemStmt.setString(3, item.getItemCode());
                            itemStmt.setString(4, item.getItemName());
                            itemStmt.setDouble(5, item.getRejectedQty());
                            itemStmt.setString(6, "Non-Serialized");
                            itemStmt.setString(7, null);
                            itemStmt.setString(8, item.getUom());
                            itemStmt.addBatch();
                        }
                    }
                    itemStmt.executeBatch();
                }

                connection.commit(); // Commit transaction
                Log.d(TAG, "Successfully saved IQC Rejection Data to ve_iqc_rejection & ve_iqc_rejection_item for: " + cleanScannedNo);
                postSuccess(callback, "IQC Rejection Data Saved Successfully into ve_iqc_rejection!");

            } catch (ClassNotFoundException e) {
                Log.e(TAG, "JDBC Driver Error", e);
                rollbackQuietly(connection);
                postFailure(callback, "Database driver error: " + e.getMessage());
            } catch (SQLException e) {
                Log.e(TAG, "SQL Error while posting IQC Rejection Data", e);
                rollbackQuietly(connection);
                postFailure(callback, "Database error: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "General Error", e);
                rollbackQuietly(connection);
                postFailure(callback, "Error posting data: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createHeaderTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_iqc_rejection]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_iqc_rejection] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [iqc_no] NVARCHAR(100) NULL, " +
                "    [inward_no] NVARCHAR(100) NULL, " +
                "    [created_by] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    [remarks] NVARCHAR(500) NULL " +
                "); " +
                "END";

        String createItemTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_iqc_rejection_item]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_iqc_rejection_item] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [rejection_id] INT NULL, " +
                "    [iqc_no] NVARCHAR(100) NULL, " +
                "    [item_code] NVARCHAR(100) NULL, " +
                "    [item_name] NVARCHAR(255) NULL, " +
                "    [rejected_qty] DECIMAL(18,2) NULL, " +
                "    [serialization_type] NVARCHAR(50) NULL, " +
                "    [serial_numbers] NVARCHAR(MAX) NULL, " +
                "    [uom] NVARCHAR(50) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    FOREIGN KEY ([rejection_id]) REFERENCES [dbo].[ve_iqc_rejection]([id]) ON DELETE CASCADE " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createHeaderTableSql);
            stmt.executeUpdate(createItemTableSql);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        if (connection != null) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
            }
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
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
