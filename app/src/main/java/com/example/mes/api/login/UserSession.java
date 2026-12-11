package com.example.mes.api.login;

import android.content.Context;
import android.content.SharedPreferences;

public class UserSession {

    private static final String PREF_NAME = "iEMS_UserSession";
    private static final String KEY_USERNAME = "KEY_USERNAME";
    private static final String KEY_NAME = "KEY_NAME";
    private static final String KEY_ROLE = "KEY_ROLE";
    private static final String KEY_IS_LOGGED_IN = "KEY_IS_LOGGED_IN";
    private static final String KEY_LOGIN_TIMESTAMP = "KEY_LOGIN_TIMESTAMP";

    // 1 hour session duration in milliseconds (1 hour = 60 minutes * 60 seconds * 1000 ms)
    public static final long SESSION_DURATION_MS = 24 * 60 * 60 * 1000L;

    public static void saveUserSession(Context context, String username, String name, String role) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        pref.edit()
                .putString(KEY_USERNAME, username)
                .putString(KEY_NAME, name)
                .putString(KEY_ROLE, role)
                .putBoolean(KEY_IS_LOGGED_IN, true)
                .putLong(KEY_LOGIN_TIMESTAMP, System.currentTimeMillis())
                .apply();
    }

    public static String getUsername(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return pref.getString(KEY_USERNAME, "User");
    }

    public static String getUserName(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return pref.getString(KEY_NAME, getUsername(context));
    }

    public static String getUserRole(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return pref.getString(KEY_ROLE, "Operator");
    }

    public static long getLoginTimestamp(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return pref.getLong(KEY_LOGIN_TIMESTAMP, 0L);
    }

    public static boolean isLoggedIn(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        boolean isLoggedIn = pref.getBoolean(KEY_IS_LOGGED_IN, false);
        if (!isLoggedIn) {
            return false;
        }

        long loginTimestamp = pref.getLong(KEY_LOGIN_TIMESTAMP, 0L);
        long currentTime = System.currentTimeMillis();
        long elapsedTime = currentTime - loginTimestamp;

        if (elapsedTime >= SESSION_DURATION_MS || elapsedTime < 0) {
            // Session expired (1 hour passed) or invalid timestamp
            clearSession(context);
            return false;
        }

        return true;
    }

    public static void clearSession(Context context) {
        SharedPreferences pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        pref.edit().clear().apply();
    }
}