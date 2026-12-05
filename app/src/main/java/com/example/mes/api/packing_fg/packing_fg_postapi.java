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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class packing_fg_postapi {

    private static final String TAG = "packing_fg_postapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void postPackingLot(
            final packing_fg_getapi.PdiInspectionItem pdiItem,
            final String binCode,
            final double packedQty,
            final String remarks,
            final String packedBy,
            final PostCallback callback
    ) {
        if (pdiItem == null) {
            postFailure(callback, "PDI inspection details are missing.");
            return;
        }

        if (binCode == null || binCode.trim().isEmpty()) {
            postFailure(callback, "Please select an available bin.");
            return;
        }

        if (packedQty <= 0) {
            postFailure(callback, "Please enter a valid packed quantity (> 0).");
            return;
        }

        if (packedQty > pdiItem.getPassedQty()) {
            postFailure(callback, "Packed quantity (" + packedQty + ") cannot exceed Passed Qty (" + pdiItem.getPassedQty() + ").");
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

                final String cleanBinCode = binCode.trim();

                // 2. Check bin availability and capacity
                String checkBinSql = "SELECT TOP 1 [bin_code], [capacity_pcs], [current_qty], [current_status] " +
                        "FROM [iEMS].[dbo].[ve_bins] " +
                        "WHERE LOWER(RTRIM(LTRIM([bin_code]))) = LOWER(RTRIM(LTRIM(?)))";

                double currentBinQty = 0;
                double binCapacity = 0;
                try (PreparedStatement binStmt = connection.prepareStatement(checkBinSql)) {
                    binStmt.setString(1, cleanBinCode);
                    try (ResultSet rsBin = binStmt.executeQuery()) {
                        if (rsBin.next()) {
                            binCapacity = rsBin.getDouble("capacity_pcs");
                            currentBinQty = rsBin.getDouble("current_qty");
                            String currentStatus = rsBin.getString("current_status");

                            if (currentStatus != null && currentStatus.equalsIgnoreCase("Occupied") && binCapacity > 0 && (currentBinQty + packedQty > binCapacity)) {
                                postFailure(callback, "Bin capacity exceeded! Max capacity: " + binCapacity + ", Current: " + currentBinQty + ", Adding: " + packedQty);
                                return;
                            }
                        } else {
                            postFailure(callback, "Selected bin '" + cleanBinCode + "' does not exist in database.");
                            return;
                        }
                    }
                }

                // 3. Start database transaction
                connection.setAutoCommit(false);

                // 4. Generate unique Pack No (PKG-<timestamp>)
                String packNo = "PKG-" + System.currentTimeMillis();

                // 5. Insert into ve_packing_lots
                String insertLotSql = "INSERT INTO [iEMS].[dbo].[ve_packing_lots] " +
                        "([pack_no], [pack_date], [pdi_id], [pdi_no], [req_id], [req_no], [po_id], [po_number], " +
                        " [part_number], [customer_code], [bin_code], [packed_qty], [dispatched_qty], [fg_status], " +
                        " [remarks], [packed_by], [created_at]) " +
                        "VALUES (?, GETDATE(), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 'in_fg_store', ?, ?, GETDATE())";

                try (PreparedStatement lotStmt = connection.prepareStatement(insertLotSql)) {
                    lotStmt.setString(1, packNo);
                    lotStmt.setInt(2, pdiItem.getId());
                    lotStmt.setString(3, pdiItem.getPdiNo());
                    lotStmt.setInt(4, pdiItem.getReqId());
                    lotStmt.setString(5, pdiItem.getReqNo());
                    lotStmt.setInt(6, pdiItem.getPoId());
                    lotStmt.setString(7, pdiItem.getPoNumber());
                    lotStmt.setString(8, pdiItem.getPartNumber());
                    lotStmt.setString(9, pdiItem.getCustomerCode());
                    lotStmt.setString(10, cleanBinCode);
                    lotStmt.setDouble(11, packedQty);
                    lotStmt.setString(12, remarks != null ? remarks.trim() : "");
                    lotStmt.setString(13, packedBy != null ? packedBy.trim() : "System");
                    lotStmt.executeUpdate();
                }

                // 6. Update ve_bins occupancy and status
                double newBinQty = currentBinQty + packedQty;
                String updateBinSql = "UPDATE [iEMS].[dbo].[ve_bins] " +
                        "SET [current_status] = 'Occupied', " +
                        "    [current_part_number] = ?, " +
                        "    [current_qty] = ?, " +
                        "    [updated_at] = GETDATE() " +
                        "WHERE LOWER(RTRIM(LTRIM([bin_code]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement updateStmt = connection.prepareStatement(updateBinSql)) {
                    updateStmt.setString(1, pdiItem.getPartNumber());
                    updateStmt.setDouble(2, newBinQty);
                    updateStmt.setString(3, cleanBinCode);
                    updateStmt.executeUpdate();
                }

                connection.commit();
                Log.d(TAG, "Successfully created packing lot " + packNo + " and assigned to bin " + cleanBinCode);
                postSuccess(callback, "Packing Lot '" + packNo + "' Created and Assigned to Bin '" + cleanBinCode + "' Successfully!");

            } catch (Exception e) {
                Log.e(TAG, "SQL Error while posting packing lot", e);
                rollbackQuietly(connection);
                postFailure(callback, "Database error: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createPackingLotsSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_packing_lots]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_packing_lots] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [pack_no] NVARCHAR(100) NULL, " +
                "    [pack_date] DATETIME DEFAULT GETDATE(), " +
                "    [pdi_id] INT NULL, " +
                "    [pdi_no] NVARCHAR(100) NULL, " +
                "    [req_id] INT NULL, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [po_id] INT NULL, " +
                "    [po_number] NVARCHAR(100) NULL, " +
                "    [part_number] NVARCHAR(100) NULL, " +
                "    [customer_code] NVARCHAR(100) NULL, " +
                "    [bin_code] NVARCHAR(100) NULL, " +
                "    [rack_code] NVARCHAR(100) NULL, " +
                "    [packed_qty] DECIMAL(18,2) NULL, " +
                "    [dispatched_qty] DECIMAL(18,2) DEFAULT 0, " +
                "    [fg_status] NVARCHAR(50) DEFAULT 'in_fg_store', " +
                "    [remarks] NVARCHAR(MAX) NULL, " +
                "    [packed_by] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE() " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createPackingLotsSql);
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
