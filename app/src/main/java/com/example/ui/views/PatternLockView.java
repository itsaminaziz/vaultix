package com.example.ui.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.OvershootInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.example.R;
import com.example.util.HapticHelper;
import java.util.ArrayList;
import java.util.List;

/**
 * Vaultix Dual-Gesture 3x3 Liquid Glass Pattern Lock View.
 *
 * <ul>
 *   <li><b>{@link GestureType#CLICKED}</b>: User taps individual nodes one-by-one without dragging
 *       connecting lines -> authenticates the real owner and unlocks the real vault.</li>
 *   <li><b>{@link GestureType#JOINED}</b>: User drags/connects across nodes like a conventional
 *       pattern lock ->
 *       <ul>
 *         <li>Wrong pattern: immediate intruder detection &amp; silent photo capture on 1st attempt.</li>
 *         <li>Correct pattern: plausible-deniability Decoy Mode (opens vault completely empty).</li>
 *       </ul>
 *   </li>
 * </ul>
 */
public class PatternLockView extends View {

    public enum InputMode {
        /** Allows both individual dot clicks (real unlock) and dragged lines (decoy / intruder). */
        UNLOCK,
        /** Setup &amp; Change Pattern mode: accepts individual dot clicks only; rejects drags. */
        TAP_ONLY
    }

    public enum GestureType {
        CLICKED,
        JOINED
    }

    public interface Listener {
        default void onPatternProgress(@NonNull String currentSequence, @NonNull GestureType gestureType) {}
        void onPatternComplete(@NonNull String pattern, @NonNull GestureType gestureType);
        default void onDragRejectedInTapOnlyMode() {}
    }

    private static final int GRID_SIZE = 3;
    private static final int NODE_COUNT = 9;
    private static final long INACTIVITY_RESET_MS = 3800L;

    private final float density;
    private final float scaledDensity;
    private final float touchSlop;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final float[] nodeCenterX = new float[NODE_COUNT];
    private final float[] nodeCenterY = new float[NODE_COUNT];
    private final float[] nodeScale = new float[NODE_COUNT];
    private final ValueAnimator[] nodeAnimators = new ValueAnimator[NODE_COUNT];
    private final LinearGradient[] idleBubbleGradients = new LinearGradient[NODE_COUNT];
    private final LinearGradient[] activeBubbleGradients = new LinearGradient[NODE_COUNT];

    private final List<Integer> activeNodes = new ArrayList<>(NODE_COUNT);
    private final Path connectionPath = new Path();

    private final Paint bubbleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coreDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stepTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int colorBubbleTop;
    private int colorBubbleBottom;
    private int colorActiveBubbleTop;
    private int colorActiveBubbleBottom;
    private int colorBubbleRim;
    private int colorBubbleEdge;
    private int colorIdleDot;
    private int colorAccent;
    private int colorAccentSoft;
    private int colorSuccess;
    private int colorSuccessSoft;
    private int colorDanger;
    private int colorDangerSoft;

    private float cellSize = 0f;
    private float nodeBubbleRadius = 0f;
    private float hitRadius = 0f;

    private InputMode inputMode = InputMode.UNLOCK;
    private int targetClickLength = 0;
    private boolean showStepNumbers = false;
    private boolean inputEnabled = true;
    private boolean isErrorState = false;
    private boolean isSuccessState = false;

    private int downNodeIndex = -1;
    private float downTouchX = 0f;
    private float downTouchY = 0f;
    private float currentDragX = 0f;
    private float currentDragY = 0f;
    private boolean isDraggingGesture = false;
    private boolean hasActivePointer = false;
    private GestureType activeGestureType = GestureType.CLICKED;

    @Nullable
    private Listener listener;

    private final Runnable inactivityClearRunnable = () -> {
        if (!hasActivePointer && !isDraggingGesture && !activeNodes.isEmpty() && inputMode == InputMode.UNLOCK) {
            clearPattern(true);
            if (listener != null) {
                listener.onPatternProgress("", GestureType.CLICKED);
            }
        }
    };

    public PatternLockView(@NonNull Context context) {
        this(context, null);
    }

    public PatternLockView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PatternLockView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.density = context.getResources().getDisplayMetrics().density;
        this.scaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        for (int i = 0; i < NODE_COUNT; i++) {
            nodeScale[i] = 1f;
        }

        bubbleEdgePaint.setStyle(Paint.Style.STROKE);
        bubbleEdgePaint.setStrokeWidth(1.0f * density);

        bubbleRimPaint.setStyle(Paint.Style.STROKE);
        bubbleRimPaint.setStrokeWidth(1.1f * density);

        coreDotPaint.setStyle(Paint.Style.FILL);
        haloPaint.setStyle(Paint.Style.FILL);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(3.6f * density);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        stepTextPaint.setTextAlign(Paint.Align.CENTER);
        stepTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        stepTextPaint.setTextSize(14.5f * scaledDensity);

        reloadColors(context);
    }

    public void reloadColors(@NonNull Context themeContext) {
        colorBubbleTop = ContextCompat.getColor(themeContext, R.color.vaultix_icon_bubble_top);
        colorBubbleBottom = ContextCompat.getColor(themeContext, R.color.vaultix_icon_bubble_bottom);
        colorActiveBubbleTop = ContextCompat.getColor(themeContext, R.color.vaultix_glass_bubble_top);
        colorActiveBubbleBottom = ContextCompat.getColor(themeContext, R.color.vaultix_glass_bubble_bottom);
        colorBubbleRim = ContextCompat.getColor(themeContext, R.color.vaultix_icon_bubble_rim);
        colorBubbleEdge = ContextCompat.getColor(themeContext, R.color.vaultix_icon_bubble_edge);
        colorIdleDot = ContextCompat.getColor(themeContext, R.color.vaultix_text_secondary);
        colorAccent = ContextCompat.getColor(themeContext, R.color.vaultix_accent_violet);
        colorAccentSoft = ContextCompat.getColor(themeContext, R.color.vaultix_accent_violet_soft);
        colorSuccess = ContextCompat.getColor(themeContext, R.color.vaultix_success);
        colorSuccessSoft = ContextCompat.getColor(themeContext, R.color.vaultix_success_soft);
        colorDanger = ContextCompat.getColor(themeContext, R.color.vaultix_danger);
        colorDangerSoft = ContextCompat.getColor(themeContext, R.color.vaultix_danger_tint_top);

        bubbleEdgePaint.setColor(colorBubbleEdge);
        bubbleRimPaint.setColor(colorBubbleRim);
        rebuildNodeShaders();
        invalidate();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setInputMode(@NonNull InputMode mode) {
        this.inputMode = mode;
        clearPattern(false);
    }

    public void setTargetClickLength(int length) {
        this.targetClickLength = Math.max(0, length);
    }

    public void setShowStepNumbers(boolean show) {
        if (this.showStepNumbers != show) {
            this.showStepNumbers = show;
            invalidate();
        }
    }

    public boolean isShowingStepNumbers() {
        return showStepNumbers;
    }

    public void setInputEnabled(boolean enabled) {
        this.inputEnabled = enabled;
        setAlpha(enabled ? 1f : 0.48f);
        if (!enabled) {
            clearPattern(false);
        }
    }

    @NonNull
    public String getCurrentPattern() {
        StringBuilder sb = new StringBuilder(activeNodes.size());
        for (int i = 0; i < activeNodes.size(); i++) {
            sb.append((char) ('1' + activeNodes.get(i)));
        }
        return sb.toString();
    }

    public int getSelectedNodeCount() {
        return activeNodes.size();
    }

    public void showErrorState() {
        mainHandler.removeCallbacks(inactivityClearRunnable);
        isSuccessState = false;
        isErrorState = true;
        invalidate();
    }

    public void showSuccessState() {
        mainHandler.removeCallbacks(inactivityClearRunnable);
        isErrorState = false;
        isSuccessState = true;
        for (int idx : activeNodes) {
            animateNodeScale(idx, 1.12f, 150L);
        }
        invalidate();
    }

    public void clearPattern(boolean animate) {
        mainHandler.removeCallbacks(inactivityClearRunnable);
        isErrorState = false;
        isSuccessState = false;
        isDraggingGesture = false;
        hasActivePointer = false;
        downNodeIndex = -1;
        activeGestureType = GestureType.CLICKED;
        activeNodes.clear();
        connectionPath.reset();

        for (int i = 0; i < NODE_COUNT; i++) {
            if (animate && nodeScale[i] != 1f) {
                animateNodeScale(i, 1f, 150L);
            } else {
                if (nodeAnimators[i] != null) {
                    nodeAnimators[i].cancel();
                    nodeAnimators[i] = null;
                }
                nodeScale[i] = 1f;
            }
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxSidePx = Math.round(268f * density);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);

        int resolvedWidth = widthMode == MeasureSpec.UNSPECIFIED
                ? maxSidePx
                : Math.min(widthSize, maxSidePx);
        int resolvedHeight = heightMode == MeasureSpec.UNSPECIFIED
                ? resolvedWidth
                : Math.min(heightSize, resolvedWidth);
        int square = Math.min(resolvedWidth, resolvedHeight);
        setMeasuredDimension(square, square);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float pad = 10f * density;
        float usable = Math.max(0f, Math.min(w, h) - pad * 2f);
        cellSize = usable / GRID_SIZE;
        nodeBubbleRadius = Math.min(25f * density, cellSize * 0.31f);
        hitRadius = cellSize * 0.40f;

        float startX = (w - usable) * 0.5f;
        float startY = (h - usable) * 0.5f;

        for (int row = 0; row < GRID_SIZE; row++) {
            for (int col = 0; col < GRID_SIZE; col++) {
                int idx = row * GRID_SIZE + col;
                nodeCenterX[idx] = startX + (col + 0.5f) * cellSize;
                nodeCenterY[idx] = startY + (row + 0.5f) * cellSize;
            }
        }
        rebuildNodeShaders();
    }

    private void rebuildNodeShaders() {
        if (nodeBubbleRadius <= 0f) return;
        for (int i = 0; i < NODE_COUNT; i++) {
            float cy = nodeCenterY[i];
            float top = cy - nodeBubbleRadius;
            float bottom = cy + nodeBubbleRadius;
            idleBubbleGradients[i] = new LinearGradient(
                    0f, top, 0f, bottom,
                    colorBubbleTop, colorBubbleBottom,
                    Shader.TileMode.CLAMP
            );
            activeBubbleGradients[i] = new LinearGradient(
                    0f, top, 0f, bottom,
                    colorActiveBubbleTop, colorActiveBubbleBottom,
                    Shader.TileMode.CLAMP
            );
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        // 1. Draw connecting path ONLY when gesture is JOINED (never when CLICKED)
        if (activeGestureType == GestureType.JOINED && !activeNodes.isEmpty()) {
            connectionPath.reset();
            int firstIdx = activeNodes.get(0);
            connectionPath.moveTo(nodeCenterX[firstIdx], nodeCenterY[firstIdx]);
            for (int i = 1; i < activeNodes.size(); i++) {
                int idx = activeNodes.get(i);
                connectionPath.lineTo(nodeCenterX[idx], nodeCenterY[idx]);
            }
            if (isDraggingGesture && hasActivePointer) {
                connectionPath.lineTo(currentDragX, currentDragY);
            }
            int strokeBase = isErrorState
                    ? colorDanger
                    : (isSuccessState ? colorSuccess : colorAccent);
            int strokeAlpha = isErrorState ? 200 : (isSuccessState ? 215 : 155);
            linePaint.setColor(withAlpha(strokeBase, strokeAlpha));
            canvas.drawPath(connectionPath, linePaint);
        }

        // 2. Draw all 9 Liquid Glass Bubble nodes (neutral glassy rims only)
        float idleDotRadius = 4.6f * density;
        float activeDotRadius = 7.4f * density;
        float haloRadius = 15.0f * density;
        float insetRim = 1.1f * density;

        for (int i = 0; i < NODE_COUNT; i++) {
            float cx = nodeCenterX[i];
            float cy = nodeCenterY[i];
            float scale = nodeScale[i];
            int orderIndex = activeNodes.indexOf(i);
            boolean selected = orderIndex >= 0;

            canvas.save();
            if (scale != 1f) {
                canvas.scale(scale, scale, cx, cy);
            }

            bubbleFillPaint.setShader(selected ? activeBubbleGradients[i] : idleBubbleGradients[i]);
            canvas.drawCircle(cx, cy, nodeBubbleRadius, bubbleFillPaint);

            // Neutral outer edge + neutral specular inner rim (strictly zero colored borders)
            canvas.drawCircle(cx, cy, nodeBubbleRadius, bubbleEdgePaint);
            canvas.drawCircle(cx, cy, nodeBubbleRadius - insetRim, bubbleRimPaint);

            if (selected) {
                haloPaint.setColor(
                        isErrorState
                                ? colorDangerSoft
                                : (isSuccessState ? colorSuccessSoft : colorAccentSoft)
                );
                canvas.drawCircle(cx, cy, haloRadius, haloPaint);

                int activeColor = isErrorState
                        ? colorDanger
                        : (isSuccessState ? colorSuccess : colorAccent);
                if (showStepNumbers && activeGestureType == GestureType.CLICKED) {
                    stepTextPaint.setColor(activeColor);
                    Paint.FontMetrics fm = stepTextPaint.getFontMetrics();
                    float baseline = cy - (fm.ascent + fm.descent) * 0.5f;
                    canvas.drawText(String.valueOf(orderIndex + 1), cx, baseline, stepTextPaint);
                } else {
                    coreDotPaint.setColor(activeColor);
                    canvas.drawCircle(cx, cy, activeDotRadius, coreDotPaint);
                }
            } else {
                coreDotPaint.setColor(withAlpha(colorIdleDot, 190));
                canvas.drawCircle(cx, cy, idleDotRadius, coreDotPaint);
            }

            canvas.restore();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!inputEnabled || isSuccessState) {
            return false;
        }

        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                if (isErrorState) {
                    clearPattern(false);
                }
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                mainHandler.removeCallbacks(inactivityClearRunnable);
                hasActivePointer = true;
                isDraggingGesture = false;
                downTouchX = x;
                downTouchY = y;
                currentDragX = x;
                currentDragY = y;
                downNodeIndex = findHitNode(x, y, hitRadius);
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (!hasActivePointer) return true;
                currentDragX = x;
                currentDragY = y;
                float dx = x - downTouchX;
                float dy = y - downTouchY;
                float distFromDown = (float) Math.hypot(dx, dy);

                if (!isDraggingGesture) {
                    int hoveredNode = findHitNode(x, y, hitRadius * 0.88f);
                    boolean enteredDifferentNode = hoveredNode >= 0 && hoveredNode != downNodeIndex;
                    boolean draggedOutsideStartNode = downNodeIndex >= 0
                            && distFromDown > Math.max(touchSlop * 1.6f, nodeBubbleRadius * 1.18f);

                    if (enteredDifferentNode || draggedOutsideStartNode) {
                        if (inputMode == InputMode.TAP_ONLY) {
                            // Reject drag attempts in setup mode; guide user to tap individually
                            hasActivePointer = false;
                            downNodeIndex = -1;
                            HapticHelper.error(getContext());
                            if (listener != null) {
                                listener.onDragRejectedInTapOnlyMode();
                            }
                            invalidate();
                            return true;
                        }

                        // Transition cleanly into JOINED (swipe/drag) gesture
                        isDraggingGesture = true;
                        activeGestureType = GestureType.JOINED;
                        resetNodesImmediate();
                        if (downNodeIndex >= 0) {
                            appendJoinedNode(downNodeIndex);
                        }
                        if (hoveredNode >= 0 && hoveredNode != downNodeIndex) {
                            appendJoinedNodeWithMidpoint(hoveredNode);
                        }
                    }
                } else {
                    int hoveredNode = findHitNode(x, y, hitRadius * 0.84f);
                    if (hoveredNode >= 0 && !activeNodes.contains(hoveredNode)) {
                        appendJoinedNodeWithMidpoint(hoveredNode);
                    }
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!hasActivePointer) return true;
                hasActivePointer = false;

                if (isDraggingGesture) {
                    isDraggingGesture = false;
                    float totalDrag = (float) Math.hypot(x - downTouchX, y - downTouchY);
                    if (activeNodes.size() >= 2
                            || (!activeNodes.isEmpty() && totalDrag >= cellSize * 0.72f)) {
                        String joinedPattern = getCurrentPattern();
                        invalidate();
                        if (listener != null) {
                            listener.onPatternComplete(joinedPattern, GestureType.JOINED);
                        }
                    } else {
                        clearPattern(true);
                    }
                    return true;
                }

                // Pure tap/click gesture (NOT joined)
                performClick();
                int upNode = findHitNode(x, y, hitRadius);
                int tappedNode = (upNode >= 0 && upNode == downNodeIndex)
                        ? upNode
                        : (downNodeIndex >= 0 && Math.hypot(x - downTouchX, y - downTouchY) <= hitRadius
                                ? downNodeIndex
                                : -1);
                downNodeIndex = -1;

                if (tappedNode >= 0) {
                    handleNodeClicked(tappedNode);
                } else if (inputMode == InputMode.UNLOCK && !activeNodes.isEmpty()) {
                    scheduleInactivityClear();
                }
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void handleNodeClicked(int nodeIndex) {
        if (activeGestureType != GestureType.CLICKED) {
            resetNodesImmediate();
            activeGestureType = GestureType.CLICKED;
        }

        if (activeNodes.contains(nodeIndex)) {
            // In TAP_ONLY mode, tapping the most recently tapped dot undoes that last dot cleanly
            if (inputMode == InputMode.TAP_ONLY
                    && !activeNodes.isEmpty()
                    && activeNodes.get(activeNodes.size() - 1) == nodeIndex) {
                activeNodes.remove(activeNodes.size() - 1);
                HapticHelper.tick(this);
                animateNodeScale(nodeIndex, 1f, 150L);
                invalidate();
                if (listener != null) {
                    listener.onPatternProgress(getCurrentPattern(), GestureType.CLICKED);
                }
            } else if (inputMode == InputMode.UNLOCK) {
                scheduleInactivityClear();
            }
            return;
        }

        activeNodes.add(nodeIndex);
        HapticHelper.bubblePop(this);
        pulseNode(nodeIndex);
        invalidate();

        String currentSeq = getCurrentPattern();
        if (listener != null) {
            listener.onPatternProgress(currentSeq, GestureType.CLICKED);
        }

        if (inputMode == InputMode.UNLOCK
                && targetClickLength > 0
                && activeNodes.size() >= targetClickLength) {
            mainHandler.removeCallbacks(inactivityClearRunnable);
            if (listener != null) {
                listener.onPatternComplete(currentSeq, GestureType.CLICKED);
            }
        } else if (inputMode == InputMode.UNLOCK) {
            scheduleInactivityClear();
        }
    }

    private void appendJoinedNodeWithMidpoint(int nextNodeIndex) {
        if (!activeNodes.isEmpty()) {
            int lastNode = activeNodes.get(activeNodes.size() - 1);
            int r1 = lastNode / GRID_SIZE;
            int c1 = lastNode % GRID_SIZE;
            int r2 = nextNodeIndex / GRID_SIZE;
            int c2 = nextNodeIndex % GRID_SIZE;
            if (((r1 + r2) % 2 == 0) && ((c1 + c2) % 2 == 0)) {
                int midIdx = ((r1 + r2) / 2) * GRID_SIZE + ((c1 + c2) / 2);
                if (!activeNodes.contains(midIdx)) {
                    appendJoinedNode(midIdx);
                }
            }
        }
        appendJoinedNode(nextNodeIndex);
    }

    private void appendJoinedNode(int nodeIndex) {
        if (activeNodes.contains(nodeIndex)) return;
        activeNodes.add(nodeIndex);
        HapticHelper.tick(this);
        pulseNode(nodeIndex);
        invalidate();
        if (listener != null) {
            listener.onPatternProgress(getCurrentPattern(), GestureType.JOINED);
        }
    }

    private void resetNodesImmediate() {
        activeNodes.clear();
        connectionPath.reset();
        for (int i = 0; i < NODE_COUNT; i++) {
            if (nodeAnimators[i] != null) {
                nodeAnimators[i].cancel();
                nodeAnimators[i] = null;
            }
            nodeScale[i] = 1f;
        }
    }

    private void pulseNode(int index) {
        if (nodeAnimators[index] != null) {
            nodeAnimators[index].cancel();
        }
        ValueAnimator animator = ValueAnimator.ofFloat(1f, 1.16f, 1.05f);
        animator.setDuration(220L);
        animator.setInterpolator(new OvershootInterpolator(1.1f));
        animator.addUpdateListener(anim -> {
            nodeScale[index] = (float) anim.getAnimatedValue();
            invalidate();
        });
        nodeAnimators[index] = animator;
        animator.start();
    }

    private void animateNodeScale(int index, float target, long duration) {
        if (nodeAnimators[index] != null) {
            nodeAnimators[index].cancel();
        }
        ValueAnimator animator = ValueAnimator.ofFloat(nodeScale[index], target);
        animator.setDuration(duration);
        animator.addUpdateListener(anim -> {
            nodeScale[index] = (float) anim.getAnimatedValue();
            invalidate();
        });
        nodeAnimators[index] = animator;
        animator.start();
    }

    private int findHitNode(float x, float y, float radius) {
        int bestIdx = -1;
        float bestDistSq = radius * radius;
        for (int i = 0; i < NODE_COUNT; i++) {
            float dx = x - nodeCenterX[i];
            float dy = y - nodeCenterY[i];
            float distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void scheduleInactivityClear() {
        mainHandler.removeCallbacks(inactivityClearRunnable);
        mainHandler.postDelayed(inactivityClearRunnable, INACTIVITY_RESET_MS);
    }

    private static int withAlpha(int color, int alpha255) {
        int clamped = Math.max(0, Math.min(255, alpha255));
        return (color & 0x00FFFFFF) | (clamped << 24);
    }

    @Override
    protected void onDetachedFromWindow() {
        mainHandler.removeCallbacks(inactivityClearRunnable);
        for (int i = 0; i < NODE_COUNT; i++) {
            if (nodeAnimators[i] != null) {
                nodeAnimators[i].cancel();
                nodeAnimators[i] = null;
            }
        }
        super.onDetachedFromWindow();
    }
}
