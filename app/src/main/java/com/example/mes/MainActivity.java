package com.example.mes;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.mes.api.login.UserSession;
import com.example.mes.api.login.role;
import com.example.mes.components.CustomDataCard;
import com.example.mes.components.CustomOptionPopup;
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

        // Show all module cards
        if (cardSmtProduction != null) cardSmtProduction.setVisibility(View.VISIBLE);
        if (cardMiProduction != null) cardMiProduction.setVisibility(View.VISIBLE);
        if (cardRmRack != null) cardRmRack.setVisibility(View.VISIBLE);
        if (cardIqcInspection != null) cardIqcInspection.setVisibility(View.VISIBLE);
        if (cardFgBin != null) cardFgBin.setVisibility(View.VISIBLE);
    }

    private void setupListeners() {
        if (ivHeaderProfile != null) {
            ivHeaderProfile.setOnClickListener(v -> showUserProfileDialog());
        }

        // SMT Module click opens selection popup with SMT Production & SMT Rejection sub-modules
        if (cardSmtProduction != null) {
            cardSmtProduction.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "smt")) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Access Denied")
                            .setMessage("You do not have permission to access SMT.")
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
                new CustomOptionPopup(MainActivity.this)
                        .setTitle("Select SMT Module")
                        .addOption(R.drawable.ic_person, "1. SMT Production")
                        .addOption(R.drawable.ic_person, "2. SMT Rejection")
                        .setOnOptionSelectedListener((index, optionItem) -> {
                            if (index == 0) {
                                startActivity(new Intent(MainActivity.this, SMT_Production.class));
                            } else {
                                startActivity(new Intent(MainActivity.this, SMT_Rejection.class));
                            }
                        })
                        .show();
            });
        }

        if (cardMiProduction != null) {
            cardMiProduction.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "mi")) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Access Denied")
                            .setMessage("You do not have permission to access MI.")
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
                new CustomOptionPopup(MainActivity.this)
                        .setTitle("Select MI Module")
                        .addOption(R.drawable.ic_person, "1. MI Production")
                        .addOption(R.drawable.ic_person, "2. MI Rejection")
                        .setOnOptionSelectedListener((index, optionItem) -> {
                            if (index == 0) {
                                startActivity(new Intent(MainActivity.this, MI_Production.class));
                            } else {
                                startActivity(new Intent(MainActivity.this, MI_Rejection.class));
                            }
                        })
                        .show();
            });
        }

        if (cardRmRack != null) {
            cardRmRack.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "rm")) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Access Denied")
                            .setMessage("You do not have permission to access RM Rack Mapping.")
                            .setPositiveButton("OK", null)
                            .show();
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
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Access Denied")
                            .setMessage("You do not have permission to access IQC Rejection.")
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
                Intent intent = new Intent(MainActivity.this, IQC.class);
                startActivity(intent);
            });
        }

        if (cardFgBin != null) {
            cardFgBin.setOnClickListener(v -> {
                String userRole = UserSession.getUserRole(this);
                if (!role.hasAccess(userRole, "fg")) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Access Denied")
                            .setMessage("You do not have permission to access Packing and FG.")
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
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
