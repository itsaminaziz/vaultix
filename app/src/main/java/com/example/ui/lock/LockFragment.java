package com.example.ui.lock;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import com.example.R;
import com.example.VaultixApp;
import com.example.data.prefs.AppSettings;
import com.example.data.security.AttemptTracker;
import com.example.databinding.FragmentLockBinding;
import com.example.di.AppContainer;
import com.example.ui.navigation.InPlaceThemeRefreshable;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassStyleHelper;
import com.example.ui.views.PatternLockView;
import com.example.util.Formatters;
import com.example.util.HapticHelper;
import com.example.util.SfxManager;

/**
 * Dual-Gesture Liquid Glass Pattern Lock Screen:
 * - Clicking individual nodes in the correct pattern -> unlocks the real vault.
 * - Joining/dragging nodes in the correct pattern -> opens the vault in empty Decoy Mode
 *   with zero intruder capture.
 * - Joining/dragging nodes in a wrong pattern -> immediately flags an intruder and captures
 *   a silent front-camera security photo on the very first attempt.
 */
public class LockFragment extends Fragment implements InPlaceThemeRefreshable {

    private static final long ERROR_RESET_DELAY_MS = 620L;

    private FragmentLockBinding binding;
    private AppContainer container;
    private int storedPatternLength = 0;
    private boolean isVerifying = false;
    private boolean isUnlocking = false;
    private boolean isLockedOut = false;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable clearErrorRunnable = () -> {
        if (binding == null || !isAdded() || isLockedOut) return;
        binding.patternLockView.clearPattern(true);
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (binding == null || !isAdded()) return;
            long remaining = container.getAttemptTracker().getRemainingLockoutMs(System.currentTimeMillis());
            if (remaining > 0L) {
                applyLockoutUi(remaining);
                uiHandler.postDelayed(this, 500L);
            } else {
                clearLockoutUi();
            }
        }
    };

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentLockBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();
        storedPatternLength = container.getPinRepository().getStoredPinLength();
        SfxManager.warmUp(requireContext());

        // Pre-warm Room SQLite & VaultRepository in background so VaultFragment mounts in 0ms
        container.getIoExecutor().execute(() -> {
            container.getDatabase();
            container.getVaultRepository();
        });

        ViewCompat.setOnApplyWindowInsetsListener(binding.lockRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    dp(20),
                    bars.top + dp(12),
                    dp(20),
                    bars.bottom + dp(12)
            );
            return insets;
        });

        GlassBounceHelper.attachIcon(binding.lockIcon);
        GlassBounceHelper.attachButton(binding.btnLockClear);

        binding.patternLockView.setInputMode(PatternLockView.InputMode.UNLOCK);
        binding.patternLockView.setTargetClickLength(storedPatternLength);
        binding.patternLockView.setShowStepNumbers(false);

        binding.lockIcon.setOnClickListener(v -> {
            if (!isVerifying && !isUnlocking && !isLockedOut
                    && binding.patternLockView.getSelectedNodeCount() > 0) {
                HapticHelper.tick(v);
                binding.patternLockView.clearPattern(true);
                binding.btnLockClear.setVisibility(View.GONE);
            }
        });

        binding.btnLockClear.setOnClickListener(v -> {
            if (!isVerifying && !isUnlocking && !isLockedOut) {
                HapticHelper.tick(v);
                binding.patternLockView.clearPattern(true);
                binding.btnLockClear.setVisibility(View.GONE);
            }
        });

        binding.patternLockView.setListener(new PatternLockView.Listener() {
            @Override
            public void onPatternProgress(
                    @NonNull String currentSequence,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                if (binding == null || isLockedOut || isUnlocking) return;
                if (!currentSequence.isEmpty()) {
                    uiHandler.removeCallbacks(clearErrorRunnable);
                    binding.lockFeedbackText.setVisibility(View.INVISIBLE);
                }
                boolean showClear = gestureType == PatternLockView.GestureType.CLICKED
                        && !currentSequence.isEmpty()
                        && (storedPatternLength <= 0 || currentSequence.length() < storedPatternLength);
                binding.btnLockClear.setVisibility(showClear ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onPatternComplete(
                    @NonNull String pattern,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                if (isVerifying || isUnlocking || isLockedOut) return;
                binding.btnLockClear.setVisibility(View.GONE);
                if (gestureType == PatternLockView.GestureType.CLICKED) {
                    handleClickedPatternAttempt(pattern);
                } else {
                    handleJoinedPatternAttempt(pattern);
                }
            }
        });

        // Subtle glass entrance bloom
        binding.lockBox.setAlpha(0f);
        binding.lockBox.setScaleX(0.95f);
        binding.lockBox.setScaleY(0.95f);
        binding.lockBox.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(new OvershootInterpolator(0.6f))
                .start();

        refreshLockoutState();
    }

    @Override
    public void onResume() {
        super.onResume();
        storedPatternLength = container.getPinRepository().getStoredPinLength();
        if (binding != null) {
            binding.patternLockView.setTargetClickLength(storedPatternLength);
        }
        refreshLockoutState();
    }

    @Override
    public void onPause() {
        super.onPause();
        uiHandler.removeCallbacks(countdownTick);
        uiHandler.removeCallbacks(clearErrorRunnable);
    }

    private void handleClickedPatternAttempt(@NonNull String clickedPattern) {
        isVerifying = true;
        container.getPinRepository().verifyClickedPatternAsync(clickedPattern, isMatch -> {
            isVerifying = false;
            if (binding == null || !isAdded()) return;

            if (isMatch) {
                // Real user clicked individual nodes -> open real vault!
                container.getAttemptTracker().resetOnUnlock();
                triggerSuccessUnlock(false);
            } else {
                // Wrong clicked sequence -> normal attempt tracking
                handleFailedPattern(/* immediateIntruderCapture = */ false);
            }
        });
    }

    private void handleJoinedPatternAttempt(@NonNull String joinedPattern) {
        isVerifying = true;
        container.getPinRepository().verifyJoinedPatternAsync(joinedPattern, isMatch -> {
            isVerifying = false;
            if (binding == null || !isAdded()) return;

            if (isMatch) {
                // Correct pattern joined/swiped -> real user under observation!
                // Do NOT capture photo; open Vaultix in Empty Decoy Mode.
                container.getAttemptTracker().resetOnUnlock();
                triggerSuccessUnlock(true);
            } else {
                // Wrong pattern joined/swiped -> intruder! Immediately capture on 1st attempt!
                handleFailedPattern(/* immediateIntruderCapture = */ true);
            }
        });
    }

    private void triggerSuccessUnlock(boolean decoyMode) {
        isUnlocking = true;
        uiHandler.removeCallbacks(clearErrorRunnable);

        Context ctx = requireContext();
        SfxManager.playSuccess(ctx);
        HapticHelper.confirmToggleOn(binding.patternLockView);
        binding.lockFeedbackText.setVisibility(View.INVISIBLE);
        binding.patternLockView.showSuccessState();

        // Morph Lock emblem into a vibrant Green Tick with an immediate elastic bloom
        GlassStyleHelper.setFreshBackground(binding.lockIcon, ctx, R.drawable.bg_lock_emblem_success);
        binding.lockIcon.setImageResource(R.drawable.ic_tick_check);
        ImageViewCompat.setImageTintList(
                binding.lockIcon,
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.vaultix_success))
        );

        binding.lockIcon.animate().cancel();
        binding.lockIcon.setScaleX(0.45f);
        binding.lockIcon.setScaleY(0.45f);
        binding.lockIcon.setRotation(-24f);
        binding.lockIcon.animate()
                .scaleX(1.14f)
                .scaleY(1.14f)
                .rotation(0f)
                .setDuration(145L)
                .setInterpolator(new OvershootInterpolator(2.4f))
                .withEndAction(() -> {
                    if (binding == null || !isAdded()) return;
                    binding.lockIcon.setScaleX(1.0f);
                    binding.lockIcon.setScaleY(1.0f);
                    if (getActivity() instanceof VaultNavigator) {
                        VaultNavigator nav = (VaultNavigator) getActivity();
                        if (decoyMode) {
                            nav.onDecoyUnlocked(binding.lockIcon);
                        } else {
                            nav.onUnlocked(binding.lockIcon);
                        }
                    }
                })
                .start();
    }

    private void handleFailedPattern(boolean immediateIntruderCapture) {
        uiHandler.removeCallbacks(clearErrorRunnable);
        HapticHelper.error(requireContext());
        binding.patternLockView.showErrorState();
        playShakeAnimation(binding.patternLockView);

        binding.btnLockClear.setVisibility(View.GONE);
        binding.lockFeedbackText.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.vaultix_danger)
        );
        binding.lockFeedbackText.setText(R.string.lock_incorrect_pin);
        binding.lockFeedbackText.setVisibility(View.VISIBLE);

        AttemptTracker.FailedAttemptOutcome outcome = container.getAttemptTracker()
                .recordFailedAttempt(System.currentTimeMillis(), immediateIntruderCapture);

        AppSettings settings = container.getSettingsRepository().readSnapshot();
        if (outcome.shouldCaptureIntruder && settings.captureOnFailedUnlock) {
            container.getIntruderCaptureManager().captureSilentlyAsync(
                    requireActivity(),
                    outcome.attemptNumber
            );
        }

        if (outcome.lockoutDurationMs > 0L) {
            binding.patternLockView.clearPattern(false);
            refreshLockoutState();
        } else {
            uiHandler.postDelayed(clearErrorRunnable, ERROR_RESET_DELAY_MS);
        }
    }

    private void refreshLockoutState() {
        uiHandler.removeCallbacks(countdownTick);
        long remaining = container.getAttemptTracker().getRemainingLockoutMs(System.currentTimeMillis());
        if (remaining > 0L) {
            applyLockoutUi(remaining);
            uiHandler.postDelayed(countdownTick, 500L);
        } else {
            clearLockoutUi();
        }
    }

    private void applyLockoutUi(long remainingMs) {
        isLockedOut = true;
        binding.btnLockClear.setVisibility(View.GONE);
        binding.patternLockView.setInputEnabled(false);
        binding.lockFeedbackText.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.vaultix_warning)
        );
        binding.lockFeedbackText.setText(
                getString(R.string.lock_locked_out, Formatters.formatCountdown(remainingMs))
        );
        binding.lockFeedbackText.setVisibility(View.VISIBLE);
    }

    private void clearLockoutUi() {
        boolean wasLocked = isLockedOut;
        isLockedOut = false;
        binding.patternLockView.setInputEnabled(true);
        if (wasLocked) {
            binding.lockFeedbackText.setVisibility(View.INVISIBLE);
        }
    }

    private void playShakeAnimation(View target) {
        ObjectAnimator shake = ObjectAnimator.ofFloat(
                target,
                View.TRANSLATION_X,
                0f, -18f, 18f, -13f, 13f, -6f, 6f, 0f
        );
        shake.setDuration(330L);
        shake.setInterpolator(new DecelerateInterpolator());
        shake.start();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onThemeUpdatedInPlace() {
        if (binding == null || !isAdded()) return;
        Context freshCtx = GlassStyleHelper.createFreshThemeContext(requireContext());
        GlassStyleHelper.setFreshBackground(binding.lockBox, freshCtx, R.drawable.bg_glass_card);
        GlassStyleHelper.setFreshBackground(
                binding.lockIcon,
                freshCtx,
                isUnlocking ? R.drawable.bg_lock_emblem_success : R.drawable.bg_lock_emblem
        );
        ImageViewCompat.setImageTintList(
                binding.lockIcon,
                ColorStateList.valueOf(ContextCompat.getColor(
                        freshCtx,
                        isUnlocking ? R.color.vaultix_success : R.color.vaultix_accent_violet
                ))
        );
        binding.tvLockTitle.setTextColor(ContextCompat.getColor(freshCtx, R.color.vaultix_text_primary));
        binding.tvLockSubtitle.setTextColor(ContextCompat.getColor(freshCtx, R.color.vaultix_text_secondary));
        GlassStyleHelper.setFreshBackground(
                binding.btnLockClear,
                freshCtx,
                R.drawable.bg_glass_button_secondary
        );
        binding.btnLockClear.setTextColor(ContextCompat.getColor(freshCtx, R.color.vaultix_text_secondary));
        binding.patternLockView.reloadColors(freshCtx);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        uiHandler.removeCallbacks(countdownTick);
        uiHandler.removeCallbacks(clearErrorRunnable);
        binding = null;
    }
}
