package com.example.mes.api.login;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.mes.api.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import at.favre.lib.crypto.bcrypt.BCrypt;

public class LoginApi {

    private static final String TAG = "LoginApi";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface AuthCallback {
        void onSuccess(String username, String role, String name);
        void onFailure(String errorMessage);
    }

    public static void validateLogin(final String usernameOrEmail, final String password, final AuthCallback callback) {
        executor.execute(() -> {
            PreparedStatement statement = null;
            ResultSet resultSet = null;

            try (Connection connection = DatabaseConnection.getConnection()) {
                if (connection == null) {
                    postFailure(callback, "Failed to establish SQL Server connection.");
                    return;
                }

                // Query user from table view [ve_users]
                String query = "SELECT TOP 1 [username], [email], [name], [role], [password] FROM [iEMS].[dbo].[ve_users] WHERE [email] = ? OR [username] = ?";

                try {
                    statement = connection.prepareStatement(query);
                    statement.setString(1, usernameOrEmail);
                    statement.setString(2, usernameOrEmail);
                    resultSet = statement.executeQuery();
                } catch (SQLException e) {
                    Log.w(TAG, "Query on [ve_users] failed, trying [Users]: " + e.getMessage());
                    query = "SELECT TOP 1 [username], [email], [name], [role], [password] FROM [Users] WHERE [email] = ? OR [username] = ?";
                    statement = connection.prepareStatement(query);
                    statement.setString(1, usernameOrEmail);
                    statement.setString(2, usernameOrEmail);
                    resultSet = statement.executeQuery();
                }

                if (resultSet.next()) {
                    String dbPassword = resultSet.getString("password");
                    String username = resultSet.getString("username");
                    String name = resultSet.getString("name");
                    
                    String role = "User";
                    try {
                        role = resultSet.getString("role");
                    } catch (Exception e1) {
                        try { role = resultSet.getString("Role"); } catch (Exception e2) {
                            try { role = resultSet.getString("user_role"); } catch (Exception e3) {
                                try { role = resultSet.getString("UserRole"); } catch (Exception ignored) {}
                            }
                        }
                    }

                    if (role == null || role.trim().isEmpty()) {
                        role = "User";
                    }

                    Log.i(TAG, "👤 User authenticated: " + username + " with role: " + role);

                    boolean isPasswordValid = false;
                    if (dbPassword != null && !dbPassword.isEmpty()) {
                        if (dbPassword.startsWith("$2y$") || dbPassword.startsWith("$2a$") || dbPassword.startsWith("$2b$")) {
                            BCrypt.Result result = BCrypt.verifyer().verify(password.toCharArray(), dbPassword.toCharArray());
                            isPasswordValid = result.verified;
                        } else {
                            isPasswordValid = password.equals(dbPassword);
                        }
                    }

                    if (isPasswordValid) {
                        postSuccess(callback, username != null ? username : usernameOrEmail, role, name != null ? name : username);
                    } else {
                        postFailure(callback, "Invalid password. Please try again.");
                    }
                } else {
                    postFailure(callback, "User not found with provided username or email.");
                }

            } catch (ClassNotFoundException e) {
                Log.e(TAG, "JTDS Driver class not found", e);
                postFailure(callback, "SQL Server JDBC Driver error.");
            } catch (SQLException e) {
                Log.e(TAG, "SQL Connection error: ", e);
                postFailure(callback, "Database connection error: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "General connection error: ", e);
                postFailure(callback, "Error connecting to server: " + e.getMessage());
            } finally {
                closeQuietly(resultSet);
                closeQuietly(statement);
            }
        });
    }

    private static void postSuccess(final AuthCallback callback, final String username, final String role, final String name) {
        mainHandler.post(() -> callback.onSuccess(username, role, name));
    }

    private static void postFailure(final AuthCallback callback, final String errorMessage) {
        mainHandler.post(() -> callback.onFailure(errorMessage));
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
        }
    }
}