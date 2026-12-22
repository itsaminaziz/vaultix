package com.example.ui.views;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * Full-screen photo viewer ImageView supporting pinch-to-zoom, double-tap zoom, pan while zoomed,
 * single-tap overlay toggle, and vertical swipe-down-to-dismiss at 1x scale.
 */
public class ZoomableImageView extends AppCompatImageView {

    public interface OnSingleTapListener {
        void onSingleTap();
    }

    public interface OnSwipeDismissListener {
        void onSwipeDismiss();
    }

    private static final float MIN_SCALE = 1f;
    private static final float DOUBLE_TAP_SCALE = 2.6f;
    private static final float MAX_SCALE = 5f;
    private static final float DISMISS_THRESHOLD_DP = 110f;

    private final Matrix drawMatrix = new Matrix();
    private final float[] matrixValues = new float[9];
    private final PointF lastTouch = new PointF();

    private float baseScale = 1f;
    private float currentZoom = 1f;
    private boolean isDragging = false;
    private float swipeStartY = 0f;
    private float swipeStartX = 0f;
    private boolean isVerticalDismissGesture = false;

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private OnSingleTapListener singleTapListener;
    private OnSwipeDismissListener swipeDismissListener;

    public ZoomableImageView(Context context) {
        super(context);
        init(context);
    }

    public ZoomableImageView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ZoomableImageView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setScaleType(ScaleType.MATRIX);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float targetZoom = Math.max(MIN_SCALE, Math.min(MAX_SCALE, currentZoom * factor));
                float appliedFactor = targetZoom / currentZoom;
                currentZoom = targetZoom;
                drawMatrix.postScale(appliedFactor, appliedFactor, detector.getFocusX(), detector.getFocusY());
                fixTranslationBounds();
                setImageMatrix(drawMatrix);
                return true;
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (singleTapListener != null) {
                    singleTapListener.onSingleTap();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (currentZoom > 1.05f) {
                    resetZoom();
                } else {
                    float factor = DOUBLE_TAP_SCALE / currentZoom;
                    currentZoom = DOUBLE_TAP_SCALE;
                    drawMatrix.postScale(factor, factor, e.getX(), e.getY());
                    fixTranslationBounds();
                    setImageMatrix(drawMatrix);
                }
                return true;
            }
        });
    }

    public void setOnSingleTapListener(@Nullable OnSingleTapListener listener) {
        this.singleTapListener = listener;
    }

    public void setOnSwipeDismissListener(@Nullable OnSwipeDismissListener listener) {
        this.swipeDismissListener = listener;
    }

    public void resetZoom() {
        currentZoom = 1f;
        setTranslationY(0f);
        setAlpha(1f);
        fitToView();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        fitToView();
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        super.setImageDrawable(drawable);
        currentZoom = 1f;
        fitToView();
    }

    private void fitToView() {
        Drawable drawable = getDrawable();
        int viewW = getWidth();
        int viewH = getHeight();
        if (drawable == null || viewW <= 0 || viewH <= 0) return;

        int dw = drawable.getIntrinsicWidth();
        int dh = drawable.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) return;

        float scaleX = (float) viewW / dw;
        float scaleY = (float) viewH / dh;
        baseScale = Math.min(scaleX, scaleY);

        float dx = (viewW - dw * baseScale) * 0.5f;
        float dy = (viewH - dh * baseScale) * 0.5f;

        drawMatrix.reset();
        drawMatrix.postScale(baseScale, baseScale);
        drawMatrix.postTranslate(dx, dy);
        currentZoom = 1f;
        setImageMatrix(drawMatrix);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastTouch.set(event.getX(), event.getY());
                swipeStartX = event.getRawX();
                swipeStartY = event.getRawY();
                isDragging = true;
                isVerticalDismissGesture = false;
                if (currentZoom > 1.02f && getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (scaleDetector.isInProgress()) {
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    break;
                }
                if (currentZoom > 1.02f && isDragging) {
                    float dx = event.getX() - lastTouch.x;
                    float dy = event.getY() - lastTouch.y;
                    drawMatrix.postTranslate(dx, dy);
                    fixTranslationBounds();
                    setImageMatrix(drawMatrix);
                    lastTouch.set(event.getX(), event.getY());
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                } else if (currentZoom <= 1.02f && event.getPointerCount() == 1) {
                    float rawDy = event.getRawY() - swipeStartY;
                    float rawDx = Math.abs(event.getRawX() - swipeStartX);
                    if (!isVerticalDismissGesture && rawDy > 24f && rawDy > rawDx * 1.4f) {
                        isVerticalDismissGesture = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    if (isVerticalDismissGesture) {
                        float clampedY = Math.max(0f, rawDy);
                        setTranslationY(clampedY);
                        float progress = Math.min(1f, clampedY / (getHeight() * 0.45f));
                        setAlpha(1f - progress * 0.55f);
                    }
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                if (isVerticalDismissGesture) {
                    float thresholdPx = DISMISS_THRESHOLD_DP * getResources().getDisplayMetrics().density;
                    if (getTranslationY() > thresholdPx && swipeDismissListener != null) {
                        swipeDismissListener.onSwipeDismiss();
                    } else {
                        animate().translationY(0f).alpha(1f).setDuration(180L).start();
                    }
                    isVerticalDismissGesture = false;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                break;
        }
        return true;
    }

    private void fixTranslationBounds() {
        Drawable drawable = getDrawable();
        if (drawable == null) return;

        RectF rect = new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
        drawMatrix.mapRect(rect);

        float viewW = getWidth();
        float viewH = getHeight();
        float deltaX = 0f;
        float deltaY = 0f;

        if (rect.width() <= viewW) {
            deltaX = (viewW - rect.width()) * 0.5f - rect.left;
        } else if (rect.left > 0) {
            deltaX = -rect.left;
        } else if (rect.right < viewW) {
            deltaX = viewW - rect.right;
        }

        if (rect.height() <= viewH) {
            deltaY = (viewH - rect.height()) * 0.5f - rect.top;
        } else if (rect.top > 0) {
            deltaY = -rect.top;
        } else if (rect.bottom < viewH) {
            deltaY = viewH - rect.bottom;
        }

        drawMatrix.postTranslate(deltaX, deltaY);
        drawMatrix.getValues(matrixValues);
    }
}
