package com.example.mes.components;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.example.mes.R;

import java.util.ArrayList;
import java.util.List;

public class CustomOptionPopup {

    public static class OptionItem {
        private final int iconResId;
        private final String title;

        public OptionItem(int iconResId, String title) {
            this.iconResId = iconResId;
            this.title = title;
        }

        public int getIconResId() {
            return iconResId;
        }

        public String getTitle() {
            return title;
        }
    }

    public interface OnOptionSelectedListener {
        void onOptionSelected(int index, OptionItem optionItem);
    }

    private final Context context;
    private String popupTitle = "Select Option";
    private final List<OptionItem> options = new ArrayList<>();
    private OnOptionSelectedListener listener;
    private Runnable cancelListener;

    public CustomOptionPopup(@NonNull Context context) {
        this.context = context;
    }

    public CustomOptionPopup setTitle(String title) {
        this.popupTitle = title;
        return this;
    }

    public CustomOptionPopup addOption(int iconResId, String title) {
        options.add(new OptionItem(iconResId, title));
        return this;
    }

    public CustomOptionPopup addOption(String title) {
        options.add(new OptionItem(R.drawable.ic_person, title));
        return this;
    }

    public CustomOptionPopup setOnOptionSelectedListener(OnOptionSelectedListener listener) {
        this.listener = listener;
        return this;
    }

    public CustomOptionPopup setOnCancelListener(Runnable cancelListener) {
        this.cancelListener = cancelListener;
        return this;
    }

    public void show() {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View view = LayoutInflater.from(context).inflate(R.layout.dialog_custom_option_popup, null);
        dialog.setContentView(view);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams params = window.getAttributes();
            params.gravity = Gravity.CENTER;
            params.width = (int) (context.getResources().getDisplayMetrics().widthPixels * 0.85);
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(params);
        }

        TextView tvTitle = view.findViewById(R.id.tvPopupTitle);
        LinearLayout container = view.findViewById(R.id.containerOptions);

        if (tvTitle != null) {
            tvTitle.setText(popupTitle);
        }

        if (container != null) {
            container.removeAllViews();
            for (int i = 0; i < options.size(); i++) {
                final int index = i;
                final OptionItem item = options.get(i);

                View itemView = LayoutInflater.from(context).inflate(R.layout.item_custom_option, container, false);
                ImageView ivIcon = itemView.findViewById(R.id.ivOptionIcon);
                TextView tvTitleItem = itemView.findViewById(R.id.tvOptionTitle);

                if (ivIcon != null) {
                    if (item.getIconResId() != 0) {
                        ivIcon.setImageResource(item.getIconResId());
                        ivIcon.setVisibility(View.VISIBLE);
                    } else {
                        ivIcon.setVisibility(View.GONE);
                    }
                }

                if (tvTitleItem != null) {
                    tvTitleItem.setText(item.getTitle());
                }

                itemView.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (listener != null) {
                        listener.onOptionSelected(index, item);
                    }
                });

                container.addView(itemView);
            }
        }

        if (cancelListener != null) {
            dialog.setOnCancelListener(d -> cancelListener.run());
        }

        dialog.show();

        // Apply width and gravity AFTER dialog.show() so Android's Dialog WindowManager retains true screen center positioning
        if (window != null) {
            window.setLayout(
                    (int) (context.getResources().getDisplayMetrics().widthPixels * 0.85),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            window.setGravity(Gravity.CENTER);
        }
    }
}
