package com.example.mes;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.mes.api.login.UserSession;
import com.example.mes.api.login.role;
import com.example.mes.components.CustomDataCard;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class MainActivity extends BaseActivity {

    private TextView tvHeaderTitle;
    private ImageView ivHeaderProfile;
    private CustomDataCard cardSmtProduction;
    private CustomDataCard cardMiProduction;
    private CustomDataCard cardRmRack;
    private CustomDataCard cardIqcInspection;
    private CustomDataCard cardFgBin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateModuleVisibility();
    }

    private void updateModuleVisibility() {
        String userRole = UserSession.getUserRole(this);

        if (cardSmtProduction != null) {
            cardSmtProduction.setVisibility(role.hasAccess(userRole, "smt") ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (cardMiProduction != null) {
            cardMiProduction.setVisibility(role.hasAccess(userRole, "mi") ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (cardRmRack != null) {
            cardRmRack.setVisibility(role.hasAccess(userRole, "rm") ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (cardIqcInspection != null) {
            cardIqcInspection.setVisibility(role.hasAccess(userRole, "iqc") ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (cardFgBin != null) {
            cardFgBin.setVisibility(android.view.View.GONE); // FG Bin hidden for now
        }
    }

    private void initViews() {
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        ivHeaderProfile = findViewById(R.id.ivHeaderProfile);
        cardSmtProduction = findViewById(R.id.cardSmtProduction);
        cardMiProduction = findViewById(R.id.cardMiProduction);
        cardRmRack = findViewById(R.id.cardRmRack);
        cardIqcInspection = findViewById(R.id.cardIqcInspection);
        cardFgBin = findViewById(R.id.cardFgBin);

        if (tvHeaderTitle != null) {
            tvHeaderTitle.setText(R.string.dashboard_title);
        }
    }

    private void setupListeners() {
        if (ivHeaderProfile != null) {
            ivHeaderProfile.setOnClickListener(v -> showUserProfileDialog());
        }

        if (cardSmtProduction != null) {
            cardSmtProduction.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "smt")) {
                    Toast.makeText(this, "Access denied for this role.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent intent = new Intent(MainActivity.this, SMT.class);
                startActivity(intent);
            });
        }

        if (cardMiProduction != null) {
            cardMiProduction.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "mi")) {
                    Toast.makeText(this, "Access denied for this role.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent intent = new Intent(MainActivity.this, MI.class);
                startActivity(intent);
            });
        }

        if (cardRmRack != null) {
            cardRmRack.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "rm")) {
                    Toast.makeText(this, "Access denied for this role.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent intent = new Intent(MainActivity.this, RM_rack.class);
                startActivity(intent);
            });
        }

        if (cardIqcInspection != null) {
            cardIqcInspection.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "iqc")) {
                    Toast.makeText(this, "Access denied for this role.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent intent = new Intent(MainActivity.this, IQC.class);
                startActivity(intent);
            });
        }

        if (cardFgBin != null) {
            cardFgBin.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, FG_bin.class);
                startActivity(intent);
            });
        }
    }

    private void showUserProfileDialog() {
        String name = UserSession.getUserName(this);
        String username = UserSession.getUsername(this);
        String role = UserSession.getUserRole(this);

        new MaterialAlertDialogBuilder(this)
                .setTitle("User Profile")
                .setMessage("Name: " + name + "\nUsername: " + username + "\nRole: " + role)
                .setPositiveButton("Logout", (dialog, which) -> performLogout())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void performLogout() {
        UserSession.clearSession(this);
        Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show();

        Intent intent = new Intent(MainActivity.this, Login.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}