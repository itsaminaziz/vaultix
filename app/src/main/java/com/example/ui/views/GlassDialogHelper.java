package com.example.ui.views;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import com.example.R;
import com.example.util.HapticHelper;

import com.example.ui.navigation.VaultNavigator;

/**
 * Factory for consistent frosted-glass modal dialogs across Vaultix, with spring-physics buttons
 * and tactile haptic feedback.
 */
public final class GlassDialogHelper {

    public interface OnConfirmListener {
        void onConfirm();
    }

    public interface OnOptionSelectedListener {
        void onOptionSelected(int index);
    }

    public interface OnPatternSubmitListener {
        void onPatternSubmitted(
                @NonNull String pattern,
                @NonNull PatternLockView.GestureType gestureType,
                @NonNull PatternLockView patternView,
                @NonNull TextView errorView,
                @NonNull Dialog dialog
        );
    }

    private GlassDialogHelper() {}

    private static void setScreenBlur(Context context, boolean blur) {
        if (context instanceof VaultNavigator) {
            ((VaultNavigator) context).setScreenBlur(blur);
        }
    }

    public static void showConfirmDialog(
            @NonNull Context context,
            @NonNull String title,
            @NonNull String message,
            @NonNull String positiveLabel,
            boolean isDestructive,
            @NonNull OnConfirmListener onConfirm
    ) {
        Dialog dialog = createGlassDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_glass_confirm, null);

        TextView titleView = view.findViewById(R.id.dialogTitle);
        TextView messageView = view.findViewById(R.id.dialogMessage);
        TextView cancelBtn = view.findViewById(R.id.btnCancel);
        TextView confirmBtn = view.findViewById(R.id.btnConfirm);

        titleView.setText(title);
        messageView.setText(message);
        confirmBtn.setText(positiveLabel);
        if (isDestructive) {
            confirmBtn.setBackgroundResource(R.drawable.bg_glass_button_danger);
            confirmBtn.setTextColor(ContextCompat.getColor(context, R.color.vaultix_danger));
        }

        GlassBounceHelper.attachAllButtons(cancelBtn, confirmBtn);

        cancelBtn.setOnClickListener(v -> {
            HapticHelper.tick(v);
            dialog.dismiss();
        });
        confirmBtn.setOnClickListener(v -> {
            HapticHelper.tick(v);
            dialog.dismiss();
            onConfirm.onConfirm();
        });

        dialog.setOnDismissListener(d -> setScreenBlur(context, false));

        dialog.setContentView(view);
        setScreenBlur(context, true);
        showSized(dialog, context, view);
    }

    public static void showSingleChoiceDialog(
            @NonNull Context context,
            @NonNull String title,
            @NonNull String[] options,
            int selectedIndex,
            @NonNull OnOptionSelectedListener listener
    ) {
        Dialog dialog = createGlassDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_glass_choice, null);

        TextView titleView = view.findViewById(R.id.dialogTitle);
        RadioGroup group = view.findViewById(R.id.choiceGroup);
        TextView cancelBtn = view.findViewById(R.id.btnCancel);

        titleView.setText(title);
        int textColor = ContextCompat.getColor(context, R.color.vaultix_text_primary);
        int accentColor = ContextCompat.getColor(context, R.color.vaultix_accent_violet);
        float density = context.getResources().getDisplayMetrics().density;
        int minHeightPx = (int) (48 * density);

        for (int i = 0; i < options.length; i++) {
            final int index = i;
            RadioButton rb = new RadioButton(context);
            rb.setId(View.generateViewId());
            rb.setText(options[i]);
            rb.setTextColor(textColor);
            rb.setButtonTintList(android.content.res.ColorStateList.valueOf(accentColor));
            rb.setTextSize(15f);
            rb.setMinHeight(minHeightPx);
            rb.setPadding((int) (12 * density), 0, (int) (8 * density), 0);
            rb.setChecked(i == selectedIndex);
            GlassBounceHelper.attachCard(rb);
            rb.setOnClickListener(v -> {
                HapticHelper.tick(v);
                dialog.dismiss();
                listener.onOptionSelected(index);
            });
            group.addView(rb, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
        }

        GlassBounceHelper.attachButton(cancelBtn);
        cancelBtn.setOnClickListener(v -> {
            HapticHelper.tick(v);
            dialog.dismiss();
        });

        dialog.setOnDismissListener(d -> setScreenBlur(context, false));

        dialog.setContentView(view);
        setScreenBlur(context, true);
        showSized(dialog, context, view);
    }

    public static void showPatternVerifyDialog(
            @NonNull Context context,
            @NonNull String title,
            @NonNull String message,
            @NonNull String positiveLabel,
            @NonNull OnPatternSubmitListener listener
    ) {
        Dialog dialog = createGlassDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_glass_pin, null);

        TextView titleView = view.findViewById(R.id.dialogTitle);
        TextView messageView = view.findViewById(R.id.dialogMessage);
        PatternLockView patternView = view.findViewById(R.id.dialogPatternView);
        TextView errorView = view.findViewById(R.id.pinError);
        TextView cancelBtn = view.findViewById(R.id.btnCancel);
        TextView confirmBtn = view.findViewById(R.id.btnConfirm);

        titleView.setText(title);
        messageView.setText(message);
        confirmBtn.setText(positiveLabel);
        patternView.setInputMode(PatternLockView.InputMode.UNLOCK);
        patternView.setShowStepNumbers(false);

        final PatternLockView.GestureType[] lastGesture =
                new PatternLockView.GestureType[] { PatternLockView.GestureType.CLICKED };

        patternView.setListener(new PatternLockView.Listener() {
            @Override
            public void onPatternProgress(
                    @NonNull String currentSequence,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                lastGesture[0] = gestureType;
                if (!currentSequence.isEmpty()) {
                    errorView.setVisibility(View.GONE);
                }
            }

            @Override
            public void onPatternComplete(
                    @NonNull String pattern,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                lastGesture[0] = gestureType;
                if (gestureType == PatternLockView.GestureType.JOINED) {
                    listener.onPatternSubmitted(pattern, gestureType, patternView, errorView, dialog);
                }
            }
        });

        GlassBounceHelper.attachAllButtons(cancelBtn, confirmBtn);

        cancelBtn.setOnClickListener(v -> {
            HapticHelper.tick(v);
            dialog.dismiss();
        });
        confirmBtn.setOnClickListener(v -> {
            HapticHelper.tick(v);
            String pattern = patternView.getCurrentPattern();
            listener.onPatternSubmitted(pattern, lastGesture[0], patternView, errorView, dialog);
        });

        dialog.setOnDismissListener(d -> setScreenBlur(context, false));

        dialog.setContentView(view);
        setScreenBlur(context, true);
        showSized(dialog, context, view);
    }

    private static Dialog createGlassDialog(Context context) {
        Dialog dialog = new Dialog(context, R.style.Theme_Vaultix_GlassDialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private static void showSized(Dialog dialog, Context context, View rootView) {
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = context.getResources().getDisplayMetrics().widthPixels;
            int maxWidth = (int) (460 * context.getResources().getDisplayMetrics().density);
            int targetWidth = Math.min((int) (screenW * 0.90f), maxWidth);
            window.setLayout(targetWidth, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        rootView.setAlpha(0f);
        rootView.setScaleX(0.92f);
        rootView.setScaleY(0.92f);
        rootView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(new OvershootInterpolator(0.7f))
                .start();
    }
}