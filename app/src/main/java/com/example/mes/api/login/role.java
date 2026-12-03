package com.example.mes.api.login;

import android.util.Log;

public class role {

    private static final String TAG = "role";

    public static boolean hasAccess(String userRole, String moduleName) {
        if (userRole == null || userRole.trim().isEmpty()) {
            return true; // Default allow if role not set
        }

        String roleLower = userRole.trim().toLowerCase();
        String moduleLower = moduleName != null ? moduleName.trim().toLowerCase() : "";

        Log.d(TAG, "🔍 Checking access for role: '" + roleLower + "' on module: '" + moduleLower + "'");

        // Super Admin and Admin have access to all modules and screens
        if (roleLower.contains("admin") || roleLower.contains("super")) {
            return true;
        }

        // Specific exact or prefix role mapping
        if (roleLower.equals("mi_apk") || roleLower.equals("mi")) {
            return moduleLower.equals("mi");
        }
        if (roleLower.equals("iqc_apk") || roleLower.equals("iqc")) {
            return moduleLower.equals("iqc");
        }
        if (roleLower.equals("smt_apk") || roleLower.equals("smt")) {
            return moduleLower.equals("smt");
        }
        if (roleLower.equals("rm_apk") || roleLower.equals("rm")) {
            return moduleLower.equals("rm");
        }

        // Substring checks as fallback
        if (roleLower.contains("mi")) return moduleLower.equals("mi");
        if (roleLower.contains("iqc")) return moduleLower.equals("iqc");
        if (roleLower.contains("smt")) return moduleLower.equals("smt");
        if (roleLower.contains("rm")) return moduleLower.equals("rm");

        // For standard operators or general roles, allow access
        return true;
    }
}
