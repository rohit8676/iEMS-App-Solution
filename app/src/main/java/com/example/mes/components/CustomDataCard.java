package com.example.mes.components;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.mes.R;
import com.google.android.material.card.MaterialCardView;

public class CustomDataCard extends MaterialCardView {

    private TextView tvCardTitle;
    private TextView tvCardValue;

    public CustomDataCard(@NonNull Context context) {
        super(context);
        init(context, null);
    }

    public CustomDataCard(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public CustomDataCard(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        int radiusPx = dpToPx(context, 6);
        setRadius(radiusPx);
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.surface_card));
        setStrokeColor(ContextCompat.getColor(context, R.color.card_stroke));
        setStrokeWidth(dpToPx(context, 1));
        setCardElevation(dpToPx(context, 2));

        LayoutInflater.from(context).inflate(R.layout.component_data_card, this, true);

        tvCardTitle = findViewById(R.id.tvCardTitle);
        tvCardValue = findViewById(R.id.tvCardValue);

        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.CustomDataCard);
            String title = a.getString(R.styleable.CustomDataCard_cardTitle);
            String value = a.getString(R.styleable.CustomDataCard_cardValue);
            int titleColor = a.getColor(R.styleable.CustomDataCard_cardTitleTextColor, 0);
            int valueColor = a.getColor(R.styleable.CustomDataCard_cardValueTextColor, 0);
            a.recycle();

            if (title != null) setTitle(title);
            if (value != null) setValue(value);
            if (titleColor != 0) setTitleTextColor(titleColor);
            if (valueColor != 0) setValueTextColor(valueColor);
        }
    }

    public void setTitle(String title) {
        if (tvCardTitle != null) {
            tvCardTitle.setText(title);
        }
    }

    public void setValue(String value) {
        if (tvCardValue != null) {
            tvCardValue.setText(value);
        }
    }

    public void setTitleTextColor(int color) {
        if (tvCardTitle != null) {
            tvCardTitle.setTextColor(color);
        }
    }

    public void setValueTextColor(int color) {
        if (tvCardValue != null) {
            tvCardValue.setTextColor(color);
        }
    }

    private int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}