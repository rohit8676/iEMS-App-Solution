package com.example.mes;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.OrientationEventListener;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.LayoutRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.mes.api.login.UserSession;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public abstract class BaseActivity extends AppCompatActivity {

    private OrientationEventListener orientationEventListener;
    private int currentOrientationState = -1; // 0 for normal portrait, 180 for reverse portrait

    // Hardcoded Application Expiry Date (11 January 2027)
    public static final String HARDCODED_EXPIRY_DATE = "11-01-2027";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setupOrientationListener();
    }

    private void setupOrientationListener() {
        orientationEventListener = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientation == OrientationEventListener.ORIENTATION_UNKNOWN) {
                    return;
                }

                // Detect upside down device movement (180 degrees)
                if (orientation >= 135 && orientation <= 225) {
                    if (currentOrientationState != 180) {
                        currentOrientationState = 180;
                        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);
                    }
                }
                // Detect upright device movement (0 degrees)
                else if (orientation >= 315 || orientation <= 45) {
                    if (currentOrientationState != 0) {
                        currentOrientationState = 0;
                        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    }
                }
            }
        };
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (orientationEventListener != null && orientationEventListener.canDetectOrientation()) {
            orientationEventListener.enable();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (orientationEventListener != null) {
            orientationEventListener.disable();
        }
    }

    public boolean isAppExpired() {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("dd-MM-yyyy", Locale.US);
            Date expiryDate = sdf.parse(HARDCODED_EXPIRY_DATE);
            Date currentDate = new Date(System.currentTimeMillis());

            if (expiryDate != null && (currentDate.after(expiryDate) || currentDate.equals(expiryDate))) {
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean checkAppExpiry() {
        if (isAppExpired()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Application Expired")
                    .setMessage("This application expired on " + HARDCODED_EXPIRY_DATE + " and is no longer operational. Please contact system administrator.")
                    .setCancelable(false)
                    .setPositiveButton("Exit", (dialog, which) -> {
                        finishAffinity();
                        System.exit(0);
                    })
                    .show();
            return true;
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkAppExpiry()) {
            return;
        }
        if (!(this instanceof Login)) {
            if (!UserSession.isLoggedIn(this)) {
                showCustomToast("Session expired. Please log in again.", false);
                Intent intent = new Intent(this, Login.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        }
    }

    public void showCustomToast(String message, boolean isSuccess) {
        try {
            LayoutInflater inflater = getLayoutInflater();
            View layout = inflater.inflate(R.layout.custom_toast, null);

            TextView text = layout.findViewById(R.id.toastText);
            if (text != null) {
                text.setText(message);
            }

            View card = layout.findViewById(R.id.toastCard);
            if (card != null) {
                card.setBackgroundTintList(ColorStateList.valueOf(
                    Color.parseColor(isSuccess ? "#2E7D32" : "#C62828") // Green for success (#2E7D32), Red for failure (#C62828)
                ));
            }

            Toast toast = new Toast(this);
            toast.setDuration(Toast.LENGTH_LONG);
            toast.setView(layout);
            toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 100);
            toast.show();
        } catch (Exception e) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void setContentView(@LayoutRes int layoutResID) {
        super.setContentView(layoutResID);
        applySafeArea();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        applySafeArea();
    }

    protected void applySafeArea() {
        View mainView = findViewById(R.id.main);
        if (mainView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());

                int bottomPadding = Math.max(systemBars.bottom, ime.bottom);
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, bottomPadding);
                return insets;
            });
        }
    }
}
