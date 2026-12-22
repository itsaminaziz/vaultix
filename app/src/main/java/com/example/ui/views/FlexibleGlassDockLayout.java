package com.example.ui.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.example.R;
import com.example.util.HapticHelper;

/**
 * Floating iOS-style Liquid Glass dynamic navigation bar:
 * 1. Whole-bar elastic flex (scaleX/scaleY/translationX/translationY) toward touch interactions.
 * 2. Refractive 3D Liquid Glass bubble that glides & swells with spring physics whenever any of
 *    its 3 buttons (Settings, Add, Theme) is touched, scrubbed across, or clicked.
 * 3. Pure neutral specular glass borders — zero colored strokes.
 */
public class FlexibleGlassDockLayout extends LinearLayout {

    public interface OnDockItemSelectedListener {
        void onDockItemClicked(int index, @NonNull View itemView);
    }

    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF bubbleRect = new RectF();
    private final RectF sheenRect = new RectF();
    private final Path clipPath = new Path();
    private final Handler settleHandler = new Handler(Looper.getMainLooper());

    private float density;
    private int touchSlop;
    private boolean isDarkTheme;
    private GlassBackdropBlurHelper blurHelper;

    private int bubbleTopColor;
    private int bubbleBottomColor;
    private int rimTopColor;
    private int rimMidColor;
    private int rimBottomColor;
    private int outerEdgeColor;
    private int sheenColor;
    private int shadowColor;
    private float cachedGradientTop = Float.NaN;
    private float cachedGradientBottom = Float.NaN;

    private final FloatValueHolder centerXHolder = new FloatValueHolder(0f);
    private final FloatValueHolder widthHolder = new FloatValueHolder(0f);
    private final FloatValueHolder bubbleScaleXHolder = new FloatValueHolder(1f);
    private final FloatValueHolder bubbleScaleYHolder = new FloatValueHolder(1f);

    private SpringAnimation centerXSpring;
    private SpringAnimation widthSpring;
    private SpringAnimation bubbleScaleXSpring;
    private SpringAnimation bubbleScaleYSpring;

    private SpringAnimation barScaleXSpring;
    private SpringAnimation barScaleYSpring;
    private SpringAnimation barTransXSpring;
    private SpringAnimation barTransYSpring;

    private float bubbleAlpha = 0f;
    private ValueAnimator alphaAnimator;

    private int activeSlot = -1;
    private int pinnedSlot = -1;
    private float downX;

    @Nullable
    private OnDockItemSelectedListener itemSelectedListener;

    private final Runnable autoRelaxRunnable = () -> {
        if (pinnedSlot >= 0) {
            glideBubbleToSlot(pinnedSlot, false, true);
            animateChildFocus(pinnedSlot, false);
        } else {
            animateBubbleAlpha(0f, 260L);
            animateChildFocus(-1, false);
            activeSlot = -1;
        }
    };

    public FlexibleGlassDockLayout(Context context) {
        super(context);
        init(context);
    }

    public FlexibleGlassDockLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FlexibleGlassDockLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        density = context.getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(1.3f * density);

        outerEdgePaint.setStyle(Paint.Style.STROKE);
        outerEdgePaint.setStrokeWidth(0.55f * density);

        blurHelper = new GlassBackdropBlurHelper(this, 38f, 0.5f);
        reloadColors(context);
        initSprings();
    }

    public void setBlurSourceView(@Nullable View sourceView) {
        if (blurHelper != null) {
            blurHelper.setBlurSourceView(sourceView);
        }
    }

    public void reloadColors(@NonNull Context context) {
        isDarkTheme = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        if (blurHelper != null) {
            blurHelper.reloadColors(context);
        }
        bubbleTopColor = ContextCompat.getColor(context, R.color.vaultix_glass_bubble_top);
        bubbleBottomColor = ContextCompat.getColor(context, R.color.vaultix_glass_bubble_bottom);
        rimTopColor = isDarkTheme ? 0x42FFFFFF : 0xFFFFFFFF;
        rimMidColor = isDarkTheme ? 0x42FFFFFF : 0xCCFFFFFF;
        rimBottomColor = isDarkTheme ? 0x42FFFFFF : 0xF5FFFFFF;
        outerEdgeColor = isDarkTheme ? 0x00000000 : 0x12000000;
        sheenColor = isDarkTheme ? 0x00000000 : 0xFFFFFFFF;
        shadowColor = 0x00000000;

        outerEdgePaint.setColor(outerEdgeColor);
        sheenPaint.setColor(sheenColor);
        shadowPaint.setColor(shadowColor);
        cachedGradientTop = Float.NaN;
        cachedGradientBottom = Float.NaN;
        invalidate();
    }

    private void initSprings() {
        centerXSpring = new SpringAnimation(centerXHolder)
                .setSpring(new SpringForce()
                        .setDampingRatio(0.68f)
                        .setStiffness(390f));
        centerXSpring.addUpdateListener((anim, value, velocity) -> invalidate());

        widthSpring = new SpringAnimation(widthHolder)
                .setSpring(new SpringForce()
                        .setDampingRatio(0.74f)
                        .setStiffness(420f));
        widthSpring.addUpdateListener((anim, value, velocity) -> invalidate());

        bubbleScaleXSpring = new SpringAnimation(bubbleScaleXHolder)
                .setSpring(new SpringForce(1f)
                        .setDampingRatio(0.46f)
                        .setStiffness(430f));
        bubbleScaleXSpring.addUpdateListener((anim, value, velocity) -> invalidate());

        bubbleScaleYSpring = new SpringAnimation(bubbleScaleYHolder)
                .setSpring(new SpringForce(1f)
                        .setDampingRatio(0.44f)
                        .setStiffness(430f));
        bubbleScaleYSpring.addUpdateListener((anim, value, velocity) -> invalidate());

        barScaleXSpring = new SpringAnimation(this, DynamicAnimation.SCALE_X)
                .setSpring(new SpringForce(1f).setDampingRatio(0.50f).setStiffness(420f));
        barScaleYSpring = new SpringAnimation(this, DynamicAnimation.SCALE_Y)
                .setSpring(new SpringForce(1f).setDampingRatio(0.50f).setStiffness(420f));
        barTransXSpring = new SpringAnimation(this, DynamicAnimation.TRANSLATION_X)
                .setSpring(new SpringForce(0f).setDampingRatio(0.52f).setStiffness(400f));
        barTransYSpring = new SpringAnimation(this, DynamicAnimation.TRANSLATION_Y)
                .setSpring(new SpringForce(0f).setDampingRatio(0.52f).setStiffness(400f));
    }

    public void setOnDockItemSelectedListener(@Nullable OnDockItemSelectedListener listener) {
        this.itemSelectedListener = listener;
        for (int i = 0; i < getChildCount(); i++) {
            final int index = i;
            View child = getChildAt(i);
            child.setStateListAnimator(null);
            child.setOnClickListener(v -> triggerBubbleClick(index, true));
        }
    }

    /**
     * Pins the liquid glass bubble onto a specific slot (e.g. slot 2 while the Theme popover is
     * open), or unpins ({@code -1}) so the bubble gently relaxes when closed.
     */
    public void setPinnedSlot(int slotIndex) {
        this.pinnedSlot = slotIndex;
        settleHandler.removeCallbacks(autoRelaxRunnable);
        if (slotIndex >= 0 && slotIndex < getChildCount()) {
            post(() -> {
                if (pinnedSlot == slotIndex && getWidth() > 0) {
                    glideBubbleToSlot(slotIndex, false, bubbleAlpha > 0.08f);
                    animateBubbleAlpha(1f, 180L);
                    bubbleScaleXSpring.animateToFinalPosition(1f);
                    bubbleScaleYSpring.animateToFinalPosition(1f);
                    animateChildFocus(slotIndex, false);
                }
            });
        } else {
            animateBubbleAlpha(0f, 220L);
            bubbleScaleXSpring.animateToFinalPosition(1f);
            bubbleScaleYSpring.animateToFinalPosition(1f);
            animateChildFocus(-1, false);
            activeSlot = -1;
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            int touched = findSlotAt(downX);
            if (touched >= 0) {
                onFingerDownSlot(touched);
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (Math.abs(ev.getX() - downX) > touchSlop) {
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (action == MotionEvent.ACTION_CANCEL) {
                onFingerReleasedCancel();
            } else {
                relaxBarFlex();
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            int slot = findSlotAt(event.getX());
            if (slot >= 0) {
                onFingerDownSlot(slot);
                return true;
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            int slot = findSlotAt(event.getX());
            if (slot >= 0 && slot != activeSlot) {
                HapticHelper.tick(this);
                onFingerScrubToSlot(slot);
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            int slot = findSlotAt(event.getX());
            boolean insideVertical = event.getY() >= -24f * density
                    && event.getY() <= getHeight() + 24f * density;
            relaxBarFlex();
            if (insideVertical && slot >= 0) {
                performClick();
                triggerBubbleClick(slot, true);
            } else {
                onFingerReleasedCancel();
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            onFingerReleasedCancel();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void onFingerDownSlot(int slot) {
        settleHandler.removeCallbacks(autoRelaxRunnable);
        boolean shouldGlide = bubbleAlpha > 0.08f && activeSlot >= 0 && activeSlot != slot;
        activeSlot = slot;

        glideBubbleToSlot(slot, true, shouldGlide);
        animateBubbleAlpha(1f, 120L);
        bubbleScaleXSpring.getSpring().setDampingRatio(0.56f);
        bubbleScaleYSpring.getSpring().setDampingRatio(0.54f);
        bubbleScaleXSpring.animateToFinalPosition(1.08f);
        bubbleScaleYSpring.animateToFinalPosition(1.16f);

        flexBarTowardSlot(slot);
        animateChildFocus(slot, true);
    }

    private void onFingerScrubToSlot(int slot) {
        settleHandler.removeCallbacks(autoRelaxRunnable);
        activeSlot = slot;
        glideBubbleToSlot(slot, true, true);
        bubbleScaleXSpring.animateToFinalPosition(1.10f);
        bubbleScaleYSpring.animateToFinalPosition(1.18f);
        flexBarTowardSlot(slot);
        animateChildFocus(slot, true);
    }

    private void triggerBubbleClick(int slot, boolean notifyListener) {
        if (slot < 0 || slot >= getChildCount()) return;
        settleHandler.removeCallbacks(autoRelaxRunnable);

        boolean shouldGlide = bubbleAlpha > 0.08f && activeSlot >= 0 && activeSlot != slot;
        activeSlot = slot;
        glideBubbleToSlot(slot, false, shouldGlide);
        animateBubbleAlpha(1f, 90L);

        // Signature iOS Liquid Glass elastic bubble pop!
        HapticHelper.bubblePop(this);
        bubbleScaleXHolder.setValue(1.14f);
        bubbleScaleYHolder.setValue(1.22f);
        bubbleScaleXSpring.getSpring().setDampingRatio(0.42f);
        bubbleScaleYSpring.getSpring().setDampingRatio(0.40f);
        bubbleScaleXSpring.animateToFinalPosition(1f);
        bubbleScaleYSpring.animateToFinalPosition(1f);

        // Elastic pulse on the dock bar itself
        flexBarPulse(slot);
        animateChildFocus(slot, false);

        View targetChild = getChildAt(slot);
        if (notifyListener && itemSelectedListener != null) {
            itemSelectedListener.onDockItemClicked(slot, targetChild);
        }

        if (pinnedSlot != slot) {
            settleHandler.postDelayed(autoRelaxRunnable, 460L);
        }
    }

    private void onFingerReleasedCancel() {
        relaxBarFlex();
        bubbleScaleXSpring.animateToFinalPosition(1f);
        bubbleScaleYSpring.animateToFinalPosition(1f);
        settleHandler.removeCallbacks(autoRelaxRunnable);
        settleHandler.postDelayed(autoRelaxRunnable, 180L);
    }

    private void glideBubbleToSlot(int slot, boolean pressed, boolean animateWithSpring) {
        if (slot < 0 || slot >= getChildCount()) return;
        View child = getChildAt(slot);
        if (child.getWidth() <= 0) return;

        float targetCenterX = child.getLeft() + child.getWidth() * 0.5f;
        float targetWidth = Math.max(child.getWidth() - 6f * density, 64f * density);
        if (pressed) {
            targetWidth += 4f * density;
        }

        if (!animateWithSpring || centerXHolder.getValue() <= 0f) {
            centerXSpring.cancel();
            widthSpring.cancel();
            centerXHolder.setValue(targetCenterX);
            widthHolder.setValue(targetWidth);
            invalidate();
        } else {
            centerXSpring.animateToFinalPosition(targetCenterX);
            widthSpring.animateToFinalPosition(targetWidth);
        }
    }

    private void flexBarTowardSlot(int slot) {
        int count = getChildCount();
        if (count <= 0) return;
        float normalized = count == 1 ? 0f : (slot / (float) (count - 1)) * 2f - 1f; // -1, 0, +1
        if (Math.abs(normalized) < 0.2f) {
            // Center button: upward buoyant plump
            barScaleXSpring.animateToFinalPosition(1.028f);
            barScaleYSpring.animateToFinalPosition(1.042f);
            barTransXSpring.animateToFinalPosition(0f);
            barTransYSpring.animateToFinalPosition(-2.2f * density);
        } else {
            // Side buttons: lateral elastic stretch toward finger
            barScaleXSpring.animateToFinalPosition(1.026f);
            barScaleYSpring.animateToFinalPosition(0.976f);
            barTransXSpring.animateToFinalPosition(normalized * 3.5f * density);
            barTransYSpring.animateToFinalPosition(-1.2f * density);
        }
    }

    private void flexBarPulse(int slot) {
        int count = getChildCount();
        float normalized = count <= 1 ? 0f : (slot / (float) (count - 1)) * 2f - 1f;
        setScaleX(1.032f);
        setScaleY(Math.abs(normalized) < 0.2f ? 1.05f : 0.972f);
        setTranslationX(normalized * 3.8f * density);
        setTranslationY(-2.4f * density);
        relaxBarFlex();
    }

    private void relaxBarFlex() {
        barScaleXSpring.animateToFinalPosition(1f);
        barScaleYSpring.animateToFinalPosition(1f);
        barTransXSpring.animateToFinalPosition(0f);
        barTransYSpring.animateToFinalPosition(0f);
    }

    private void animateChildFocus(int focusedSlot, boolean pressed) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            boolean isTarget = (i == focusedSlot);
            float targetScale = isTarget ? (pressed ? 1.09f : 1.05f) : (focusedSlot >= 0 ? 0.96f : 1f);
            float targetTransY = isTarget ? (-2.2f * density) : 0f;
            child.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .translationY(targetTransY)
                    .setDuration(200L)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        }
    }

    private void animateBubbleAlpha(float target, long durationMs) {
        if (alphaAnimator != null) {
            alphaAnimator.cancel();
        }
        if (Math.abs(bubbleAlpha - target) < 0.01f) {
            bubbleAlpha = target;
            invalidate();
            return;
        }
        alphaAnimator = ValueAnimator.ofFloat(bubbleAlpha, target);
        alphaAnimator.setDuration(durationMs);
        alphaAnimator.addUpdateListener(anim -> {
            bubbleAlpha = (float) anim.getAnimatedValue();
            invalidate();
        });
        alphaAnimator.start();
    }

    private int findSlotAt(float x) {
        int count = getChildCount();
        if (count == 0) return -1;
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (x >= child.getLeft() && x <= child.getRight()) {
                return i;
            }
        }
        if (x < getChildAt(0).getLeft()) return 0;
        return count - 1;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (blurHelper != null) {
            blurHelper.onAttachedToWindow();
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (GlassBackdropBlurHelper.isCapturingBackdrop()) {
            return;
        }
        if (blurHelper != null) {
            blurHelper.drawBlurredBackdrop(canvas);
        }
        super.draw(canvas);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (bubbleAlpha > 0.01f && widthHolder.getValue() > 0f && getHeight() > 0) {
            drawLiquidGlassBubble(canvas);
        }
        super.dispatchDraw(canvas);
    }

    private void drawLiquidGlassBubble(Canvas canvas) {
        float cx = centerXHolder.getValue();
        float cy = getHeight() * 0.5f;
        float baseW = widthHolder.getValue() * 1.15f; // Slightly wider to match curve
        float baseH = getHeight() - 10f * density;

        float halfW = (baseW * 0.5f) * bubbleScaleXHolder.getValue();
        float halfH = (baseH * 0.5f) * bubbleScaleYHolder.getValue();

        bubbleRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        float radius = Math.min(bubbleRect.height() * 0.5f, 34f * density);

        if (Float.isNaN(cachedGradientTop)
                || Float.isNaN(cachedGradientBottom)
                || Math.abs(cachedGradientTop - bubbleRect.top) > 0.5f
                || Math.abs(cachedGradientBottom - bubbleRect.bottom) > 0.5f) {
            cachedGradientTop = bubbleRect.top;
            cachedGradientBottom = bubbleRect.bottom;
            fillPaint.setColor(0xFFFFFFFF);
            fillPaint.setShader(new LinearGradient(
                    0f, bubbleRect.top, 0f, bubbleRect.bottom,
                    bubbleTopColor, bubbleBottomColor,
                    Shader.TileMode.CLAMP
            ));
            rimPaint.setColor(0xFFFFFFFF);
            rimPaint.setShader(new LinearGradient(
                    0f, bubbleRect.top, 0f, bubbleRect.bottom,
                    new int[] { rimTopColor, rimMidColor, rimBottomColor },
                    new float[] { 0f, 0.55f, 1f },
                    Shader.TileMode.CLAMP
            ));
        }

        int alphaInt = Math.max(0, Math.min(255, Math.round(bubbleAlpha * 255f)));
        fillPaint.setAlpha(alphaInt);
        rimPaint.setAlpha(alphaInt);
        outerEdgePaint.setAlpha(Math.round(((outerEdgeColor >>> 24) / 255f) * alphaInt));
        sheenPaint.setAlpha(Math.round(((sheenColor >>> 24) / 255f) * alphaInt));

        // 1. Refractive translucent liquid glass body (pure bright crystal glass, zero dark halo)
        canvas.drawRoundRect(bubbleRect, radius, radius, fillPaint);

        // 3. Top inner specular highlight glint (clipped inside capsule)
        float sheenInset = Math.min(halfW * 0.42f, 22f * density);
        if (bubbleRect.width() > sheenInset * 2f + 8f * density) {
            clipPath.reset();
            clipPath.addRoundRect(bubbleRect, radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
            sheenRect.set(
                    bubbleRect.left + sheenInset,
                    bubbleRect.top + 1.2f * density,
                    bubbleRect.right - sheenInset,
                    bubbleRect.top + 2.5f * density
            );
            canvas.drawRoundRect(sheenRect, density, density, sheenPaint);
            canvas.restore();
        }

        // 4. Neutral glassy specular rim + micro outer edge (no colored border)
        canvas.drawRoundRect(bubbleRect, radius, radius, rimPaint);
        canvas.drawRoundRect(bubbleRect, radius, radius, outerEdgePaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (blurHelper != null) {
            blurHelper.onDetachedFromWindow();
        }
        settleHandler.removeCallbacks(autoRelaxRunnable);
        if (alphaAnimator != null) alphaAnimator.cancel();
        centerXSpring.cancel();
        widthSpring.cancel();
        bubbleScaleXSpring.cancel();
        bubbleScaleYSpring.cancel();
        barScaleXSpring.cancel();
        barScaleYSpring.cancel();
        barTransXSpring.cancel();
        barTransYSpring.cancel();
        super.onDetachedFromWindow();
    }
}
