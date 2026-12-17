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
        cardMiProduction = findViewById(R.id.cardMiProduction);
        cardRmRack = findViewById(R.id.cardRmRack);
        cardIqcInspection = findViewById(R.id.cardIqcInspection);
        cardFgBin = findViewById(R.id.cardFgBin);

        if (tvHeaderTitle != null) {
            tvHeaderTitle.setText(R.string.dashboard_title);
        }

        // Show module cards
        if (cardMiProduction != null) cardMiProduction.setVisibility(View.VISIBLE);
        if (cardRmRack != null) cardRmRack.setVisibility(View.VISIBLE);
        if (cardIqcInspection != null) cardIqcInspection.setVisibility(View.VISIBLE);
        if (cardFgBin != null) cardFgBin.setVisibility(View.VISIBLE);
    }

    private void setupListeners() {
        if (ivHeaderProfile != null) {
            ivHeaderProfile.setOnClickListener(v -> showUserProfileDialog());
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
                        .setTitle("Select Production Module")
                        .addOption(R.drawable.ic_person, "1. Production")
                        .addOption(R.drawable.ic_person, "2. Rejection")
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
        String username = UserSession.getUsername(this);
        String name = UserSession.getUserName(this);
        String role = UserSession.getUserRole(this);

        String profileMessage = "Name: " + name + "\n" +
                "Username: " + username + "\n" +
                "Role: " + role;

        new MaterialAlertDialogBuilder(this)
                .setTitle("User Profile")
                .setMessage(profileMessage)
                .setPositiveButton("OK", null)
                .setNegativeButton("Logout", (dialog, which) -> performLogout())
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
