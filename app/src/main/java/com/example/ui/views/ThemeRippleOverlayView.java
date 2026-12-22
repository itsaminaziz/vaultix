package com.example.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Lightweight overlay view active only during theme transitions (`GONE` at rest).
 * Renders a soft, luminous glassy wave front synchronized with {@code createCircularReveal}.
 */
public class ThemeRippleOverlayView extends View {

    private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float density;
    private float maxGlowAlpha = 42f;
    private float maxRimAlpha = 135f;

    private float centerX;
    private float centerY;
    private float radius;
    private float progress;

    public ThemeRippleOverlayView(Context context) {
        super(context);
        init(context);
    }

    public ThemeRippleOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ThemeRippleOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        this.density = context.getResources().getDisplayMetrics().density;
        waveGlowPaint.setStyle(Paint.Style.STROKE);
        waveRimPaint.setStyle(Paint.Style.STROKE);
        resetDefaultThemeWaveStyle();
    }

    /** Restores the neutral white liquid-glass wave style used for theme transitions. */
    public void resetDefaultThemeWaveStyle() {
        setWaveStyle(0xFFFFFFFF, 0xFFFFFFFF, 14f, 1.6f, 42f, 135f);
    }

    /** Configures custom glow/rim colors, stroke widths (in dp), and peak alphas (0..255). */
    public void setWaveStyle(
            int glowColor,
            int rimColor,
            float glowStrokeDp,
            float rimStrokeDp,
            float maxGlowAlpha,
            float maxRimAlpha
    ) {
        waveGlowPaint.setColor((glowColor & 0x00FFFFFF) | 0xFF000000);
        waveGlowPaint.setStrokeWidth(glowStrokeDp * density);
        waveRimPaint.setColor((rimColor & 0x00FFFFFF) | 0xFF000000);
        waveRimPaint.setStrokeWidth(rimStrokeDp * density);
        this.maxGlowAlpha = maxGlowAlpha;
        this.maxRimAlpha = maxRimAlpha;
    }

    public void updateWave(float cx, float cy, float currentRadius, float normalizedProgress) {
        this.centerX = cx;
        this.centerY = cy;
        this.radius = currentRadius;
        this.progress = normalizedProgress;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (radius <= 0f) return;
        float fade = (float) Math.sin(Math.min(1f, Math.max(0f, progress)) * Math.PI);
        int glowAlpha = Math.round(maxGlowAlpha * fade);
        int rimAlpha = Math.round(maxRimAlpha * fade);
        if (glowAlpha > 0) {
            waveGlowPaint.setAlpha(glowAlpha);
            canvas.drawCircle(centerX, centerY, radius, waveGlowPaint);
        }
        if (rimAlpha > 0) {
            waveRimPaint.setAlpha(rimAlpha);
            canvas.drawCircle(centerX, centerY, radius, waveRimPaint);
        }
    }
}
