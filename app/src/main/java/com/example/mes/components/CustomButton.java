package com.example.mes.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.mes.R;
import com.google.android.material.button.MaterialButton;

public class CustomButton extends MaterialButton {

    private CharSequence originalText;
    private boolean isLoading = false;

    public CustomButton(@NonNull Context context) {
        super(context);
        init(context, null);
    }

    public CustomButton(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public CustomButton(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        // Default 6dp corner radius if not specified
        if (getCornerRadius() == 0 || getCornerRadius() == dpToPx(context, 4)) {
            setCornerRadius(dpToPx(context, 6));
        }

        // Default primary background color if not set
        if (getBackgroundTintList() == null) {
            setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary)));
        }

        // Ensure white text color
        setTextColor(ContextCompat.getColor(context, R.color.white));
        setTextSize(16f);
    }

    public void setLoading(boolean loading) {
        this.isLoading = loading;
        if (loading) {
            originalText = getText();
            setText("");
            setEnabled(false);
        } else {
            if (originalText != null) {
                setText(originalText);
            }
            setEnabled(true);
        }
    }

    public boolean isLoading() {
        return isLoading;
    }

    private int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}