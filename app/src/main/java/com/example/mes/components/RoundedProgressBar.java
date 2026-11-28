package com.example.mes.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.mes.R;

public class RoundedProgressBar extends FrameLayout {

    private ProgressBar progressBar;

    public RoundedProgressBar(@NonNull Context context) {
        super(context);
        init(context, null);
    }

    public RoundedProgressBar(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public RoundedProgressBar(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        progressBar = new ProgressBar(context, attrs, android.R.attr.progressBarStyle);

        int size = dpToPx(context, 48);
        LayoutParams params = new LayoutParams(size, size);
        params.gravity = Gravity.CENTER;
        progressBar.setLayoutParams(params);

        progressBar.setIndeterminateTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary)));

        addView(progressBar);
    }

    public void show() {
        setVisibility(View.VISIBLE);
    }

    public void hide() {
        setVisibility(View.GONE);
    }

    public void setProgressColor(int colorResId) {
        if (progressBar != null) {
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), colorResId)));
        }
    }

    private int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}