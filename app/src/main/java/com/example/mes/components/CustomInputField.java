package com.example.mes.components;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.mes.R;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class CustomInputField extends TextInputLayout {

    private TextInputEditText editText;

    public CustomInputField(@NonNull Context context) {
        super(context);
        init(context, null);
    }

    public CustomInputField(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public CustomInputField(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        // Set 6dp corner radius for box
        int radiusPx = dpToPx(context, 6);
        setBoxCornerRadii(radiusPx, radiusPx, radiusPx, radiusPx);

        // Styling
        setBoxStrokeColor(ContextCompat.getColor(context, R.color.primary));
        setHintTextColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary)));
        setErrorEnabled(true);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        EditText childEdit = getEditText();
        if (childEdit instanceof TextInputEditText) {
            this.editText = (TextInputEditText) childEdit;
        } else if (childEdit == null) {
            this.editText = new TextInputEditText(getContext());
            this.editText.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            this.editText.setTextColor(ContextCompat.getColor(getContext(), R.color.text_primary));
            this.editText.setTextSize(16f);
            addView(this.editText);
        }
        setupTextWatcher();
    }

    private void setupTextWatcher() {
        if (getEditText() != null) {
            getEditText().addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    setError(null);
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }
    }

    public String getText() {
        if (getEditText() != null && getEditText().getText() != null) {
            return getEditText().getText().toString().trim();
        }
        return "";
    }

    public void setText(String text) {
        if (getEditText() != null) {
            getEditText().setText(text);
        }
    }

    public void setInputIcon(int drawableResId) {
        setStartIconDrawable(drawableResId);
        setStartIconTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(getContext(), R.color.primary)));
    }

    private int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}