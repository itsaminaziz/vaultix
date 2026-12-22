package com.example.ui.views;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Attaches physical spring-based elastic press, bounce, and iOS-style circular glass bubbling
 * animations to interactive glass buttons, chips, cards, and toolbar icons with zero per-frame
 * allocations.
 */
public final class GlassBounceHelper {

    public enum Preset {
        /** Pill buttons & chips: noticeable liquid squish + lively spring rebound. */
        BUTTON(0.93f, 0.90f, 0.50f, 440f),
        /** Compact icon buttons: crisp symmetrical elastic dip + bounce. */
        ICON(0.86f, 0.86f, 0.48f, 480f),
        /** Wide settings rows & glass cards: subtle tactile yield. */
        CARD(0.972f, 0.965f, 0.62f, 460f),
        /** Theme preview mini-cards: playful elastic press. */
        THEME_CARD(0.92f, 0.92f, 0.48f, 430f);

        final float pressedScaleX;
        final float pressedScaleY;
        final float dampingRatio;
        final float stiffness;

        Preset(float pressedScaleX, float pressedScaleY, float dampingRatio, float stiffness) {
            this.pressedScaleX = pressedScaleX;
            this.pressedScaleY = pressedScaleY;
            this.dampingRatio = dampingRatio;
            this.stiffness = stiffness;
        }
    }

    private static final float BUBBLE_PRESS_SCALE = 0.94f;
    private static final float BUBBLE_PEAK_SCALE = 1.12f;
    private static final long BUBBLE_CREST_DELAY_MS = 54L;

    private GlassBounceHelper() {}

    public static void attachButton(@NonNull View view) {
        attach(view, Preset.BUTTON);
    }

    public static void attachIcon(@NonNull View view) {
        attach(view, Preset.ICON);
    }

    public static void attachCard(@NonNull View view) {
        attach(view, Preset.CARD);
    }

    /**
     * Attaches a slight iOS-style circular Liquid Glass bubbling animation on click:
     * gentle cushion on touch-down, followed by a smooth outward glass bubble swell ({@code 1.12x})
     * with a soft specular glass bloom that settles elastically back to rest.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attachBubbleIcon(@NonNull View view) {
        SpringAnimation scaleXAnim = new SpringAnimation(view, DynamicAnimation.SCALE_X)
                .setSpring(new SpringForce(1f).setDampingRatio(0.48f).setStiffness(390f));
        SpringAnimation scaleYAnim = new SpringAnimation(view, DynamicAnimation.SCALE_Y)
                .setSpring(new SpringForce(1f).setDampingRatio(0.48f).setStiffness(390f));

        float density = view.getResources().getDisplayMetrics().density;
        int touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        GlassBubbleBloomDrawable bloomDrawable = new GlassBubbleBloomDrawable(view, density);
        view.getOverlay().add(bloomDrawable);

        view.addOnLayoutChangeListener((v, left, top, right, bottom, oldL, oldT, oldR, oldB) ->
                bloomDrawable.setBounds(0, 0, right - left, bottom - top)
        );

        Runnable settleAfterCrest = () -> {
            scaleXAnim.getSpring().setStiffness(380f).setDampingRatio(0.48f);
            scaleYAnim.getSpring().setStiffness(380f).setDampingRatio(0.48f);
            scaleXAnim.animateToFinalPosition(1f);
            scaleYAnim.animateToFinalPosition(1f);
        };

        final ValueAnimator[] bloomHolder = new ValueAnimator[1];

        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                if (v.getWidth() > 0 && v.getHeight() > 0) {
                    bloomDrawable.setBounds(0, 0, v.getWidth(), v.getHeight());
                }
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                v.removeCallbacks(settleAfterCrest);
                if (bloomHolder[0] != null) {
                    bloomHolder[0].cancel();
                    bloomHolder[0] = null;
                }
                bloomDrawable.setBloomFraction(0f);
                scaleXAnim.cancel();
                scaleYAnim.cancel();
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        });

        view.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.removeCallbacks(settleAfterCrest);
                bloomDrawable.setBounds(0, 0, v.getWidth(), v.getHeight());
                scaleXAnim.getSpring()
                        .setStiffness(640f)
                        .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                scaleYAnim.getSpring()
                        .setStiffness(640f)
                        .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                scaleXAnim.animateToFinalPosition(BUBBLE_PRESS_SCALE);
                scaleYAnim.animateToFinalPosition(BUBBLE_PRESS_SCALE);
                animateBloom(bloomHolder, bloomDrawable, 0.35f, 80L);
            } else if (action == MotionEvent.ACTION_UP) {
                float x = event.getX();
                float y = event.getY();
                boolean inside = x >= -touchSlop && x <= v.getWidth() + touchSlop
                        && y >= -touchSlop && y <= v.getHeight() + touchSlop;
                v.removeCallbacks(settleAfterCrest);
                if (inside) {
                    // Smooth slight outward glass bubble expansion -> elastic liquid settle
                    scaleXAnim.getSpring()
                            .setStiffness(920f)
                            .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                    scaleYAnim.getSpring()
                            .setStiffness(920f)
                            .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                    scaleXAnim.animateToFinalPosition(BUBBLE_PEAK_SCALE);
                    scaleYAnim.animateToFinalPosition(BUBBLE_PEAK_SCALE);
                    v.postDelayed(settleAfterCrest, BUBBLE_CREST_DELAY_MS);
                    pulseBloomPop(bloomHolder, bloomDrawable);
                } else {
                    settleAfterCrest.run();
                    animateBloom(bloomHolder, bloomDrawable, 0f, 140L);
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                v.removeCallbacks(settleAfterCrest);
                settleAfterCrest.run();
                animateBloom(bloomHolder, bloomDrawable, 0f, 140L);
            }
            return false;
        });
    }

    public static void attachAllBubbleIcons(@NonNull View... views) {
        for (View v : views) {
            if (v != null) attachBubbleIcon(v);
        }
    }

    private static void animateBloom(
            ValueAnimator[] holder,
            GlassBubbleBloomDrawable drawable,
            float target,
            long durationMs
    ) {
        if (holder[0] != null) {
            holder[0].cancel();
        }
        ValueAnimator anim = ValueAnimator.ofFloat(drawable.getBloomFraction(), target);
        anim.setDuration(durationMs);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> drawable.setBloomFraction((float) a.getAnimatedValue()));
        holder[0] = anim;
        anim.start();
    }

    private static void pulseBloomPop(
            ValueAnimator[] holder,
            GlassBubbleBloomDrawable drawable
    ) {
        if (holder[0] != null) {
            holder[0].cancel();
        }
        float start = Math.max(0.35f, drawable.getBloomFraction());
        ValueAnimator anim = ValueAnimator.ofFloat(start, 1f, 0f);
        anim.setDuration(260L);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> drawable.setBloomFraction((float) a.getAnimatedValue()));
        holder[0] = anim;
        anim.start();
    }

    public static void attach(@NonNull View view, @NonNull Preset preset) {
        SpringAnimation scaleXAnim = createSpring(view, DynamicAnimation.SCALE_X, preset);
        SpringAnimation scaleYAnim = createSpring(view, DynamicAnimation.SCALE_Y, preset);

        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {}

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                scaleXAnim.cancel();
                scaleYAnim.cancel();
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        });

        attachTouchListener(view, preset, scaleXAnim, scaleYAnim);
    }

    public static void attachAllButtons(@NonNull View... views) {
        for (View v : views) {
            if (v != null) attachButton(v);
        }
    }

    public static void attachAllIcons(@NonNull View... views) {
        for (View v : views) {
            if (v != null) attachIcon(v);
        }
    }

    public static void attachAllCards(@NonNull View... views) {
        for (View v : views) {
            if (v != null) attachCard(v);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private static void attachTouchListener(
            View target,
            Preset preset,
            SpringAnimation scaleXAnim,
            SpringAnimation scaleYAnim
    ) {
        target.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                scaleXAnim.getSpring().setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                scaleYAnim.getSpring().setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                scaleXAnim.animateToFinalPosition(preset.pressedScaleX);
                scaleYAnim.animateToFinalPosition(preset.pressedScaleY);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scaleXAnim.getSpring().setDampingRatio(preset.dampingRatio);
                scaleYAnim.getSpring().setDampingRatio(preset.dampingRatio);
                scaleXAnim.animateToFinalPosition(1f);
                scaleYAnim.animateToFinalPosition(1f);
            }
            return false;
        });
    }

    private static SpringAnimation createSpring(
            View view,
            DynamicAnimation.ViewProperty property,
            Preset preset
    ) {
        SpringForce force = new SpringForce(1f)
                .setDampingRatio(preset.dampingRatio)
                .setStiffness(preset.stiffness);
        return new SpringAnimation(view, property).setSpring(force);
    }

    /**
     * Zero-allocation circular specular bloom drawn on the button's {@code ViewOverlay} during
     * bubbling clicks, adapting automatically between Light and Dark themes.
     */
    private static final class GlassBubbleBloomDrawable extends Drawable {
        private final View hostView;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ovalRect = new RectF();
        private final float strokeInset;
        private float bloomFraction = 0f;

        GlassBubbleBloomDrawable(View hostView, float density) {
            this.hostView = hostView;
            this.strokeInset = 0.8f * density;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(0xFFFFFFFF);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(1.3f * density);
            rimPaint.setColor(0xFFFFFFFF);
        }

        float getBloomFraction() {
            return bloomFraction;
        }

        void setBloomFraction(float fraction) {
            float clamped = Math.max(0f, Math.min(1f, fraction));
            if (Math.abs(this.bloomFraction - clamped) > 0.004f) {
                this.bloomFraction = clamped;
                invalidateSelf();
                hostView.invalidate();
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (bloomFraction <= 0.01f) return;
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;

            boolean isDark = (hostView.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

            ovalRect.set(strokeInset, strokeInset, w - strokeInset, h - strokeInset);
            int fillAlpha = Math.round(bloomFraction * (isDark ? 42f : 92f));
            int rimAlpha = Math.round(bloomFraction * (isDark ? 110f : 210f));

            fillPaint.setAlpha(fillAlpha);
            rimPaint.setAlpha(rimAlpha);
            canvas.drawOval(ovalRect, fillPaint);
            canvas.drawOval(ovalRect, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {}

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
