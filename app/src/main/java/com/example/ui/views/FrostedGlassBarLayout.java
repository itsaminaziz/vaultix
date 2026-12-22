package com.example.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Translucent Frosted Liquid Glass header bar that renders a real-time Gaussian backdrop blur
 * of scrolling content directly underneath its {@code @drawable/bg_glass_bar} surface in both
 * Light and Dark themes.
 */
public class FrostedGlassBarLayout extends LinearLayout {

    private GlassBackdropBlurHelper blurHelper;

    public FrostedGlassBarLayout(@NonNull Context context) {
        super(context);
        init(context);
    }

    public FrostedGlassBarLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FrostedGlassBarLayout(
            @NonNull Context context,
            @Nullable AttributeSet attrs,
            int defStyleAttr
    ) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        setWillNotDraw(false);
        blurHelper = new GlassBackdropBlurHelper(this, 0f, 0f);
    }

    public void setBlurSourceView(@Nullable View sourceView) {
        blurHelper.setBlurSourceView(sourceView);
    }

    public void reloadColors(@NonNull Context themeContext) {
        blurHelper.reloadColors(themeContext);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        blurHelper.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        blurHelper.onDetachedFromWindow();
        super.onDetachedFromWindow();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (GlassBackdropBlurHelper.isCapturingBackdrop()) {
            return;
        }
        blurHelper.drawBlurredBackdrop(canvas);
        super.draw(canvas);
    }
}
