package com.example.ui.views;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import com.example.R;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * Applies cohesive Porcelain / Pure Black Glass styling to Material 3 switches and refreshes XML
 * glass drawables in-place across live {@code uiMode} configuration changes without hitting
 * {@link View#setBackgroundResource(int)}'s same-ID no-op cache or OEM Drawable caches.
 */
public final class GlassStyleHelper {

    private GlassStyleHelper() {}

    @NonNull
    public static Context createFreshThemeContext(@NonNull Context base) {
        Configuration freshConfig = new Configuration(base.getResources().getConfiguration());
        return base.createConfigurationContext(freshConfig);
    }

    public static void setFreshBackground(
            @NonNull View view,
            @NonNull Context freshCtx,
            @DrawableRes int drawableRes
    ) {
        int pl = view.getPaddingLeft();
        int pt = view.getPaddingTop();
        int pr = view.getPaddingRight();
        int pb = view.getPaddingBottom();

        Drawable loaded = ContextCompat.getDrawable(freshCtx, drawableRes);
        if (loaded != null) {
            Drawable.ConstantState cs = loaded.getConstantState();
            Drawable instance = cs != null
                    ? cs.newDrawable(freshCtx.getResources()).mutate()
                    : loaded.mutate();
            view.setBackground(instance);
        } else {
            view.setBackgroundResource(0);
            view.setBackgroundResource(drawableRes);
        }

        view.setPadding(pl, pt, pr, pb);
    }

    public static void styleSwitch(@NonNull MaterialSwitch materialSwitch) {
        styleSwitch(materialSwitch, materialSwitch.getContext());
    }

    public static void styleSwitch(
            @NonNull MaterialSwitch materialSwitch,
            @NonNull Context themeCtx
    ) {
        int accent = ContextCompat.getColor(themeCtx, R.color.vaultix_accent_violet);
        int trackOff = ContextCompat.getColor(themeCtx, R.color.vaultix_switch_track_off);
        int rimOutline = ContextCompat.getColor(themeCtx, R.color.vaultix_glass_rim_top);

        int[][] states = new int[][] {
                new int[] { android.R.attr.state_checked },
                new int[] { -android.R.attr.state_checked }
        };

        materialSwitch.setTrackTintList(new ColorStateList(
                states,
                new int[] { accent, trackOff }
        ));
        materialSwitch.setThumbTintList(new ColorStateList(
                states,
                new int[] { Color.WHITE, 0xFFF5F3F0 }
        ));
        materialSwitch.setTrackDecorationTintList(new ColorStateList(
                states,
                new int[] { Color.TRANSPARENT, rimOutline }
        ));
    }
}
