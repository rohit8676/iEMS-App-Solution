package com.example.mes.api.login;

import android.util.Log;

public class role {

    private static final String TAG = "RoleAccess";

    public static boolean hasAccess(String userRole, String moduleName) {
        if (userRole == null || userRole.trim().isEmpty()) {
            return true; // Default allow if role not set
        }

        String role = userRole.trim().toLowerCase().replace(" ", "").replace("_", "").replace("-", "");
        String module = moduleName != null ? moduleName.trim().toLowerCase().replace(" ", "").replace("_", "").replace("-", "") : "";

        Log.d(TAG, "🔍 hasAccess() normalized role: '" + role + "', module: '" + module + "'");

        // Admins have access to everything
        if (role.contains("admin") || role.contains("super")) {
            return true;
        }

        // MI role variations: "mi", "miapk", "miproduction"
        if (role.contains("mi")) {
            boolean access = module.contains("mi");
            Log.d(TAG, "-> MI check: module '" + module + "' access = " + access);
            return access;
        }

        // IQC role variations: "iqc", "iqcapk", "iqcinspection"
        if (role.contains("iqc")) {
            boolean access = module.contains("iqc");
            Log.d(TAG, "-> IQC check: module '" + module + "' access = " + access);
            return access;
        }

        // SMT role variations: "smt", "smtapk", "smtproduction"
        if (role.contains("smt")) {
            boolean access = module.contains("smt");
            Log.d(TAG, "-> SMT check: module '" + module + "' access = " + access);
            return access;
        }

        // RM role variations: "rm", "rmapk", "rmrack"
        if (role.contains("rm")) {
            boolean access = module.contains("rm");
            Log.d(TAG, "-> RM check: module '" + module + "' access = " + access);
            return access;
        }

        // FG / Packing role variations: "fg", "fgapk", "packing", "fgbin"
        if (role.contains("fg") || role.contains("packing")) {
            boolean access = module.contains("fg") || module.contains("packing") || module.contains("bin");
            Log.d(TAG, "-> FG/Packing check: module '" + module + "' access = " + access);
            return access;
        }

        // Default allow for other roles
        return true;
    }
}
