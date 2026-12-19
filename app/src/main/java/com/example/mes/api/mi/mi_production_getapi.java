package com.example.mes.api.mi;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class mi_production_getapi {

    private static final String TAG = "mi_production_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class ProcessInfo {
        private final String processName;
        private final String stage;

        public ProcessInfo(String processName, String stage) {
            this.processName = sanitizeInput(processName);
            this.stage = sanitizeInput(stage);
        }

        public String getProcessName() { return processName; }
        public String getStage() { return stage; }

        public String getDisplayLabel() {
            if (!stage.isEmpty()) {
                return processName + " (" + stage + ")";
            }
            return processName;
        }
    }

    public static class ProductionData {
        private final String reqNo;
        private final String reqDate;
        private final String bomCode;
        private final String partNumber;
        private final String targetPcbQty;
        private final String okQty;
        private final String reworkQty;
        private final String rejectQty;
        private final List<ProcessInfo> processInfos;
        private final List<String> availableProcesses;

        public ProductionData(String reqNo, String reqDate, String bomCode, String partNumber, String targetPcbQty, String okQty, String reworkQty, String rejectQty, List<ProcessInfo> processInfos) {
            this.reqNo = reqNo != null ? reqNo.trim() : "";
            this.reqDate = reqDate != null ? reqDate.trim() : "N/A";
            this.bomCode = bomCode != null ? bomCode.trim() : "N/A";
            this.partNumber = partNumber != null ? partNumber.trim() : "N/A";
            this.targetPcbQty = targetPcbQty != null ? targetPcbQty.trim() : "0";
            this.okQty = okQty != null ? okQty.trim() : "0";
            this.reworkQty = reworkQty != null ? reworkQty.trim() : "0";
            this.rejectQty = rejectQty != null ? rejectQty.trim() : "0";
            this.processInfos = processInfos != null ? new ArrayList<>(processInfos) : new ArrayList<>();
            this.availableProcesses = new ArrayList<>();
            for (ProcessInfo info : this.processInfos) {
                if (info != null && !info.getProcessName().isEmpty() && !containsIgnoreCase(this.availableProcesses, info.getProcessName())) {
                    this.availableProcesses.add(info.getProcessName());
                }
            }
        }

        public String getReqNo() { return reqNo; }
        public String getReqDate() { return reqDate; }
        public String getBomCode() { return bomCode; }
        public String getPartNumber() { return partNumber; }
        public String getTargetPcbQty() { return targetPcbQty; }
        public String getOkQty() { return okQty; }
        public String getReworkQty() { return reworkQty; }
        public String getRejectQty() { return rejectQty; }
        public List<ProcessInfo> getProcessInfos() { return processInfos; }
        public List<String> getAvailableProcesses() { return availableProcesses; }

        public String getStageForProcess(String processName) {
            String clean = sanitizeInput(processName);
            for (ProcessInfo info : processInfos) {
                if (info != null && info.getProcessName().equalsIgnoreCase(clean)) {
                    return info.getStage();
                }
            }
            return "";
        }
    }

    public interface ProductionDataCallback {
        void onSuccess(ProductionData data);
        void onFailure(String errorMessage);
    }

    public static void fetchProductionData(final String scannedReqNo, final String processName, final ProductionDataCallback callback) {
        final String cleanReqNo = scannedReqNo != null ? scannedReqNo.trim() : "";
        final String cleanProcess = processName != null ? processName.trim() : "Input";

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

                    // 2. Query dynamic processes (process_name + stage) for part_number from ve_parts & ve_part_processes ordered by sequence
                    List<ProcessInfo> processInfos = new ArrayList<>();
                    String cleanPartNo = partNumber != null ? sanitizeInput(partNumber) : "";

                    if (!cleanPartNo.isEmpty() && !cleanPartNo.equalsIgnoreCase("N/A")) {
                        processInfos = fetchProcessesForPart(connection, cleanPartNo);
                    }

                    // 3. Resolve active process and query OK / Rework / Reject counts
                    String activeProcess = cleanProcess;
                    if (!processInfos.isEmpty() && (activeProcess.isEmpty() || !containsProcessIgnoreCase(processInfos, activeProcess))) {
                        activeProcess = processInfos.get(0).getProcessName();
                    }

                    int okCount = 0;
                    int reworkCount = 0;
                    int rejectCount = 0;

                    if (!activeProcess.isEmpty()) {
                        String countSql = "SELECT " +
                                "SUM(CASE WHEN LOWER(RTRIM(LTRIM(i.[status]))) = 'ok' THEN 1 ELSE 0 END) AS ok_cnt, " +
                                "SUM(CASE WHEN LOWER(RTRIM(LTRIM(i.[status]))) = 'rework' THEN 1 ELSE 0 END) AS rework_cnt, " +
                                "SUM(CASE WHEN LOWER(RTRIM(LTRIM(i.[status]))) IN ('ng', 'reject') THEN 1 ELSE 0 END) AS reject_cnt " +
                                "FROM [iEMS].[dbo].[ve_production_items] i " +
                                "INNER JOIN [iEMS].[dbo].[ve_production] h ON i.[production_id] = h.[id] " +
                                "WHERE LOWER(RTRIM(LTRIM(h.[req_no]))) = LOWER(RTRIM(LTRIM(?))) " +
                                "  AND LOWER(RTRIM(LTRIM(i.[process_name]))) = LOWER(RTRIM(LTRIM(?)))";

                        try (PreparedStatement countStmt = connection.prepareStatement(countSql)) {
                            countStmt.setString(1, cleanReqNo);
                            countStmt.setString(2, activeProcess);
                            try (ResultSet rsCount = countStmt.executeQuery()) {
                                if (rsCount.next()) {
                                    okCount = rsCount.getInt("ok_cnt");
                                    reworkCount = rsCount.getInt("rework_cnt");
                                    rejectCount = rsCount.getInt("reject_cnt");
                                }
                            }
                        } catch (Exception e) {
                            Log.w(TAG, "Could not fetch OK/Rework/Reject counts: " + e.getMessage());
                        }
                    }

                    ProductionData data = new ProductionData(
                            reqNo != null ? reqNo : cleanReqNo,
                            reqDate != null ? reqDate : "N/A",
                            bomCode != null ? bomCode : "N/A",
                            partNumber != null ? partNumber : "N/A",
                            targetPcbQty != null ? targetPcbQty : "0",
                            String.valueOf(okCount),
                            String.valueOf(reworkCount),
                            String.valueOf(rejectCount),
                            processInfos
                    );

                    mainHandler.post(() -> callback.onSuccess(data));
                } else {
                    mainHandler.post(() -> callback.onFailure("No requisition record found in ve_rm_requisitions for req_no: " + cleanReqNo));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching MI Production data from ve_rm_requisitions: ", e);
                mainHandler.post(() -> callback.onFailure("Error fetching MI Production data: " + e.getMessage()));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static String sanitizeInput(String value) {
        if (value == null) return "";
        return value.replace("\r", "").replace("\n", "").replace("\t", "").trim();
    }

    private static boolean containsIgnoreCase(List<String> items, String target) {
        if (items == null || target == null) return false;
        String cleanTarget = sanitizeInput(target);
        for (String item : items) {
            if (item != null && sanitizeInput(item).equalsIgnoreCase(cleanTarget)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProcessIgnoreCase(List<ProcessInfo> items, String target) {
        if (items == null || target == null) return false;
        String cleanTarget = sanitizeInput(target);
        for (ProcessInfo item : items) {
            if (item != null && item.getProcessName().equalsIgnoreCase(cleanTarget)) {
                return true;
            }
        }
        return false;
    }

    private static void addUniqueProcess(List<ProcessInfo> list, String processName, String stage) {
        String cleanProc = sanitizeInput(processName);
        String cleanStage = sanitizeInput(stage);
        if (cleanProc.isEmpty()) return;
        for (ProcessInfo existing : list) {
            if (existing.getProcessName().equalsIgnoreCase(cleanProc)
                    && existing.getStage().equalsIgnoreCase(cleanStage)) {
                return;
            }
        }
        list.add(new ProcessInfo(cleanProc, cleanStage));
    }

    private static List<ProcessInfo> fetchProcessesForPart(Connection connection, String cleanPartNo) {
        List<ProcessInfo> processes = new ArrayList<>();
        Map<String, List<String>> schemaCols = loadSchemaColumns(connection);

        List<String> ppCols = schemaCols.get("ve_part_processes");
        List<String> pCols = schemaCols.get("ve_parts");
        List<String> procTableCols = schemaCols.get("ve_processes");
        List<String> stageTableCols = schemaCols.get("ve_stages");

        if (ppCols != null && !ppCols.isEmpty()) {
            String ppOrderCol = findColumn(ppCols,
                    "sequence_order", "sequence_no", "seq_no", "seq", "sequence",
                    "stage_order", "step_order", "step_no", "order_no", "sort_order", "id");
            String ppIdCol = findColumn(ppCols, "id");
            String orderClause = "";
            if (ppOrderCol != null) {
                orderClause = " ORDER BY pp.[" + ppOrderCol + "] ASC"
                        + (ppIdCol != null && !ppIdCol.equalsIgnoreCase(ppOrderCol) ? ", pp.[" + ppIdCol + "] ASC" : "");
            }

            String ppLabelCol = findColumn(ppCols, "process_name", "process", "name");
            String ppProcessIdCol = findColumn(ppCols, "process_id");
            String procIdCol = procTableCols != null ? findColumn(procTableCols, "id", "process_id") : null;
            String procLabelCol = procTableCols != null ? findColumn(procTableCols, "process_name", "process", "name") : null;

            String selectExpr = null;
            StringBuilder extraJoins = new StringBuilder();
            if (ppLabelCol != null) {
                selectExpr = "pp.[" + ppLabelCol + "]";
            } else if (ppProcessIdCol != null && procIdCol != null && procLabelCol != null) {
                selectExpr = "pr.[" + procLabelCol + "]";
                extraJoins.append(" INNER JOIN [iEMS].[dbo].[ve_processes] pr ON pp.[").append(ppProcessIdCol).append("] = pr.[").append(procIdCol).append("]");
            }

            String ppStageCol = findColumn(ppCols, "stage", "stage_name", "process_stage");
            String ppStageIdCol = findColumn(ppCols, "stage_id");
            String stageIdCol = stageTableCols != null ? findColumn(stageTableCols, "id", "stage_id") : null;
            String stageLabelCol = stageTableCols != null ? findColumn(stageTableCols, "stage", "stage_name", "name") : null;

            String stageExpr = "''";
            if (ppStageCol != null) {
                stageExpr = "pp.[" + ppStageCol + "]";
            } else if (ppStageIdCol != null && stageIdCol != null && stageLabelCol != null) {
                stageExpr = "st.[" + stageLabelCol + "]";
                extraJoins.append(" LEFT JOIN [iEMS].[dbo].[ve_stages] st ON pp.[").append(ppStageIdCol).append("] = st.[").append(stageIdCol).append("]");
            } else if (procTableCols != null && extraJoins.length() > 0) {
                String procStageCol = findColumn(procTableCols, "stage", "stage_name");
                if (procStageCol != null) {
                    stageExpr = "pr.[" + procStageCol + "]";
                }
            }

            if (selectExpr == null && !stageExpr.equals("''")) {
                selectExpr = stageExpr;
            }

            if (selectExpr != null) {
                String ppPartFkCol = findColumn(ppCols, "part_id", "parts_id");
                String pPkCol = pCols != null ? findColumn(pCols, "id", "part_id") : null;
                String pPartNoCol = pCols != null ? findColumn(pCols, "part_number", "part_no", "part_code", "code", "item_code") : null;

                // Try join with ve_parts on part_id -> ve_parts.id using part_number
                if (ppPartFkCol != null && pPkCol != null && pPartNoCol != null) {
                    String sql = "SELECT " + selectExpr + " AS proc_label, " + stageExpr + " AS stage_label " +
                            "FROM [iEMS].[dbo].[ve_part_processes] pp " +
                            "INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[" + ppPartFkCol + "] = p.[" + pPkCol + "]" +
                            extraJoins + " " +
                            "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(p.[" + pPartNoCol + "], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))" +
                            orderClause;
                    executeProcessQuery(connection, sql, cleanPartNo, processes);
                }

                // Fallback: direct part_number column on ve_part_processes
                if (processes.isEmpty()) {
                    String ppPartNoCol = findColumn(ppCols, "part_number", "part_no", "part_code", "code", "item_code");
                    if (ppPartNoCol != null) {
                        String sql = "SELECT " + selectExpr + " AS proc_label, " + stageExpr + " AS stage_label " +
                                "FROM [iEMS].[dbo].[ve_part_processes] pp" +
                                extraJoins + " " +
                                "WHERE LOWER(RTRIM(LTRIM(REPLACE(REPLACE(pp.[" + ppPartNoCol + "], CHAR(13), ''), CHAR(10), '')))) = LOWER(RTRIM(LTRIM(?)))" +
                                orderClause;
                        executeProcessQuery(connection, sql, cleanPartNo, processes);
                    }
                }
            }
        }

        // Fallback queries if INFORMATION_SCHEMA is restricted or yielded no match
        if (processes.isEmpty()) {
            String[] fallbackSqls = new String[]{
                    "SELECT pp.[process_name] AS proc_label, pp.[stage] AS stage_label FROM [iEMS].[dbo].[ve_part_processes] pp INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[part_id] = p.[id] WHERE LOWER(RTRIM(LTRIM(p.[part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY pp.[sequence_order] ASC",
                    "SELECT pp.[process_name] AS proc_label, pp.[stage] AS stage_label FROM [iEMS].[dbo].[ve_part_processes] pp INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[part_id] = p.[id] WHERE LOWER(RTRIM(LTRIM(p.[part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY pp.[sequence_no] ASC",
                    "SELECT pp.[process_name] AS proc_label, pp.[stage] AS stage_label FROM [iEMS].[dbo].[ve_part_processes] pp INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[part_id] = p.[id] WHERE LOWER(RTRIM(LTRIM(p.[part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY pp.[id] ASC",
                    "SELECT pp.[process_name] AS proc_label, '' AS stage_label FROM [iEMS].[dbo].[ve_part_processes] pp INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[part_id] = p.[id] WHERE LOWER(RTRIM(LTRIM(p.[part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY pp.[sequence_order] ASC",
                    "SELECT pp.[process_name] AS proc_label, '' AS stage_label FROM [iEMS].[dbo].[ve_part_processes] pp INNER JOIN [iEMS].[dbo].[ve_parts] p ON pp.[part_id] = p.[id] WHERE LOWER(RTRIM(LTRIM(p.[part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY pp.[id] ASC",
                    "SELECT [process_name] AS proc_label, [stage] AS stage_label FROM [iEMS].[dbo].[ve_part_processes] WHERE LOWER(RTRIM(LTRIM([part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY [sequence_order] ASC",
                    "SELECT [process_name] AS proc_label, '' AS stage_label FROM [iEMS].[dbo].[ve_part_processes] WHERE LOWER(RTRIM(LTRIM([part_number]))) = LOWER(RTRIM(LTRIM(?))) ORDER BY [id] ASC"
            };
            for (String sql : fallbackSqls) {
                if (!processes.isEmpty()) break;
                executeProcessQuery(connection, sql, cleanPartNo, processes);
            }
        }

        Log.i(TAG, "Fetched " + processes.size() + " processes for part_number [" + cleanPartNo + "]");
        return processes;
    }

    private static Map<String, List<String>> loadSchemaColumns(Connection connection) {
        Map<String, List<String>> result = new HashMap<>();
        String schemaSql = "SELECT TABLE_NAME, COLUMN_NAME " +
                "FROM [iEMS].[INFORMATION_SCHEMA].[COLUMNS] " +
                "WHERE LOWER(TABLE_NAME) IN ('ve_parts', 've_part_processes', 've_processes', 've_stages')";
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
            Log.w(TAG, "Schema column inspection skipped: " + e.getMessage());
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

    private static void executeProcessQuery(Connection connection, String sql, String partNumber, List<ProcessInfo> outProcesses) {
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, partNumber);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    addUniqueProcess(outProcesses, rs.getString("proc_label"), rs.getString("stage_label"));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Process query attempt failed: " + e.getMessage());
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
