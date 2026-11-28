package com.example.mes.api;

import android.util.Log;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DatabaseConnection {

    private static final String TAG = "DatabaseConnection";

    public static Connection getConnection() throws SQLException, ClassNotFoundException {
        Class.forName("net.sourceforge.jtds.jdbc.Driver");
        String connectionUrl = "jdbc:jtds:sqlserver://" + DatabaseConfig.SERVER_NAME + ":" +
                DatabaseConfig.PORT + "/" + DatabaseConfig.DATABASE +
                ";loginTimeout=30;";
        Log.d(TAG, "Attempting connection to SQL Server: " + DatabaseConfig.SERVER_NAME);
        return DriverManager.getConnection(connectionUrl, DatabaseConfig.USER, DatabaseConfig.PASSWORD);
    }
}