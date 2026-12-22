package com.example.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.example.R;

/**
 * Ultra-low-overhead glassmorphism atmosphere backdrop:
 * - Light theme: throttled ~30fps sinusoidal drift with zero per-frame allocations.
 * - Dark theme (solid black, zero blobs/gradients): completely stops frame ticks (0% CPU/GPU) and
 *   draws a pure solid {@code #FF000000} black canvas.
 * - Supports live in-place {@link #reloadPalette()} during smooth circular theme transitions.
 */
public class AnimatedGradientBackgroundView extends View {

    private static final long FRAME_DELAY_MS = 33L;
    private static final double PERIOD_MS = 26_000.0;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint blob1Paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint blob2Paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint blob3Paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    private final Matrix shaderMatrix = new Matrix();
    private RadialGradient blob1Shader;
    private RadialGradient blob2Shader;
    private RadialGradient blob3Shader;

    private int colorTop;
    private int colorMid;
    private int colorBottom;
    private int blobViolet;
    private int blobTeal;
    private int blobIndigo;
    private boolean isStaticSolid = false;

    private float r1;
    private float r2;
    private float r3;
    private long startUptimeMs;
    private boolean isRunning = false;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRunning || isStaticSolid) return;
            invalidate();
            postDelayed(this, FRAME_DELAY_MS);
        }
    };

    public AnimatedGradientBackgroundView(Context context) {
        super(context);
        init(context);
    }

    public AnimatedGradientBackgroundView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public AnimatedGradientBackgroundView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        startUptimeMs = SystemClock.uptimeMillis();
        loadColors(context);
    }

    private void loadColors(Context context) {
        colorTop = ContextCompat.getColor(context, R.color.vaultix_bg_top);
        colorMid = ContextCompat.getColor(context, R.color.vaultix_bg_mid);
        colorBottom = ContextCompat.getColor(context, R.color.vaultix_bg_bottom);
        blobViolet = ContextCompat.getColor(context, R.color.vaultix_blob_violet);
        blobTeal = ContextCompat.getColor(context, R.color.vaultix_blob_teal);
        blobIndigo = ContextCompat.getColor(context, R.color.vaultix_blob_indigo);

        isStaticSolid = (colorTop == colorMid && colorMid == colorBottom)
                && Color.alpha(blobViolet) == 0
                && Color.alpha(blobTeal) == 0
                && Color.alpha(blobIndigo) == 0;
    }

    /** Reloads theme resources in-place without recreating the Activity window. */
    public void reloadPalette() {
        loadColors(getContext());
        rebuildShaders(getWidth(), getHeight());
        updateRunningState();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildShaders(w, h);
    }

    private void rebuildShaders(int w, int h) {
        if (isStaticSolid) {
            bgPaint.setShader(null);
            bgPaint.setColor(colorTop);
            blob1Shader = null;
            blob2Shader = null;
            blob3Shader = null;
            blob1Paint.setShader(null);
            blob2Paint.setShader(null);
            blob3Paint.setShader(null);
            return;
        }

        if (w <= 0 || h <= 0) return;

        bgPaint.setShader(new LinearGradient(
                0f, 0f, w * 0.45f, h,
                new int[] { colorTop, colorMid, colorBottom },
                new float[] { 0f, 0.52f, 1f },
                Shader.TileMode.CLAMP
        ));

        float maxDim = Math.max(w, h);
        r1 = maxDim * 0.54f;
        r2 = maxDim * 0.50f;
        r3 = maxDim * 0.42f;

        blob1Shader = new RadialGradient(
                0f, 0f, r1,
                new int[] { blobViolet, Color.TRANSPARENT },
                new float[] { 0f, 1f },
                Shader.TileMode.CLAMP
        );
        blob2Shader = new RadialGradient(
                0f, 0f, r2,
                new int[] { blobTeal, Color.TRANSPARENT },
                new float[] { 0f, 1f },
                Shader.TileMode.CLAMP
        );
        blob3Shader = new RadialGradient(
                0f, 0f, r3,
                new int[] { blobIndigo, Color.TRANSPARENT },
                new float[] { 0f, 1f },
                Shader.TileMode.CLAMP
        );

        blob1Paint.setShader(blob1Shader);
        blob2Paint.setShader(blob2Shader);
        blob3Paint.setShader(blob3Shader);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateRunningState();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopDrift();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateRunningState();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateRunningState();
    }

    private void updateRunningState() {
        boolean shouldRun = !isStaticSolid
                && isAttachedToWindow()
                && getWindowVisibility() == VISIBLE
                && getVisibility() == VISIBLE;
        if (shouldRun && !isRunning) {
            isRunning = true;
            removeCallbacks(tickRunnable);
            postDelayed(tickRunnable, FRAME_DELAY_MS);
        } else if (!shouldRun && isRunning) {
            stopDrift();
        }
    }

    private void stopDrift() {
        isRunning = false;
        removeCallbacks(tickRunnable);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (isStaticSolid) {
            canvas.drawColor(colorTop);
            return;
        }

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || blob1Shader == null) return;

        canvas.drawRect(0f, 0f, w, h, bgPaint);

        double phase = ((SystemClock.uptimeMillis() - startUptimeMs) % (long) PERIOD_MS)
                / PERIOD_MS * (Math.PI * 2.0);

        float x1 = w * (0.16f + 0.08f * (float) Math.sin(phase));
        float y1 = h * (0.15f + 0.06f * (float) Math.cos(phase));
        shaderMatrix.setTranslate(x1, y1);
        blob1Shader.setLocalMatrix(shaderMatrix);
        canvas.drawCircle(x1, y1, r1, blob1Paint);

        float x2 = w * (0.85f + 0.07f * (float) Math.cos(phase * 0.85));
        float y2 = h * (0.82f + 0.06f * (float) Math.sin(phase * 0.85));
        shaderMatrix.setTranslate(x2, y2);
        blob2Shader.setLocalMatrix(shaderMatrix);
        canvas.drawCircle(x2, y2, r2, blob2Paint);

        float x3 = w * (0.50f + 0.09f * (float) Math.sin(phase + 1.5));
        float y3 = h * (0.46f + 0.07f * (float) Math.cos(phase + 1.5));
        shaderMatrix.setTranslate(x3, y3);
        blob3Shader.setLocalMatrix(shaderMatrix);
        canvas.drawCircle(x3, y3, r3, blob3Paint);
    }
}
