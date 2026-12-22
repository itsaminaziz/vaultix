package com.example.ui.onboarding;

import android.Manifest;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import com.example.R;
import com.example.VaultixApp;
import com.example.data.prefs.AppSettings;
import com.example.data.security.PinHasher;
import com.example.databinding.FragmentOnboardingBinding;
import com.example.di.AppContainer;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.PatternLockView;
import com.example.util.HapticHelper;
import com.example.util.PermissionHelper;

/**
 * One-time 3-step glassmorphism onboarding flow:
 * 1. Welcome
 * 2. Honest Camera permission explanation with rationale / Open Settings / skip option
 * 3. Create &amp; Confirm 4–9 node Tap Pattern with step-order toggle, Clear action, and
 *    explanation of Real Tap Unlock vs. Empty Decoy Swipe vs. Instant Intruder Capture.
 */
public class OnboardingFragment extends Fragment {

    private static final int STEP_WELCOME = 0;
    private static final int STEP_CAMERA = 1;
    private static final int STEP_PATTERN_CREATE = 2;
    private static final int STEP_PATTERN_CONFIRM = 3;

    private FragmentOnboardingBinding binding;
    private AppContainer container;

    private int currentStep = STEP_WELCOME;
    private boolean hasRequestedCamera = false;
    private boolean permanentlyDeniedCamera = false;
    private boolean isStepOrderVisible = true;
    private String firstEnteredPattern = "";

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    container.getSettingsRepository().setCaptureOnFailedUnlock(true);
                    goToStep(STEP_PATTERN_CREATE);
                } else {
                    boolean showRationale = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
                    permanentlyDeniedCamera = hasRequestedCamera && !showRationale;
                    updateCameraStepUi();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentOnboardingBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingScroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        GlassBounceHelper.attachAllButtons(
                binding.btnGetStarted,
                binding.btnCameraPrimary,
                binding.btnSkipCamera,
                binding.btnClearOnboardingPattern,
                binding.btnPinAction
        );
        GlassBounceHelper.attachBubbleIcon(binding.btnTogglePinVisibility);

        binding.onboardingPatternView.setInputMode(PatternLockView.InputMode.TAP_ONLY);
        binding.onboardingPatternView.setShowStepNumbers(true);
        binding.onboardingPatternView.setListener(new PatternLockView.Listener() {
            @Override
            public void onPatternProgress(
                    @NonNull String currentSequence,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                if (binding == null) return;
                binding.onboardingPinError.setVisibility(View.GONE);
                int count = currentSequence.length();
                binding.onboardingPatternCounter.setText(
                        count == 0
                                ? getString(R.string.onboarding_pin_hint)
                                : getString(R.string.pattern_dots_selected, count)
                );
                binding.btnClearOnboardingPattern.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onPatternComplete(
                    @NonNull String pattern,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                // Setup mode uses explicit Continue / Create Vault confirmation button.
            }

            @Override
            public void onDragRejectedInTapOnlyMode() {
                if (binding == null) return;
                showPatternError(getString(R.string.pattern_error_tap_do_not_drag));
            }
        });

        binding.btnGetStarted.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (PermissionHelper.hasCameraPermission(requireContext())) {
                container.getSettingsRepository().setCaptureOnFailedUnlock(true);
                goToStep(STEP_PATTERN_CREATE);
            } else {
                goToStep(STEP_CAMERA);
            }
        });

        binding.btnCameraPrimary.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (permanentlyDeniedCamera) {
                PermissionHelper.openAppSettings(requireContext());
            } else {
                hasRequestedCamera = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        });

        binding.btnSkipCamera.setOnClickListener(v -> {
            HapticHelper.tick(v);
            container.getSettingsRepository().setCaptureOnFailedUnlock(false);
            goToStep(STEP_PATTERN_CREATE);
        });

        binding.btnTogglePinVisibility.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            isStepOrderVisible = !isStepOrderVisible;
            binding.onboardingPatternView.setShowStepNumbers(isStepOrderVisible);
            binding.btnTogglePinVisibility.setImageResource(
                    isStepOrderVisible ? R.drawable.ic_visibility_off : R.drawable.ic_visibility
            );
        });

        binding.btnClearOnboardingPattern.setOnClickListener(v -> {
            HapticHelper.tick(v);
            binding.onboardingPatternView.clearPattern(true);
            binding.btnClearOnboardingPattern.setVisibility(View.GONE);
            binding.onboardingPatternCounter.setText(R.string.onboarding_pin_hint);
            binding.onboardingPinError.setVisibility(View.GONE);
        });

        binding.btnPinAction.setOnClickListener(v -> {
            HapticHelper.tick(v);
            handlePatternStepSubmit();
        });

        // If user already completed Welcome/Camera previously (e.g. upgrading from legacy PIN),
        // jump directly to Create Tap Pattern.
        AppSettings initialSettings = container.getSettingsRepository().readSnapshot();
        if (initialSettings.onboardingCompleted) {
            goToStep(STEP_PATTERN_CREATE);
        } else {
            goToStep(STEP_WELCOME);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (currentStep == STEP_CAMERA && PermissionHelper.hasCameraPermission(requireContext())) {
            container.getSettingsRepository().setCaptureOnFailedUnlock(true);
            goToStep(STEP_PATTERN_CREATE);
        }
    }

    private void goToStep(int step) {
        currentStep = step;
        binding.stepWelcome.setVisibility(step == STEP_WELCOME ? View.VISIBLE : View.GONE);
        binding.stepCamera.setVisibility(step == STEP_CAMERA ? View.VISIBLE : View.GONE);
        boolean isPatternStep = (step == STEP_PATTERN_CREATE || step == STEP_PATTERN_CONFIRM);
        binding.stepPin.setVisibility(isPatternStep ? View.VISIBLE : View.GONE);

        View activeCard = step == STEP_WELCOME
                ? binding.stepWelcome
                : (step == STEP_CAMERA ? binding.stepCamera : binding.stepPin);
        activeCard.setAlpha(0f);
        activeCard.setScaleX(0.96f);
        activeCard.setScaleY(0.96f);
        activeCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220L).start();

        if (step == STEP_CAMERA) {
            updateCameraStepUi();
        } else if (step == STEP_PATTERN_CREATE) {
            binding.pinStepTitle.setText(R.string.onboarding_create_pin_title);
            binding.pinStepSubtitle.setText(R.string.onboarding_pattern_create_hint);
            binding.btnPinAction.setText(R.string.onboarding_continue);
            binding.onboardingPatternView.clearPattern(false);
            binding.btnClearOnboardingPattern.setVisibility(View.GONE);
            binding.onboardingPatternCounter.setText(R.string.onboarding_pin_hint);
            binding.onboardingPinError.setVisibility(View.GONE);
        } else if (step == STEP_PATTERN_CONFIRM) {
            binding.pinStepTitle.setText(R.string.onboarding_confirm_pin_title);
            binding.pinStepSubtitle.setText(R.string.onboarding_pattern_confirm_hint);
            binding.btnPinAction.setText(R.string.onboarding_finish);
            binding.onboardingPatternView.clearPattern(false);
            binding.btnClearOnboardingPattern.setVisibility(View.GONE);
            binding.onboardingPatternCounter.setText(R.string.onboarding_pin_hint);
            binding.onboardingPinError.setVisibility(View.GONE);
        }
    }

    private void updateCameraStepUi() {
        if (permanentlyDeniedCamera) {
            binding.cameraRationale.setVisibility(View.VISIBLE);
            binding.cameraRationale.setText(R.string.onboarding_camera_denied_permanent);
            binding.btnCameraPrimary.setText(R.string.onboarding_open_settings);
        } else if (hasRequestedCamera) {
            binding.cameraRationale.setVisibility(View.VISIBLE);
            binding.cameraRationale.setText(R.string.onboarding_camera_rationale);
            binding.btnCameraPrimary.setText(R.string.onboarding_grant_camera);
        } else {
            binding.cameraRationale.setVisibility(View.GONE);
            binding.btnCameraPrimary.setText(R.string.onboarding_grant_camera);
        }
    }

    private void handlePatternStepSubmit() {
        String entered = binding.onboardingPatternView.getCurrentPattern();

        if (currentStep == STEP_PATTERN_CREATE) {
            PinHasher.PatternValidationError error =
                    container.getPinRepository().validatePattern(entered);
            if (error == PinHasher.PatternValidationError.TOO_SHORT_OR_LONG) {
                HapticHelper.error(requireContext());
                showPatternError(getString(R.string.pin_error_length));
                return;
            }
            if (error != null) {
                HapticHelper.error(requireContext());
                showPatternError(getString(R.string.pin_error_digits_only));
                return;
            }
            firstEnteredPattern = entered;
            goToStep(STEP_PATTERN_CONFIRM);
        } else if (currentStep == STEP_PATTERN_CONFIRM) {
            if (!entered.equals(firstEnteredPattern)) {
                HapticHelper.error(requireContext());
                showPatternError(getString(R.string.pin_error_mismatch));
                binding.onboardingPatternView.clearPattern(true);
                binding.btnClearOnboardingPattern.setVisibility(View.GONE);
                binding.onboardingPatternCounter.setText(R.string.onboarding_pin_hint);
                return;
            }
            binding.btnPinAction.setEnabled(false);
            container.getPinRepository().savePatternAsync(entered, () -> {
                if (!isAdded()) return;
                container.getSettingsRepository().setOnboardingCompleted(true);
                if (getActivity() instanceof VaultNavigator) {
                    ((VaultNavigator) getActivity()).onOnboardingCompleted();
                }
            });
        }
    }

    private void showPatternError(String msg) {
        binding.onboardingPinError.setText(msg);
        binding.onboardingPinError.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
