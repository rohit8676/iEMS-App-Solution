package com.example.mes.api.mi;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class mi_production_postapi {

    private static final String TAG = "mi_production_postapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public interface SerialValidationCallback {
        void onValidationSuccess(String message);
        void onValidationFailure(String errorMessage);
    }

    private static String sanitizeInput(String input) {
        if (input == null) return "";
        return input.replace("\r", "").replace("\n", "").replace("\t", "").trim();
    }

    public static void validateSerialForProcess(
            final String scannedReqNo,
            final String processName,
            final String serialNumber,
            final SerialValidationCallback callback
    ) {
        validateSerialForProcess(scannedReqNo, "", processName, serialNumber, null, callback);
    }

    public static void validateSerialForProcess(
            final String scannedReqNo,
            final String processName,
            final String serialNumber,
            final List<String> availableProcesses,
            final SerialValidationCallback callback
    ) {
        validateSerialForProcess(scannedReqNo, "", processName, serialNumber, availableProcesses, callback);
    }

    public static void validateSerialForProcess(
            final String scannedReqNo,
            final String partNumber,
            final String processName,
            final String serialNumber,
            final List<String> availableProcesses,
            final SerialValidationCallback callback
    ) {
        final String cleanReqNo = sanitizeInput(scannedReqNo);
        final String cleanPartNo = sanitizeInput(partNumber);
        final String cleanSerial = sanitizeInput(serialNumber);
        String currentProcess = processName != null ? sanitizeInput(processName) : "Input";

        if (cleanReqNo.isEmpty()) {
            postValidationFailure(callback, "Requisition number is invalid.");
            return;
        }

        if (cleanSerial.isEmpty()) {
            postValidationFailure(callback, "Serial number is invalid.");
            return;
        }

        executor.execute(() -> {
            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    postValidationFailure(callback, "Failed to connect to database.");
                    return;
                }

                // Step 1: Validate serial exists in ve_pcb_serials & ve_pcb_serial_items matching same req_no and part_number
                if (!verifySerialInPcbTables(connection, cleanReqNo, cleanPartNo, cleanSerial)) {
                    postValidationFailure(callback, "Serial " + cleanSerial + " Not Found");
                    return;
                }

                // Step 2: Check existing status in ve_production_items for same req_no & process_name
                String existingStatus = getExistingStatusInProduction(connection, cleanReqNo, currentProcess, cleanSerial);
                if (existingStatus != null) {
                    if (existingStatus.equalsIgnoreCase("OK")) {
                        postValidationFailure(callback, "Duplicate Serial Number");
                        return;
                    } else if (isRejectedStatus(existingStatus)) {
                        postValidationFailure(callback, "Rejected Part");
                        return;
                    }
                    // 'Rework' status is not treated as duplicate and can be re-scanned
                }

                int currentIdx = -1;
                if (availableProcesses != null && !availableProcesses.isEmpty()) {
                    for (int i = 0; i < availableProcesses.size(); i++) {
                        String p = sanitizeInput(availableProcesses.get(i));
                        if (p.equalsIgnoreCase(currentProcess)) {
                            currentIdx = i;
                            break;
                        }
                    }
                }

                // Step 3: Sequential Validation using part's dynamic process order (fallback to default order)
                String prevProcess = null;
                if (currentIdx > 0) {
                    prevProcess = sanitizeInput(availableProcesses.get(currentIdx - 1));
                } else if (availableProcesses == null || availableProcesses.isEmpty()) {
                    if (currentProcess.equalsIgnoreCase("Pre-AOI")) {
                        prevProcess = "Input";
                    } else if (currentProcess.equalsIgnoreCase("AOI")) {
                        prevProcess = "Pre-AOI";
                    } else if (currentProcess.equalsIgnoreCase("Test")) {
                        prevProcess = "AOI";
                    } else if (currentProcess.equalsIgnoreCase("CC")) {
                        prevProcess = "Test";
                    } else if (currentProcess.equalsIgnoreCase("Glue")) {
                        prevProcess = "CC";
                    } else if (currentProcess.equalsIgnoreCase("OQA")) {
                        prevProcess = "Glue";
                    }
                }

                if (prevProcess != null) {
                    boolean existsInPrevProcess = false;
                    String prevStatus = null;

                    String checkPrevSql = "SELECT TOP 1 i.[status] " +
                            "FROM [iEMS].[dbo].[ve_production_items] i " +
                            "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                            "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                            "  AND (LOWER(RTRIM(LTRIM(i.[process_name]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(REPLACE(REPLACE(i.[process_name], '-', ''), '_', '')) = LOWER(REPLACE(REPLACE(?, '-', ''), '_', ''))) " +
                            "  AND (LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(RTRIM(LTRIM(h.[req_no]))) LIKE '%' + LOWER(RTRIM(LTRIM(?))) + '%' OR LOWER(RTRIM(LTRIM(?))) LIKE '%' + LOWER(RTRIM(LTRIM(h.[req_no]))) + '%') " +
                            "ORDER BY i.[id] DESC";

                    try (PreparedStatement stmtPrev = connection.prepareStatement(checkPrevSql)) {
                        stmtPrev.setString(1, cleanSerial);
                        stmtPrev.setString(2, prevProcess);
                        stmtPrev.setString(3, prevProcess);
                        stmtPrev.setString(4, cleanReqNo);
                        stmtPrev.setString(5, cleanReqNo);
                        stmtPrev.setString(6, cleanReqNo);
                        try (ResultSet rsPrev = stmtPrev.executeQuery()) {
                            if (rsPrev.next()) {
                                existsInPrevProcess = true;
                                prevStatus = rsPrev.getString("status");
                            }
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "Query 1 check prev process error: " + e.getMessage());
                    }

                    if (!existsInPrevProcess) {
                        String fallbackSql = "SELECT TOP 1 i.[status] " +
                                "FROM [iEMS].[dbo].[ve_production_items] i " +
                                "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                                "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                                "  AND (LOWER(RTRIM(LTRIM(i.[process_name]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(REPLACE(REPLACE(i.[process_name], '-', ''), '_', '')) = LOWER(REPLACE(REPLACE(?, '-', ''), '_', ''))) " +
                                "ORDER BY i.[id] DESC";

                        try (PreparedStatement stmtFB = connection.prepareStatement(fallbackSql)) {
                            stmtFB.setString(1, cleanSerial);
                            stmtFB.setString(2, prevProcess);
                            stmtFB.setString(3, prevProcess);
                            try (ResultSet rsFB = stmtFB.executeQuery()) {
                                if (rsFB.next()) {
                                    existsInPrevProcess = true;
                                    prevStatus = rsFB.getString("status");
                                }
                            }
                        } catch (Exception e) {
                            Log.w(TAG, "Query 2 fallback check prev process error: " + e.getMessage());
                        }
                    }

                    if (!existsInPrevProcess) {
                        postValidationFailure(callback, "Serial " + cleanSerial + " not processed in " + prevProcess);
                        return;
                    }

                    if (isRejectedStatus(prevStatus)) {
                        postValidationFailure(callback, "Rejected Part");
                        return;
                    }
                }

                postValidationSuccess(callback, "Serial validated successfully.");

            } catch (Exception e) {
                postValidationFailure(callback, "Database error during validation: " + e.getMessage());
            }
        });
    }

    private static void postValidationSuccess(final SerialValidationCallback callback, final String message) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onValidationSuccess(message));
    }

    private static void postValidationFailure(final SerialValidationCallback callback, final String errorMessage) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onValidationFailure(errorMessage));
    }

    public static void postMiProductionData(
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
        postMiProductionData(
                scannedReqNo,
                reqDate,
                bomCode,
                partNumber,
                targetPcbQty,
                processName,
                "",
                createdBy,
                serialNumber,
                status,
                callback
        );
    }

    public static void postMiProductionData(
            final String scannedReqNo,
            final String reqDate,
            final String bomCode,
            final String partNumber,
            final String targetPcbQty,
            final String processName,
            final String stage,
            final String createdBy,
            final String serialNumber,
            final String status,
            final PostCallback callback
    ) {
        postMiProductionData(
                scannedReqNo,
                reqDate,
                bomCode,
                partNumber,
                targetPcbQty,
                processName,
                stage,
                createdBy,
                serialNumber,
                status,
                "",
                callback
        );
    }

    public static void postMiProductionData(
            final String scannedReqNo,
            final String reqDate,
            final String bomCode,
            final String partNumber,
            final String targetPcbQty,
            final String processName,
            final String stage,
            final String createdBy,
            final String serialNumber,
            final String status,
            final String remark,
            final PostCallback callback
    ) {
        final String cleanReqNo = sanitizeInput(scannedReqNo);
        final String cleanSerial = sanitizeInput(serialNumber);

        if (cleanReqNo.isEmpty()) {
            postFailure(callback, "Requisition number is invalid.");
            return;
        }

        if (cleanSerial.isEmpty()) {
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

                final String cleanReqDate = sanitizeInput(reqDate);
                final String cleanBomCode = sanitizeInput(bomCode);
                final String cleanPartNo = sanitizeInput(partNumber);
                final String cleanTargetQty = sanitizeInput(targetPcbQty);
                final String cleanStatus = sanitizeInput(status);
                final String cleanRemark = sanitizeInput(remark);
                final String cleanStage = sanitizeInput(stage);
                final String cleanCreatedBy = (createdBy != null && !sanitizeInput(createdBy).isEmpty())
                        ? sanitizeInput(createdBy)
                        : "System";
                String currentProcess = processName != null ? sanitizeInput(processName) : "Input";

                connection.setAutoCommit(false);

                // 1. Check if header already exists in ve_production for req_no
                String checkHeaderSql = "SELECT TOP 1 [id] " +
                        "FROM [iEMS].[dbo].[ve_production] " +
                        "WHERE LOWER(RTRIM(LTRIM([req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "ORDER BY [id] ASC";

                int productionId = -1;
                try (PreparedStatement stmtHeaderCheck = connection.prepareStatement(checkHeaderSql)) {
                    stmtHeaderCheck.setString(1, cleanReqNo);
                    try (ResultSet rsHeader = stmtHeaderCheck.executeQuery()) {
                        if (rsHeader.next()) {
                            productionId = rsHeader.getInt("id");
                        }
                    }
                }

                // 2. If header does not exist, insert new header into ve_production
                if (productionId == -1) {
                    String insertHeaderSql = "INSERT INTO [iEMS].[dbo].[ve_production] " +
                            "([req_no], [req_date], [bom_code], [part_number], [target_pcb_qty], [created_at]) " +
                            "OUTPUT INSERTED.id " +
                            "VALUES (?, ?, ?, ?, ?, GETDATE())";

                    try (PreparedStatement headerStmt = connection.prepareStatement(insertHeaderSql)) {
                        headerStmt.setString(1, cleanReqNo);
                        headerStmt.setString(2, cleanReqDate);
                        headerStmt.setString(3, cleanBomCode);
                        headerStmt.setString(4, cleanPartNo);
                        headerStmt.setString(5, cleanTargetQty);
                        try (ResultSet rs = headerStmt.executeQuery()) {
                            if (rs.next()) {
                                productionId = rs.getInt(1);
                            }
                        }
                    }
                }

                if (productionId == -1) {
                    rollbackQuietly(connection);
                    postFailure(callback, "Failed to get or create Production ID.");
                    return;
                }

                // 3. Check existing serial number status in ve_production_items for req_no & process_name
                String checkSerialSql = "SELECT TOP 1 i.[id], i.[status] " +
                        "FROM [iEMS].[dbo].[ve_production_items] i " +
                        "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                        "WHERE LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "  AND LOWER(RTRIM(LTRIM(i.[process_name]))) = LOWER(RTRIM(LTRIM(?))) " +
                        "  AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                        "ORDER BY i.[id] DESC";

                int existingItemId = -1;
                String existingItemStatus = "";
                try (PreparedStatement stmtSerial = connection.prepareStatement(checkSerialSql)) {
                    stmtSerial.setString(1, cleanReqNo);
                    stmtSerial.setString(2, currentProcess);
                    stmtSerial.setString(3, cleanSerial);
                    try (ResultSet rsSerial = stmtSerial.executeQuery()) {
                        if (rsSerial.next()) {
                            existingItemId = rsSerial.getInt("id");
                            existingItemStatus = sanitizeInput(rsSerial.getString("status"));
                        }
                    }
                }

                if (existingItemId != -1) {
                    if (existingItemStatus.equalsIgnoreCase("OK")) {
                        rollbackQuietly(connection);
                        postFailure(callback, "Duplicate Serial Number");
                        return;
                    } else if (isRejectedStatus(existingItemStatus)) {
                        rollbackQuietly(connection);
                        postFailure(callback, "Rejected Part");
                        return;
                    }
                }

                // 4. Update existing 'Rework' item or insert new item into ve_production_items
                if (existingItemId != -1) {
                    updateProductionItem(connection, existingItemId, cleanPartNo, cleanSerial, cleanStatus, cleanRemark, currentProcess, cleanStage, cleanCreatedBy);
                } else {
                    insertProductionItem(connection, productionId, cleanPartNo, cleanSerial, cleanStatus, cleanRemark, currentProcess, cleanStage, cleanCreatedBy);
                }

                connection.commit();
                postSuccess(callback, cleanSerial + " Saved Successfully");

            } catch (Exception e) {
                rollbackQuietly(connection);
                Log.e(TAG, "SQL Error while posting Production Data", e);
                postFailure(callback, "Database error: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createHeaderTableSql =
                "IF OBJECT_ID(N'[iEMS].[dbo].[ve_production]', N'U') IS NULL " +
                "BEGIN " +
                "CREATE TABLE [iEMS].[dbo].[ve_production] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [req_no] NVARCHAR(100) NULL, " +
                "    [req_date] NVARCHAR(100) NULL, " +
                "    [bom_code] NVARCHAR(100) NULL, " +
                "    [part_number] NVARCHAR(100) NULL, " +
                "    [target_pcb_qty] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE() " +
                "); " +
                "END";

        String createItemTableSql =
                "IF OBJECT_ID(N'[iEMS].[dbo].[ve_production_items]', N'U') IS NULL " +
                "BEGIN " +
                "CREATE TABLE [iEMS].[dbo].[ve_production_items] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [production_id] INT NULL, " +
                "    [part_number] NVARCHAR(100) NULL, " +
                "    [serial_number] NVARCHAR(100) NULL, " +
                "    [status] NVARCHAR(50) NULL, " +
                "    [remark] NVARCHAR(500) NULL, " +
                "    [process_name] NVARCHAR(100) NULL, " +
                "    [stage] NVARCHAR(100) NULL, " +
                "    [created_by] NVARCHAR(100) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    FOREIGN KEY ([production_id]) REFERENCES [iEMS].[dbo].[ve_production]([id]) ON DELETE CASCADE " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createHeaderTableSql);
            stmt.executeUpdate(createItemTableSql);
        }

        String[] ddlMigrations = new String[]{
                "IF COL_LENGTH('iEMS.dbo.ve_production', 'req_date') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production] ADD [req_date] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production', 'bom_code') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production] ADD [bom_code] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production', 'target_pcb_qty') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production] ADD [target_pcb_qty] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production', 'created_by') IS NOT NULL ALTER TABLE [iEMS].[dbo].[ve_production] DROP COLUMN [created_by]",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'part_number') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [part_number] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'process_name') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [process_name] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'stage') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [stage] NVARCHAR(100) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'status') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [status] NVARCHAR(50) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'remark') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [remark] NVARCHAR(500) NULL",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'record_by') IS NOT NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] DROP COLUMN [record_by]",
                "IF COL_LENGTH('iEMS.dbo.ve_production_items', 'created_by') IS NULL ALTER TABLE [iEMS].[dbo].[ve_production_items] ADD [created_by] NVARCHAR(100) NULL"
        };

        for (String ddl : ddlMigrations) {
            try (Statement altStmt = connection.createStatement()) {
                altStmt.executeUpdate(ddl);
            } catch (SQLException e) {
                Log.w(TAG, "DDL migration skipped/failed (" + ddl + "): " + e.getMessage());
            }
        }

        // Backfill part_number, process_name, and stage onto existing items before dropping header columns
        try (Statement migStmt = connection.createStatement()) {
            migStmt.executeUpdate(
                    "UPDATE i SET i.[part_number] = COALESCE(NULLIF(i.[part_number], ''), h.[part_number]) " +
                    "FROM [iEMS].[dbo].[ve_production_items] i " +
                    "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                    "WHERE i.[part_number] IS NULL OR i.[part_number] = ''"
            );
        } catch (SQLException ignored) {}
        try (Statement migStmt = connection.createStatement()) {
            migStmt.executeUpdate(
                    "IF COL_LENGTH('iEMS.dbo.ve_production', 'process_name') IS NOT NULL " +
                    "UPDATE i SET i.[process_name] = COALESCE(NULLIF(i.[process_name], ''), h.[process_name]) " +
                    "FROM [iEMS].[dbo].[ve_production_items] i " +
                    "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                    "WHERE i.[process_name] IS NULL OR i.[process_name] = ''"
            );
        } catch (SQLException ignored) {}
        try (Statement migStmt = connection.createStatement()) {
            migStmt.executeUpdate(
                    "IF COL_LENGTH('iEMS.dbo.ve_production', 'stage') IS NOT NULL " +
                    "UPDATE i SET i.[stage] = COALESCE(NULLIF(i.[stage], ''), h.[stage]) " +
                    "FROM [iEMS].[dbo].[ve_production_items] i " +
                    "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                    "WHERE i.[stage] IS NULL OR i.[stage] = ''"
            );
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("IF COL_LENGTH('iEMS.dbo.ve_production', 'process_name') IS NOT NULL ALTER TABLE [iEMS].[dbo].[ve_production] DROP COLUMN [process_name]");
        } catch (SQLException e) {
            Log.w(TAG, "Drop ve_production.process_name failed: " + e.getMessage());
        }
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("IF COL_LENGTH('iEMS.dbo.ve_production', 'stage') IS NOT NULL ALTER TABLE [iEMS].[dbo].[ve_production] DROP COLUMN [stage]");
        } catch (SQLException e) {
            Log.w(TAG, "Drop ve_production.stage failed: " + e.getMessage());
        }

        // Ensure exact column sequence: [id, production_id, part_number, serial_number, status, remark, process_name, stage, created_by, created_at]
        String reorderSql =
                "IF OBJECT_ID(N'[iEMS].[dbo].[ve_production_items]', N'U') IS NOT NULL " +
                "AND ( " +
                "    ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'part_number', 'ColumnId'), -1) <> 3 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'serial_number', 'ColumnId'), -1) <> 4 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'status', 'ColumnId'), -1) <> 5 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'remark', 'ColumnId'), -1) <> 6 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'process_name', 'ColumnId'), -1) <> 7 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'stage', 'ColumnId'), -1) <> 8 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'created_by', 'ColumnId'), -1) <> 9 " +
                " OR ISNULL(COLUMNPROPERTY(OBJECT_ID('iEMS.dbo.ve_production_items'), 'created_at', 'ColumnId'), -1) <> 10 " +
                ") " +
                "BEGIN " +
                "    BEGIN TRY " +
                "        BEGIN TRAN; " +
                "        IF OBJECT_ID(N'[iEMS].[dbo].[ve_production_items_tmp]', N'U') IS NOT NULL " +
                "            DROP TABLE [iEMS].[dbo].[ve_production_items_tmp]; " +
                "        CREATE TABLE [iEMS].[dbo].[ve_production_items_tmp] ( " +
                "            [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "            [production_id] INT NULL, " +
                "            [part_number] NVARCHAR(100) NULL, " +
                "            [serial_number] NVARCHAR(100) NULL, " +
                "            [status] NVARCHAR(50) NULL, " +
                "            [remark] NVARCHAR(500) NULL, " +
                "            [process_name] NVARCHAR(100) NULL, " +
                "            [stage] NVARCHAR(100) NULL, " +
                "            [created_by] NVARCHAR(100) NULL, " +
                "            [created_at] DATETIME DEFAULT GETDATE(), " +
                "            FOREIGN KEY ([production_id]) REFERENCES [iEMS].[dbo].[ve_production]([id]) ON DELETE CASCADE " +
                "        ); " +
                "        SET IDENTITY_INSERT [iEMS].[dbo].[ve_production_items_tmp] ON; " +
                "        INSERT INTO [iEMS].[dbo].[ve_production_items_tmp] " +
                "            ([id], [production_id], [part_number], [serial_number], [status], [remark], [process_name], [stage], [created_by], [created_at]) " +
                "        SELECT " +
                "            i.[id], " +
                "            i.[production_id], " +
                "            COALESCE(NULLIF(i.[part_number], ''), h.[part_number]), " +
                "            i.[serial_number], " +
                "            i.[status], " +
                "            i.[remark], " +
                "            i.[process_name], " +
                "            i.[stage], " +
                "            i.[created_by], " +
                "            ISNULL(i.[created_at], GETDATE()) " +
                "        FROM [iEMS].[dbo].[ve_production_items] i " +
                "        LEFT JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id]; " +
                "        SET IDENTITY_INSERT [iEMS].[dbo].[ve_production_items_tmp] OFF; " +
                "        DROP TABLE [iEMS].[dbo].[ve_production_items]; " +
                "        EXEC sp_rename 'dbo.ve_production_items_tmp', 've_production_items'; " +
                "        COMMIT TRAN; " +
                "    END TRY " +
                "    BEGIN CATCH " +
                "        IF @@TRANCOUNT > 0 ROLLBACK TRAN; " +
                "        THROW; " +
                "    END CATCH " +
                "END";
        try (Statement reorderStmt = connection.createStatement()) {
            reorderStmt.executeUpdate(reorderSql);
        } catch (SQLException e) {
            Log.w(TAG, "Reorder ve_production_items skipped/failed: " + e.getMessage());
        }
    }

    private static void updateProductionItem(
            Connection connection,
            int itemId,
            String partNumber,
            String serialNumber,
            String status,
            String remark,
            String processName,
            String stage,
            String itemCreatedBy
    ) throws SQLException {
        String sqlWithAll = "UPDATE [iEMS].[dbo].[ve_production_items] " +
                "SET [part_number] = ?, [serial_number] = ?, [status] = ?, [remark] = ?, [process_name] = ?, [stage] = ?, [created_by] = ?, [created_at] = GETDATE() " +
                "WHERE [id] = ?";
        try (PreparedStatement stmt = connection.prepareStatement(sqlWithAll)) {
            stmt.setString(1, partNumber);
            stmt.setString(2, serialNumber);
            stmt.setString(3, status);
            stmt.setString(4, remark);
            stmt.setString(5, processName);
            stmt.setString(6, stage);
            stmt.setString(7, itemCreatedBy);
            stmt.setInt(8, itemId);
            stmt.executeUpdate();
            return;
        } catch (SQLException e) {
            Log.w(TAG, "Update with all columns failed: " + e.getMessage());
        }

        String sqlWithCreatedBy = "UPDATE [iEMS].[dbo].[ve_production_items] " +
                "SET [process_name] = ?, [stage] = ?, [status] = ?, [created_by] = ?, [created_at] = GETDATE() " +
                "WHERE [id] = ?";
        try (PreparedStatement stmt = connection.prepareStatement(sqlWithCreatedBy)) {
            stmt.setString(1, processName);
            stmt.setString(2, stage);
            stmt.setString(3, status);
            stmt.setString(4, itemCreatedBy);
            stmt.setInt(5, itemId);
            stmt.executeUpdate();
            return;
        } catch (SQLException e) {
            Log.w(TAG, "Update with [created_by] failed: " + e.getMessage());
        }

        String fallbackSql = "UPDATE [iEMS].[dbo].[ve_production_items] " +
                "SET [process_name] = ?, [stage] = ?, [status] = ?, [created_at] = GETDATE() " +
                "WHERE [id] = ?";
        try (PreparedStatement stmt = connection.prepareStatement(fallbackSql)) {
            stmt.setString(1, processName);
            stmt.setString(2, stage);
            stmt.setString(3, status);
            stmt.setInt(4, itemId);
            stmt.executeUpdate();
        }
    }

    private static void insertProductionItem(
            Connection connection,
            int productionId,
            String partNumber,
            String serialNumber,
            String status,
            String remark,
            String processName,
            String stage,
            String itemCreatedBy
    ) throws SQLException {
        String sqlWithAll = "INSERT INTO [iEMS].[dbo].[ve_production_items] " +
                "([production_id], [part_number], [serial_number], [status], [remark], [process_name], [stage], [created_by], [created_at]) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, GETDATE())";
        try (PreparedStatement stmt = connection.prepareStatement(sqlWithAll)) {
            stmt.setInt(1, productionId);
            stmt.setString(2, partNumber);
            stmt.setString(3, serialNumber);
            stmt.setString(4, status);
            stmt.setString(5, remark);
            stmt.setString(6, processName);
            stmt.setString(7, stage);
            stmt.setString(8, itemCreatedBy);
            stmt.executeUpdate();
            return;
        } catch (SQLException e) {
            Log.w(TAG, "Insert with all columns failed: " + e.getMessage());
        }

        String sqlWithCreatedBy = "INSERT INTO [iEMS].[dbo].[ve_production_items] " +
                "([production_id], [process_name], [stage], [serial_number], [status], [created_by], [created_at]) " +
                "VALUES (?, ?, ?, ?, ?, ?, GETDATE())";
        try (PreparedStatement stmt = connection.prepareStatement(sqlWithCreatedBy)) {
            stmt.setInt(1, productionId);
            stmt.setString(2, processName);
            stmt.setString(3, stage);
            stmt.setString(4, serialNumber);
            stmt.setString(5, status);
            stmt.setString(6, itemCreatedBy);
            stmt.executeUpdate();
            return;
        } catch (SQLException e) {
            Log.w(TAG, "Insert with [created_by] failed: " + e.getMessage());
        }

        String fallbackSql = "INSERT INTO [iEMS].[dbo].[ve_production_items] " +
                "([production_id], [process_name], [stage], [serial_number], [status], [created_at]) " +
                "VALUES (?, ?, ?, ?, ?, GETDATE())";
        try (PreparedStatement stmt = connection.prepareStatement(fallbackSql)) {
            stmt.setInt(1, productionId);
            stmt.setString(2, processName);
            stmt.setString(3, stage);
            stmt.setString(4, serialNumber);
            stmt.setString(5, status);
            stmt.executeUpdate();
        }
    }

    private static boolean verifySerialInPcbTables(
            Connection connection,
            String cleanReqNo,
            String cleanPartNo,
            String cleanSerial
    ) {
        boolean hasPartNo = !cleanPartNo.isEmpty() && !cleanPartNo.equalsIgnoreCase("N/A");
        Map<String, List<String>> schemaCols = loadPcbSchemaColumns(connection);
        List<String> hCols = schemaCols.get("ve_pcb_serials");
        List<String> iCols = schemaCols.get("ve_pcb_serial_items");
        List<String> pCols = schemaCols.get("ve_parts");

        if (hCols != null && !hCols.isEmpty() && iCols != null && !iCols.isEmpty()) {
            String iSerialCol = findColumn(iCols, "serial_number", "serial_no", "serial", "pcb_serial", "barcode");
            String iFkCol = findColumn(iCols, "pcb_serial_id", "serial_id", "pcb_id", "header_id", "parent_id", "master_id", "req_id");
            String hPkCol = findColumn(hCols, "id", "pcb_serial_id", "serial_id", "pcb_id");
            String hReqCol = findColumn(hCols, "req_no", "req_number", "requisition_no", "job_card_no");
            String hReqIdCol = findColumn(hCols, "req_id", "requisition_id");
            String hPartCol = findColumn(hCols, "part_number", "part_no", "part_code", "item_code");
            String hPartFkCol = findColumn(hCols, "part_id", "parts_id");

            String reqExpr = null;
            String reqJoin = "";
            if (hReqCol != null) {
                reqExpr = "h.[" + hReqCol + "]";
            } else if (hReqIdCol != null) {
                reqExpr = "r.[req_no]";
                reqJoin = " INNER JOIN [iEMS].[dbo].[ve_rm_requisitions] r ON h.[" + hReqIdCol + "] = r.[id]";
            }

            String partExpr = null;
            String partJoin = "";
            if (hPartCol != null) {
                partExpr = "h.[" + hPartCol + "]";
            } else {
                String iPartCol = findColumn(iCols, "part_number", "part_no", "part_code", "item_code");
                if (iPartCol != null) {
                    partExpr = "i.[" + iPartCol + "]";
                } else if (hPartFkCol != null && pCols != null) {
                    String pPkCol = findColumn(pCols, "id", "part_id");
                    String pPartCol = findColumn(pCols, "part_number", "part_no", "part_code", "code", "item_code");
                    if (pPkCol != null && pPartCol != null) {
                        partExpr = "p.[" + pPartCol + "]";
                        partJoin = " INNER JOIN [iEMS].[dbo].[ve_parts] p ON h.[" + hPartFkCol + "] = p.[" + pPkCol + "]";
                    }
                }
            }
            if (partExpr == null && hReqIdCol != null && !reqJoin.isEmpty()) {
                partExpr = "r.[part_number]";
            }

            if (iSerialCol != null && iFkCol != null && hPkCol != null && reqExpr != null) {
                StringBuilder sql = new StringBuilder();
                sql.append("SELECT TOP 1 1 ")
                        .append("FROM [iEMS].[dbo].[ve_pcb_serial_items] i ")
                        .append("INNER JOIN [iEMS].[dbo].[ve_pcb_serials] h ON i.[").append(iFkCol).append("] = h.[").append(hPkCol).append("]")
                        .append(reqJoin)
                        .append(partJoin).append(" ")
                        .append("WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[").append(iSerialCol).append("], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) ")
                        .append("  AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE(").append(reqExpr).append(", CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                if (hasPartNo && partExpr != null) {
                    sql.append(" AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE(").append(partExpr).append(", CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                }
                if (executeMatchQuery(connection, sql.toString(), cleanSerial, cleanReqNo, (hasPartNo && partExpr != null) ? cleanPartNo : null)) {
                    return true;
                }
            }

            // Fallback: direct req_no and part_number columns on ve_pcb_serial_items
            String iReqCol = findColumn(iCols, "req_no", "req_number", "requisition_no", "job_card_no");
            String iPartCol = findColumn(iCols, "part_number", "part_no", "part_code", "item_code");
            if (iSerialCol != null && iReqCol != null) {
                StringBuilder sql = new StringBuilder();
                sql.append("SELECT TOP 1 1 FROM [iEMS].[dbo].[ve_pcb_serial_items] ")
                        .append("WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE([").append(iSerialCol).append("], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) ")
                        .append("  AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE([").append(iReqCol).append("], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                if (hasPartNo && iPartCol != null) {
                    sql.append(" AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE([").append(iPartCol).append("], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                }
                if (executeMatchQuery(connection, sql.toString(), cleanSerial, cleanReqNo, (hasPartNo && iPartCol != null) ? cleanPartNo : null)) {
                    return true;
                }
            }

            // If schema columns were inspected and none matched, don't fall through to loose guesses
            return false;
        }

        // Static fallback if INFORMATION_SCHEMA is restricted
        String[] fkCols = new String[]{"pcb_serial_id", "serial_id", "pcb_id", "header_id", "req_id"};
        String[] reqCols = new String[]{"req_no", "req_number"};
        for (String fk : fkCols) {
            for (String rc : reqCols) {
                StringBuilder sql = new StringBuilder();
                sql.append("SELECT TOP 1 1 FROM [iEMS].[dbo].[ve_pcb_serial_items] i ")
                        .append("INNER JOIN [iEMS].[dbo].[ve_pcb_serials] h ON i.[").append(fk).append("] = h.[id] ")
                        .append("WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) ")
                        .append("  AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE(h.[").append(rc).append("], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                if (hasPartNo) {
                    sql.append(" AND LOWER(RTRIM(LTRIM(REPLACE(REPLACE(h.[part_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))");
                }
                if (executeMatchQuery(connection, sql.toString(), cleanSerial, cleanReqNo, hasPartNo ? cleanPartNo : null)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean executeMatchQuery(Connection connection, String sql, String serial, String reqNo, String partNo) {
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, serial);
            stmt.setString(2, reqNo);
            if (partNo != null) {
                stmt.setString(3, partNo);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            Log.w(TAG, "PCB serial validation query attempt failed: " + e.getMessage());
            return false;
        }
    }

    private static boolean isRejectedStatus(String status) {
        String clean = sanitizeInput(status);
        return clean.equalsIgnoreCase("Reject")
                || clean.equalsIgnoreCase("Rejected")
                || clean.equalsIgnoreCase("NG");
    }

    private static String getExistingStatusInProduction(Connection connection, String cleanReqNo, String currentProcess, String cleanSerial) {
        String sql = "SELECT TOP 1 i.[status] " +
                "FROM [iEMS].[dbo].[ve_production_items] i " +
                "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                "  AND LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                "  AND LOWER(RTRIM(LTRIM(i.[process_name]))) = LOWER(RTRIM(LTRIM(?))) " +
                "ORDER BY i.[id] DESC";
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, cleanSerial);
            stmt.setString(2, cleanReqNo);
            stmt.setString(3, currentProcess);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return sanitizeInput(rs.getString("status"));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Existing status check skipped/failed: " + e.getMessage());
        }
        return null;
    }

    private static Map<String, List<String>> loadPcbSchemaColumns(Connection connection) {
        Map<String, List<String>> result = new HashMap<>();
        String schemaSql = "SELECT TABLE_NAME, COLUMN_NAME " +
                "FROM [iEMS].[INFORMATION_SCHEMA].[COLUMNS] " +
                "WHERE LOWER(TABLE_NAME) IN ('ve_pcb_serials', 've_pcb_serial_items', 've_parts')";
        try (PreparedStatement stmt = connection.prepareStatement(schemaSql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String tbl = rs.getString("TABLE_NAME");
                String col = rs.getString("COLUMN_NAME");
                if (tbl != null && col != null) {
                    String key = tbl.trim().toLowerCase(Locale.ROOT);
                    List<String> cols = result.get(key);
                    if (cols == null) {
                        cols = new ArrayList<>();
                        result.put(key, cols);
                    }
                    cols.add(col.trim());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "PCB schema column inspection skipped: " + e.getMessage());
        }
        return result;
    }

    private static String findColumn(List<String> columns, String... candidates) {
        if (columns == null || candidates == null) return null;
        for (String candidate : candidates) {
            for (String col : columns) {
                if (col.equalsIgnoreCase(candidate)) {
                    return col;
                }
            }
        }
        return null;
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
