package com.example.mes.api.bin_track;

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

public class getapi {

    private static final String TAG = "bin_track_getapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class BinDetails {
        private final String binCode;
        private final String binName;
        private final String binType;
        private final double capacityPcs;
        private final String currentStatus;
        private final String currentLocation;
        private final String currentPartNumber;
        private final double currentQty;
        private final String status;

        public BinDetails(
                String binCode,
                String binName,
                String binType,
                double capacityPcs,
                String currentStatus,
                String currentLocation,
                String currentPartNumber,
                double currentQty,
                String status
        ) {
            this.binCode = binCode != null ? binCode.trim() : "N/A";
            this.binName = binName != null ? binName.trim() : this.binCode;
            this.binType = binType != null ? binType.trim() : "Own BIN";
            this.capacityPcs = capacityPcs;
            this.currentStatus = currentStatus != null && !currentStatus.trim().isEmpty() ? currentStatus.trim() : "Available";
            this.currentLocation = currentLocation != null ? currentLocation.trim() : "N/A";
            this.currentPartNumber = currentPartNumber != null ? currentPartNumber.trim() : "";
            this.currentQty = currentQty;
            this.status = status != null ? status.trim() : "active";
        }

        public String getBinCode() { return binCode; }
        public String getBinName() { return binName; }
        public String getBinType() { return binType; }
        public double getCapacityPcs() { return capacityPcs; }
        public String getCurrentStatus() { return currentStatus; }
        public String getCurrentLocation() { return currentLocation; }
        public String getCurrentPartNumber() { return currentPartNumber; }
        public double getCurrentQty() { return currentQty; }
        public String getStatus() { return status; }
    }

    public interface BinCallback {
        void onSuccess(BinDetails binDetails);
        void onFailure(String errorMessage);
    }

    public static void fetchBinDetails(final String scannedBinCode, final BinCallback callback) {
        final String cleanBinCode = scannedBinCode != null ? scannedBinCode.trim() : "";
        if (cleanBinCode.isEmpty()) {
            mainHandler.post(() -> callback.onFailure("Please scan or enter a valid bin code."));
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

                ensureTableExists(connection);

                String query = "SELECT TOP 1 [bin_code], [bin_name], [bin_type], [capacity_pcs], [current_status], [current_location], [current_part_number], [current_qty], [status] " +
                        "FROM [iEMS].[dbo].[ve_bins] " +
                        "WHERE LOWER(RTRIM(LTRIM([bin_code]))) = LOWER(RTRIM(LTRIM(?)))";

                statement = connection.prepareStatement(query);
                statement.setString(1, cleanBinCode);
                resultSet = statement.executeQuery();

                if (resultSet.next()) {
                    String binCode = resultSet.getString("bin_code");
                    String binName = resultSet.getString("bin_name");
                    String binType = resultSet.getString("bin_type");
                    double capacityPcs = resultSet.getDouble("capacity_pcs");
                    String currentStatus = resultSet.getString("current_status");
                    String currentLocation = resultSet.getString("current_location");
                    String currentPartNumber = resultSet.getString("current_part_number");
                    double currentQty = resultSet.getDouble("current_qty");
                    String status = resultSet.getString("status");

                    BinDetails binDetails = new BinDetails(
                            binCode, binName, binType, capacityPcs, currentStatus, currentLocation, currentPartNumber, currentQty, status
                    );

                    mainHandler.post(() -> callback.onSuccess(binDetails));
                } else {
                    mainHandler.post(() -> callback.onFailure("Bin code '" + cleanBinCode + "' not found in database."));
                }

            } catch (Exception e) {
                Log.e(TAG, "Error fetching bin details", e);
                mainHandler.post(() -> callback.onFailure("Error fetching bin details: " + e.getMessage()));
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static void ensureTableExists(Connection connection) throws SQLException {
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
