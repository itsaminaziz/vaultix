package com.example.util;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.example.VaultixApp;

/**
 * Lightweight, zero-allocation haptic feedback dispatcher respecting Vaultix's
 * in-app "Haptic feedback" preference.
 */
public final class HapticHelper {

    private HapticHelper() {}

    public static boolean isEnabled(@Nullable Context context) {
        if (context == null) return false;
        Context app = context.getApplicationContext();
        if (app instanceof VaultixApp) {
            return ((VaultixApp) app).getContainer().getSettingsRepository().isHapticFeedbackEnabled();
        }
        return true;
    }

    /** Crisp micro-tick for buttons, filter chips, theme cards, and toggles. */
    public static void tick(@Nullable View view) {
        if (view == null || !isEnabled(view.getContext())) return;
        perform(view, HapticFeedbackConstants.CLOCK_TICK, 12L, 70);
    }

    /** Tactile pop for iOS-style dynamic dock bubble interactions. */
    public static void bubblePop(@Nullable View view) {
        if (view == null || !isEnabled(view.getContext())) return;
        int constant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? HapticFeedbackConstants.CONFIRM
                : HapticFeedbackConstants.CONTEXT_CLICK;
        perform(view, constant, 16L, 95);
    }

    /** Stronger tactile click for multi-select long-press. */
    public static void heavyClick(@Nullable View view) {
        if (view == null || !isEnabled(view.getContext())) return;
        perform(view, HapticFeedbackConstants.LONG_PRESS, 24L, 130);
    }

    /** Confirmation pulse played immediately when the user turns Haptic Feedback ON. */
    public static void confirmToggleOn(@Nullable View view) {
        if (view == null) return;
        int constant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? HapticFeedbackConstants.CONFIRM
                : HapticFeedbackConstants.CLOCK_TICK;
        perform(view, constant, 16L, 95);
    }

    /** Error pulse for wrong PIN attempts, respecting the user's haptic preference. */
    public static void error(@Nullable Context context) {
        if (context == null || !isEnabled(context)) return;
        Vibrator vibrator = ContextCompat.getSystemService(context, Vibrator.class);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK));
        } else {
            vibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    private static void perform(View view, int feedbackConstant, long fallbackMs, int amplitude) {
        boolean handled = view.performHapticFeedback(
                feedbackConstant,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        );
        if (!handled) {
            Vibrator vibrator = ContextCompat.getSystemService(view.getContext(), Vibrator.class);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                } else {
                    vibrator.vibrate(VibrationEffect.createOneShot(fallbackMs, amplitude));
                }
            }
        }
    }
}
