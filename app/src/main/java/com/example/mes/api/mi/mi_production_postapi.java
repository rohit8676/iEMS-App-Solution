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
import java.util.List;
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
        validateSerialForProcess(scannedReqNo, processName, serialNumber, null, callback);
    }

    public static void validateSerialForProcess(
            final String scannedReqNo,
            final String processName,
            final String serialNumber,
            final List<String> availableProcesses,
            final SerialValidationCallback callback
    ) {
        final String cleanReqNo = sanitizeInput(scannedReqNo);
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

                boolean isFirstStage = (currentIdx == 0) || (currentIdx == -1 && currentProcess.equalsIgnoreCase("Input"));

                // Step 1: Validation for first stage (Must exist in ve_pcb_serialnumber_list or ve_pcb_serialnumber)
                if (isFirstStage) {
                    boolean existsInPcb = false;
                    String matchedDbReqNo = "";

                    String[] tables = new String[]{"ve_pcb_serialnumber_list", "ve_pcb_serialnumber", "ve_pcb_serials"};
                    String[] serialCols = new String[]{"serial_number", "serial_no", "serial", "pcb_serial", "barcode"};
                    String[] reqCols = new String[]{"req_no", "requisition_no", "req_id", "job_card_no", "bom_code"};

                    for (String tbl : tables) {
                        if (existsInPcb) break;
                        for (String sCol : serialCols) {
                            if (existsInPcb) break;
                            for (String rCol : reqCols) {
                                if (existsInPcb) break;
                                try {
                                    String q = "SELECT TOP 1 [" + rCol + "] FROM [iEMS].[dbo].[" + tbl + "] " +
                                            "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE([" + sCol + "], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))";
                                    try (PreparedStatement stmt = connection.prepareStatement(q)) {
                                        stmt.setString(1, cleanSerial);
                                        try (ResultSet rs = stmt.executeQuery()) {
                                            if (rs.next()) {
                                                matchedDbReqNo = rs.getString(1);
                                                if (matchedDbReqNo == null) matchedDbReqNo = "";
                                                matchedDbReqNo = sanitizeInput(matchedDbReqNo);

                                                String cleanReqDigits = cleanReqNo.replaceAll("[^0-9]", "");
                                                String dbReqDigits = matchedDbReqNo.replaceAll("[^0-9]", "");

                                                if (matchedDbReqNo.isEmpty()
                                                        || cleanReqNo.equalsIgnoreCase(matchedDbReqNo)
                                                        || cleanReqNo.toLowerCase().contains(matchedDbReqNo.toLowerCase())
                                                        || matchedDbReqNo.toLowerCase().contains(cleanReqNo.toLowerCase())
                                                        || (!cleanReqDigits.isEmpty() && cleanReqDigits.equals(dbReqDigits))) {
                                                    existsInPcb = true;
                                                    Log.i(TAG, "✅ Serial [" + cleanSerial + "] validated in table [" + tbl + "]! DB req_no: '" + matchedDbReqNo + "'");
                                                }
                                            }
                                        }
                                    }
                                } catch (Exception ignored) {}
                            }
                        }
                    }

                    if (!existsInPcb) {
                        postValidationFailure(callback, "Serial " + cleanSerial + " Not Found");
                        return;
                    }
                }

                // Step 2: Sequential Validation using part's dynamic process order (fallback to default order)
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
                            "FROM [iEMS].[dbo].[ve_mi_production_items] i " +
                            "INNER JOIN [iEMS].[dbo].[ve_mi_production] h ON i.[production_id] = h.[id] " +
                            "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                            "  AND (LOWER(RTRIM(LTRIM(h.[process_name]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(REPLACE(REPLACE(h.[process_name], '-', ''), '_', '')) = LOWER(REPLACE(REPLACE(?, '-', ''), '_', ''))) " +
                            "  AND (LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(RTRIM(LTRIM(h.[req_no]))) LIKE '%' + LOWER(RTRIM(LTRIM(?))) + '%' OR LOWER(RTRIM(LTRIM(?))) LIKE '%' + LOWER(RTRIM(LTRIM(h.[req_no]))) + '%')";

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
                                "FROM [iEMS].[dbo].[ve_mi_production_items] i " +
                                "INNER JOIN [iEMS].[dbo].[ve_mi_production] h ON i.[production_id] = h.[id] " +
                                "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(i.[serial_number], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?))) " +
                                "  AND (LOWER(RTRIM(LTRIM(h.[process_name]))) = LOWER(RTRIM(LTRIM(?))) OR LOWER(REPLACE(REPLACE(h.[process_name], '-', ''), '_', '')) = LOWER(REPLACE(REPLACE(?, '-', ''), '_', '')))";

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

                    if (prevStatus != null && prevStatus.trim().equalsIgnoreCase("NG")) {
                        postValidationFailure(callback, "Serial " + cleanSerial + " is NG at " + prevProcess);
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
                String currentProcess = processName != null ? sanitizeInput(processName) : "Input";

                connection.setAutoCommit(false);

                // 1. Check if header already exists in ve_mi_production for the same req_no and process_name
                String checkHeaderSql = "SELECT TOP 1 [id] " +
                        "FROM [iEMS].[dbo].[ve_mi_production] " +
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

                // 2. If header does not exist, insert new header into ve_mi_production
                if (productionId == -1) {
                    String insertHeaderSql = "INSERT INTO [iEMS].[dbo].[ve_mi_production] " +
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
                        headerStmt.setString(7, createdBy != null ? sanitizeInput(createdBy) : "System");
                        try (ResultSet rs = headerStmt.executeQuery()) {
                            if (rs.next()) {
                                productionId = rs.getInt(1);
                            }
                        }
                    }
                }

                if (productionId == -1) {
                    rollbackQuietly(connection);
                    postFailure(callback, "Failed to get or create MI Production ID.");
                    return;
                }

                // 3. Validate duplicate serial number in ve_mi_production_items for this production_id
                String checkSerialSql = "SELECT TOP 1 [id] " +
                        "FROM [iEMS].[dbo].[ve_mi_production_items] " +
                        "WHERE [production_id] = ? AND [serial_number] = ?";

                try (PreparedStatement stmtSerial = connection.prepareStatement(checkSerialSql)) {
                    stmtSerial.setInt(1, productionId);
                    stmtSerial.setString(2, cleanSerial);
                    try (ResultSet rsSerial = stmtSerial.executeQuery()) {
                        if (rsSerial.next()) {
                            rollbackQuietly(connection);
                            postFailure(callback, "Duplicate Serial Number");
                            return;
                        }
                    }
                }

                // 4. Insert item into ve_mi_production_items with production_id, serial_number, and status
                String insertItemSql = "INSERT INTO [iEMS].[dbo].[ve_mi_production_items] " +
                        "([production_id], [serial_number], [status], [created_at]) " +
                        "VALUES (?, ?, ?, GETDATE())";

                try (PreparedStatement itemStmt = connection.prepareStatement(insertItemSql)) {
                    itemStmt.setInt(1, productionId);
                    itemStmt.setString(2, cleanSerial);
                    itemStmt.setString(3, cleanStatus);
                    itemStmt.executeUpdate();
                }

                connection.commit();
                postSuccess(callback, cleanSerial + " Saved Successfully");

            } catch (Exception e) {
                rollbackQuietly(connection);
                Log.e(TAG, "SQL Error while posting MI Production Data", e);
                postFailure(callback, "Database error: " + e.getMessage());
            } finally {
                closeQuietly(connection);
            }
        });
    }

    private static void ensureTablesExist(Connection connection) throws SQLException {
        String createHeaderTableSql =
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_mi_production]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_mi_production] ( " +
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
                "IF NOT EXISTS (SELECT * FROM sys.objects WHERE object_id = OBJECT_ID(N'[dbo].[ve_mi_production_items]') AND type in (N'U')) " +
                "BEGIN " +
                "CREATE TABLE [dbo].[ve_mi_production_items] ( " +
                "    [id] INT IDENTITY(1,1) PRIMARY KEY, " +
                "    [production_id] INT NULL, " +
                "    [serial_number] NVARCHAR(100) NULL, " +
                "    [status] NVARCHAR(50) NULL, " +
                "    [created_at] DATETIME DEFAULT GETDATE(), " +
                "    FOREIGN KEY ([production_id]) REFERENCES [dbo].[ve_mi_production]([id]) ON DELETE CASCADE " +
                "); " +
                "END";

        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate(createHeaderTableSql);
            stmt.executeUpdate(createItemTableSql);
        }

        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_mi_production] ADD [req_date] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_mi_production] ADD [bom_code] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_mi_production] ADD [target_pcb_qty] NVARCHAR(100) NULL");
        } catch (SQLException ignored) {}
        try (Statement altStmt = connection.createStatement()) {
            altStmt.executeUpdate("ALTER TABLE [dbo].[ve_mi_production_items] ADD [status] NVARCHAR(50) NULL");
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
