package com.example.mes.api.rm_rack;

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

public class rm_rack_api {

    private static final String TAG = "rm_rack_api";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class RmBatchItem {
        private final String batchNo;
        private final String itemCode;
        private final String itemName;
        private final double qty;
        private final String uom;
        private final String binLocation;
        private final String assignedRack;

        public RmBatchItem(String batchNo, String itemCode, String itemName, double qty, String uom, String binLocation, String assignedRack) {
            this.batchNo = batchNo != null ? batchNo.trim() : "N/A";
            this.itemCode = itemCode != null ? itemCode.trim() : "N/A";
            this.itemName = itemName != null ? itemName.trim() : "N/A";
            this.qty = qty;
            this.uom = uom != null && !uom.trim().isEmpty() ? uom.trim() : "Pcs";
            this.binLocation = binLocation != null && !binLocation.trim().isEmpty() ? binLocation.trim() : "N/A";
            this.assignedRack = assignedRack != null ? assignedRack.trim() : "";
        }

        public String getBatchNo() { return batchNo; }
        public String getItemCode() { return itemCode; }
        public String getItemName() { return itemName; }
        public double getQty() { return qty; }
        public String getUom() { return uom; }
        public String getBinLocation() { return binLocation; }
        public String getAssignedRack() { return assignedRack; }
    }

    public interface BatchDataCallback {
        void onSuccess(RmBatchItem batchItem);
        void onFailure(String errorMessage);
    }

    public interface RackListCallback {
        void onSuccess(List<String> racks);
        void onFailure(String errorMessage);
    }

    public interface UpdateCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void fetchBatchData(final String scannedBatch, final BatchDataCallback callback) {
        final String cleanBatch = scannedBatch != null ? scannedBatch.trim() : "";
        if (cleanBatch.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid batch batch_barcode."));
            return;
        }

        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    postFailure(callback, "Failed to establish database connection.");
                    return;
                }

                // Query ve_stock_batches table
                String query = "SELECT TOP 1 [batch_barcode], [item_code], [item_name], [available_qty], [uom], [bin_location], [bin_location] " +
                        "FROM [iEMS].[dbo].[ve_stock_batches] " +
                        "WHERE [batch_barcode] = ? OR [id] = ? OR [batch_barcode] = ? OR [batch] = ? OR [id] = ?";

                try {
                    statement = connection.prepareStatement(query);
                    statement.setString(1, cleanBatch);
                    statement.setString(2, cleanBatch);
                    statement.setString(3, cleanBatch);
                    statement.setString(4, cleanBatch);
                    statement.setString(5, cleanBatch);
                    resultSet = statement.executeQuery();
                } catch (SQLException e) {
                    Log.w(TAG, "Flexible query failed, trying standard batch_barcode query: " + e.getMessage());
                    String fallbackQuery = "SELECT TOP 1 * FROM [iEMS].[dbo].[ve_stock_batches] WHERE [batch_barcode] = ?";
                    statement = connection.prepareStatement(fallbackQuery);
                    statement.setString(1, cleanBatch);
                    resultSet = statement.executeQuery();
                }

                if (resultSet.next()) {
                    String batchNo = getResultSetString(resultSet, "batch_barcode", "id", "batch_barcode", "batch", cleanBatch);
                    String itemCode = getResultSetString(resultSet, "item_code", "item", "material_code", "N/A");
                    String itemName = getResultSetString(resultSet, "item_name", "name", "material_name", "N/A");
                    double qty = getResultSetDouble(resultSet, "available_qty", "quantity");
                    String uom = getResultSetString(resultSet, "uom", "unit", "Pcs");
                    String binLocation = getResultSetString(resultSet, "bin_location", "bin", "location", "N/A");
                    String assignedRack = getResultSetString(resultSet, "bin_location", "rack", "rack_name", "");

                    RmBatchItem batchItem = new RmBatchItem(batchNo, itemCode, itemName, qty, uom, binLocation, assignedRack);
                    mainHandler.post(() -> callback.onSuccess(batchItem));
                } else {
                    mainHandler.post(() -> callback.onFailure("Batch not found in ve_stock_batches: " + cleanBatch));
                }

            } catch (ClassNotFoundException e) {
                Log.e(TAG, "JTDS Driver class not found", e);
                postFailure(callback, "SQL Server JDBC Driver error.");
            } catch (SQLException e) {
                Log.e(TAG, "SQL Connection error: ", e);
                postFailure(callback, "Database query error: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "General error: ", e);
                postFailure(callback, "Error fetching batch data: " + e.getMessage());
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    public static void fetchActiveRacks(final RackListCallback callback) {
        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;
            List<String> racks = new ArrayList<>();

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to establish database connection."));
                    return;
                }

                // Query ve_racks where status == 'Active' (or 1)
                String query = "SELECT [rack_name] FROM [iEMS].[dbo].[ve_racks] WHERE [status] = 'Active' OR [status] = '1' OR [status] = 1";

                try {
                    statement = connection.prepareStatement(query);
                    resultSet = statement.executeQuery();
                } catch (SQLException e) {
                    Log.w(TAG, "Standard ve_racks query failed, trying fallback: " + e.getMessage());
                    String fallbackQuery = "SELECT [name] FROM [iEMS].[dbo].[ve_racks] WHERE [status] = 'Active' OR [status] = '1' OR [status] = 1";
                    statement = connection.prepareStatement(fallbackQuery);
                    resultSet = statement.executeQuery();
                }

                while (resultSet.next()) {
                    String rackName = resultSet.getString(1);
                    if (rackName != null && !rackName.trim().isEmpty()) {
                        racks.add(rackName.trim());
                    }
                }

                mainHandler.post(() -> callback.onSuccess(racks));

            } catch (Exception e) {
                Log.e(TAG, "Error fetching active racks: ", e);
                mainHandler.post(() -> callback.onSuccess(racks));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    public static void updateBatchRack(final String batchNo, final String rackName, final UpdateCallback callback) {
        executor.execute(() -> {
            PreparedStatement statement = null;
            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    mainHandler.post(() -> callback.onFailure("Failed to establish database connection."));
                    return;
                }

                String updateQuery = "UPDATE [iEMS].[dbo].[ve_stock_batches] SET [bin_location] = ? WHERE [batch_barcode] = ? OR [id] = ? OR [batch_barcode] = ?";
                statement = connection.prepareStatement(updateQuery);
                statement.setString(1, rackName);
                statement.setString(2, batchNo);
                statement.setString(3, batchNo);
                statement.setString(4, batchNo);

                int rowsAffected = statement.executeUpdate();
                if (rowsAffected > 0) {
                    mainHandler.post(() -> callback.onSuccess("Rack assigned successfully for batch: " + batchNo));
                } else {
                    mainHandler.post(() -> callback.onFailure("Failed to update rack assignment in ve_stock_batches."));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error updating batch rack: ", e);
                mainHandler.post(() -> callback.onFailure("Error updating rack: " + e.getMessage()));
            } finally {
                closeQuietly(statement);
            }
        });
    }

    private static String getResultSetString(ResultSet rs, String... columnNames) {
        for (String col : columnNames) {
            try {
                String val = rs.getString(col);
                if (val != null && !val.trim().isEmpty()) {
                    return val.trim();
                }
            } catch (Exception ignored) {}
        }
        return "N/A";
    }

    private static double getResultSetDouble(ResultSet rs, String... columnNames) {
        for (String col : columnNames) {
            try {
                return rs.getDouble(col);
            } catch (Exception ignored) {}
        }
        return 0.0;
    }

    private static void postFailure(BatchDataCallback callback, String errorMessage) {
        mainHandler.post(() -> callback.onFailure(errorMessage));
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {}
        }
    }
}
