package com.example.mes.api.bin_track;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class postapi {

    private static final String TAG = "bin_track_postapi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PostCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static void markBinAvailable(final String binCode, final PostCallback callback) {
        final String cleanBinCode = binCode != null ? binCode.trim() : "";
        if (cleanBinCode.isEmpty()) {
            postFailure(callback, "Bin code is invalid.");
            return;
        }

        executor.execute(() -> {
            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    postFailure(callback, "Failed to connect to database.");
                    return;
                }

                String updateSql = "UPDATE [iEMS].[dbo].[ve_bins] " +
                        "SET [current_status] = 'Available', " +
                        "    [current_part_number] = NULL, " +
                        "    [current_qty] = 0, " +
                        "    [updated_at] = GETDATE() " +
                        "WHERE LOWER(RTRIM(LTRIM([bin_code]))) = LOWER(RTRIM(LTRIM(?)))";

                try (PreparedStatement stmt = connection.prepareStatement(updateSql)) {
                    stmt.setString(1, cleanBinCode);
                    int rows = stmt.executeUpdate();
                    if (rows > 0) {
                        Log.d(TAG, "Bin " + cleanBinCode + " marked as Available.");
                        postSuccess(callback, "Bin '" + cleanBinCode + "' successfully marked as Available!");
                    } else {
                        postFailure(callback, "Bin code '" + cleanBinCode + "' not found in database.");
                    }
                }

            } catch (Exception e) {
                Log.e(TAG, "Error marking bin available", e);
                postFailure(callback, "Database error: " + e.getMessage());
            }
        });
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
