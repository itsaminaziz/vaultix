package com.example.ui.views;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.example.domain.model.ThemeMode;

/**
 * Miniature visual preview card for Light, Dark, and System (diagonal split) color modes,
 * matching the Settings/Popover reference layout while framing the active card with a pure
 * multi-layered glassy specular border (never a colored stroke).
 * Dispatches {@link #performClick()} synchronously on {@code ACTION_UP} for zero-latency theme ripples.
 */
public class ThemePreviewCardView extends View {

    private static final int COLOR_LIGHT_SURFACE = 0xFFFAF8F5;
    private static final int COLOR_LIGHT_LINE_PRIMARY = 0xFF7D7A75;
    private static final int COLOR_LIGHT_LINE_SECONDARY = 0xFFA6A29C;

    private static final int COLOR_DARK_SURFACE = 0xFF000000;
    private static final int COLOR_DARK_LINE_PRIMARY = 0xFF8E8E93;
    private static final int COLOR_DARK_LINE_SECONDARY = 0xFF52525B;

    private static final int COLOR_ACCENT_DOT = 0xFFDF7248;

    private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerGlassHaloFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerGlassRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerMicroEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint seamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF outerRingRect = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF barRect = new RectF();
    private final Path cardClipPath = new Path();
    private final Path topLeftHalfPath = new Path();
    private final Path bottomRightHalfPath = new Path();

    private float density;
    private int touchSlop;
    private float downX;
    private float downY;
    private boolean cancelledTap;
    private SpringAnimation scaleXAnim;
    private SpringAnimation scaleYAnim;

    private ThemeMode previewMode = ThemeMode.LIGHT;
    private boolean isCardSelected = false;
    private float selectionProgress = 0f;
    private ValueAnimator selectionAnimator;

    public ThemePreviewCardView(Context context) {
        super(context);
        init(context, null);
    }

    public ThemePreviewCardView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public ThemePreviewCardView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    private void init(Context context, @Nullable AttributeSet attrs) {
        setClickable(true);
        setFocusable(true);
        density = context.getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        dotPaint.setColor(COLOR_ACCENT_DOT);

        innerRimPaint.setStyle(Paint.Style.STROKE);
        innerRimPaint.setStrokeWidth(density);

        outerGlassRimPaint.setStyle(Paint.Style.STROKE);
        outerGlassRimPaint.setStrokeWidth(1.6f * density);

        outerMicroEdgePaint.setStyle(Paint.Style.STROKE);
        outerMicroEdgePaint.setStrokeWidth(0.7f * density);

        seamPaint.setStyle(Paint.Style.STROKE);
        seamPaint.setStrokeWidth(density);
        seamPaint.setColor(0x59FFFFFF);

        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, new int[] { android.R.attr.tag });
            String tag = a.getString(0);
            a.recycle();
            if ("dark".equalsIgnoreCase(tag)) {
                previewMode = ThemeMode.DARK;
            } else if ("system".equalsIgnoreCase(tag)) {
                previewMode = ThemeMode.SYSTEM;
            } else {
                previewMode = ThemeMode.LIGHT;
            }
        }

        scaleXAnim = new SpringAnimation(this, DynamicAnimation.SCALE_X)
                .setSpring(new SpringForce(1f).setDampingRatio(0.48f).setStiffness(450f));
        scaleYAnim = new SpringAnimation(this, DynamicAnimation.SCALE_Y)
                .setSpring(new SpringForce(1f).setDampingRatio(0.48f).setStiffness(450f));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return super.onTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            cancelledTap = false;
            scaleXAnim.getSpring().setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
            scaleYAnim.getSpring().setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
            scaleXAnim.animateToFinalPosition(0.92f);
            scaleYAnim.animateToFinalPosition(0.92f);
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (!cancelledTap && Math.hypot(event.getX() - downX, event.getY() - downY) > touchSlop) {
                cancelledTap = true;
                relaxSpring();
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            relaxSpring();
            float x = event.getX();
            float y = event.getY();
            boolean inside = x >= -touchSlop && x <= getWidth() + touchSlop
                    && y >= -touchSlop && y <= getHeight() + touchSlop;
            if (!cancelledTap && inside) {
                // Synchronous dispatch eliminates ScrollView's 64ms PREPRESSED & message-queue lag
                performClick();
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            cancelledTap = true;
            relaxSpring();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void relaxSpring() {
        scaleXAnim.getSpring().setDampingRatio(0.48f);
        scaleYAnim.getSpring().setDampingRatio(0.48f);
        scaleXAnim.animateToFinalPosition(1f);
        scaleYAnim.animateToFinalPosition(1f);
    }

    public void setPreviewMode(@NonNull ThemeMode mode) {
        if (this.previewMode != mode) {
            this.previewMode = mode;
            invalidate();
        }
    }

    /** Rebuilds selection glass halo shaders immediately when the host theme switches in-place. */
    public void refreshHostTheme() {
        rebuildSelectionShaders(getWidth(), getHeight());
        invalidate();
    }

    public void setCardSelected(boolean selected, boolean animate) {
        if (this.isCardSelected == selected && (!animate || selectionAnimator == null)) {
            float target = selected ? 1f : 0f;
            if (Math.abs(selectionProgress - target) < 0.01f) return;
        }
        this.isCardSelected = selected;
        setSelected(selected);
        float target = selected ? 1f : 0f;

        if (selectionAnimator != null) {
            selectionAnimator.cancel();
            selectionAnimator = null;
        }

        if (!animate) {
            selectionProgress = target;
            invalidate();
            return;
        }

        selectionAnimator = ValueAnimator.ofFloat(selectionProgress, target);
        selectionAnimator.setDuration(220L);
        selectionAnimator.setInterpolator(new DecelerateInterpolator());
        selectionAnimator.addUpdateListener(anim -> {
            selectionProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        selectionAnimator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredHeight = Math.round(64f * density);
        int resolvedWidth = resolveSize(Math.round(98f * density), widthMeasureSpec);
        int resolvedHeight = resolveSize(desiredHeight, heightMeasureSpec);
        setMeasuredDimension(resolvedWidth, resolvedHeight);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildSelectionShaders(w, h);
    }

    private void rebuildSelectionShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        boolean hostDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        float outerInset = 1.6f * density;
        float bottom = h - outerInset;
        int[] rimColors = hostDark
                ? new int[] { 0x73FFFFFF, 0x73FFFFFF, 0x73FFFFFF }
                : new int[] { 0xFFFFFFFF, 0x80FFFFFF, 0xEBFFFFFF };
        float[] rimStops = new float[] { 0f, 0.55f, 1f };

        outerGlassRimPaint.setShader(new LinearGradient(
                0f, outerInset, 0f, bottom, rimColors, rimStops, Shader.TileMode.CLAMP
        ));
        outerGlassHaloFillPaint.setColor(0xFFFFFFFF);
        outerGlassHaloFillPaint.setShader(new LinearGradient(
                0f, outerInset, 0f, bottom,
                hostDark ? 0x1FFFFFFF : 0x99FFFFFF,
                hostDark ? 0x1FFFFFFF : 0x4DFFFFFF,
                Shader.TileMode.CLAMP
        ));
        outerMicroEdgePaint.setColor(hostDark ? 0x80000000 : 0x26000000);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        boolean hostDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        float outerInset = 1.6f * density;
        float innerInset = 5.2f * density;
        outerRingRect.set(outerInset, outerInset, w - outerInset, h - outerInset);
        cardRect.set(innerInset, innerInset, w - innerInset, h - innerInset);

        float outerRadius = 17.5f * density;
        float innerRadius = 13.5f * density;

        // 1. Selected outer glassy frame (neutral specular glass, never colored!)
        if (selectionProgress > 0.01f) {
            int alpha = Math.round(selectionProgress * 255f);
            outerGlassHaloFillPaint.setAlpha(alpha);
            outerGlassRimPaint.setAlpha(alpha);
            outerMicroEdgePaint.setAlpha(Math.round(selectionProgress * (hostDark ? 110f : 48f)));

            canvas.drawRoundRect(outerRingRect, outerRadius, outerRadius, outerGlassHaloFillPaint);
            canvas.drawRoundRect(outerRingRect, outerRadius, outerRadius, outerGlassRimPaint);
            canvas.drawRoundRect(outerRingRect, outerRadius, outerRadius, outerMicroEdgePaint);
        }

        // 2. Clip to rounded preview card interior
        cardClipPath.reset();
        cardClipPath.addRoundRect(cardRect, innerRadius, innerRadius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(cardClipPath);

        if (previewMode == ThemeMode.LIGHT) {
            drawThemeHalf(canvas, false);
        } else if (previewMode == ThemeMode.DARK) {
            drawThemeHalf(canvas, true);
        } else {
            topLeftHalfPath.reset();
            topLeftHalfPath.moveTo(cardRect.left, cardRect.top);
            topLeftHalfPath.lineTo(cardRect.right, cardRect.top);
            topLeftHalfPath.lineTo(cardRect.left, cardRect.bottom);
            topLeftHalfPath.close();

            bottomRightHalfPath.reset();
            bottomRightHalfPath.moveTo(cardRect.right, cardRect.top);
            bottomRightHalfPath.lineTo(cardRect.right, cardRect.bottom);
            bottomRightHalfPath.lineTo(cardRect.left, cardRect.bottom);
            bottomRightHalfPath.close();

            canvas.save();
            canvas.clipPath(topLeftHalfPath);
            drawThemeHalf(canvas, false);
            canvas.restore();

            canvas.save();
            canvas.clipPath(bottomRightHalfPath);
            drawThemeHalf(canvas, true);
            canvas.restore();

            canvas.drawLine(
                    cardRect.left, cardRect.bottom,
                    cardRect.right, cardRect.top,
                    seamPaint
            );
        }
        canvas.restore();

        // 3. Neutral glassy inner border around the preview card
        innerRimPaint.setColor(hostDark ? 0x36FFFFFF : 0x22000000);
        canvas.drawRoundRect(cardRect, innerRadius, innerRadius, innerRimPaint);
    }

    private void drawThemeHalf(Canvas canvas, boolean dark) {
        surfacePaint.setColor(dark ? COLOR_DARK_SURFACE : COLOR_LIGHT_SURFACE);
        canvas.drawRect(cardRect, surfacePaint);

        float padLeft = cardRect.left + 11f * density;
        float topFirst = cardRect.top + 11.5f * density;
        float barHeight = 3.1f * density;
        float barRadius = barHeight * 0.5f;

        linePaint.setColor(dark ? COLOR_DARK_LINE_PRIMARY : COLOR_LIGHT_LINE_PRIMARY);
        barRect.set(
                padLeft,
                topFirst,
                padLeft + cardRect.width() * 0.40f,
                topFirst + barHeight
        );
        canvas.drawRoundRect(barRect, barRadius, barRadius, linePaint);

        linePaint.setColor(dark ? COLOR_DARK_LINE_SECONDARY : COLOR_LIGHT_LINE_SECONDARY);
        float topSecond = topFirst + 6.4f * density;
        barRect.set(
                padLeft,
                topSecond,
                padLeft + cardRect.width() * 0.28f,
                topSecond + barHeight
        );
        canvas.drawRoundRect(barRect, barRadius, barRadius, linePaint);

        float dotRadius = 5.2f * density;
        float dotCx = cardRect.right - 13.5f * density;
        float dotCy = cardRect.bottom - 12.5f * density;
        canvas.drawCircle(dotCx, dotCy, dotRadius, dotPaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (selectionAnimator != null) {
            selectionAnimator.cancel();
            selectionAnimator = null;
        }
        scaleXAnim.cancel();
        scaleYAnim.cancel();
        setScaleX(1f);
        setScaleY(1f);
        super.onDetachedFromWindow();
    }
}
