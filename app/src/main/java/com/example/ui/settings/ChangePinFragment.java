package com.example.ui.settings;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import com.example.R;
import com.example.VaultixApp;
import com.example.databinding.FragmentChangePinBinding;
import com.example.di.AppContainer;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.PatternLockView;
import com.example.util.HapticHelper;
import com.example.data.security.PinHasher;

public class ChangePinFragment extends Fragment {

    private static final int STEP_VERIFY_CURRENT = 0;
    private static final int STEP_ENTER_NEW = 1;
    private static final int STEP_CONFIRM_NEW = 2;

    private FragmentChangePinBinding binding;
    private AppContainer container;

    private int step = STEP_VERIFY_CURRENT;
    private String pendingNewPattern = "";
    private boolean isStepOrderVisible = false;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentChangePinBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        ViewCompat.setOnApplyWindowInsetsListener(binding.changePinRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.changePinTopBar.setPadding(dp(12), bars.top + dp(8), dp(12), dp(8));
            v.setPadding(0, 0, 0, bars.bottom);
            return insets;
        });

        GlassBounceHelper.attachAllBubbleIcons(
                binding.btnChangePinBack,
                binding.btnChangePinToggle
        );
        GlassBounceHelper.attachAllButtons(
                binding.btnChangePinClear,
                binding.btnChangePinNext
        );

        binding.changePatternView.setInputMode(PatternLockView.InputMode.TAP_ONLY);
        binding.changePatternView.setShowStepNumbers(true);
        binding.changePatternView.setListener(new PatternLockView.Listener() {
            @Override
            public void onPatternProgress(
                    @NonNull String currentSequence,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                if (binding == null) return;
                binding.changePinError.setVisibility(View.GONE);
                int count = currentSequence.length();
                binding.changePatternCounter.setText(
                        count == 0
                                ? getString(R.string.onboarding_pin_hint)
                                : getString(R.string.pattern_dots_selected, count)
                );
                binding.btnChangePinClear.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onPatternComplete(
                    @NonNull String pattern,
                    @NonNull PatternLockView.GestureType gestureType
            ) {
                // Uses explicit Continue / Save button.
            }

            @Override
            public void onDragRejectedInTapOnlyMode() {
                if (binding == null) return;
                showError(getString(R.string.pattern_error_tap_do_not_drag));
            }
        });

        binding.btnChangePinBack.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            v.postDelayed(() -> {
                if (isAdded() && getActivity() instanceof VaultNavigator) {
                    ((VaultNavigator) getActivity()).navigateBack();
                }
            }, 70L);
        });

        binding.btnChangePinToggle.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            isStepOrderVisible = !isStepOrderVisible;
            binding.changePatternView.setShowStepNumbers(isStepOrderVisible);
            binding.btnChangePinToggle.setImageResource(
                    isStepOrderVisible ? R.drawable.ic_visibility_off : R.drawable.ic_visibility
            );
        });

        binding.btnChangePinClear.setOnClickListener(v -> {
            HapticHelper.tick(v);
            binding.changePatternView.clearPattern(true);
            binding.btnChangePinClear.setVisibility(View.GONE);
            binding.changePatternCounter.setText(R.string.onboarding_pin_hint);
            binding.changePinError.setVisibility(View.GONE);
        });

        binding.btnChangePinNext.setOnClickListener(v -> {
            HapticHelper.tick(v);
            submitStep();
        });

        renderStep();
    }

    private void renderStep() {
        binding.changePatternView.clearPattern(false);
        binding.btnChangePinClear.setVisibility(View.GONE);
        binding.changePatternCounter.setText(R.string.onboarding_pin_hint);
        binding.changePinError.setVisibility(View.GONE);

        if (step == STEP_VERIFY_CURRENT) {
            binding.changePinStepLabel.setText(R.string.change_pin_current);
            binding.btnChangePinNext.setText(R.string.onboarding_continue);
        } else if (step == STEP_ENTER_NEW) {
            binding.changePinStepLabel.setText(R.string.change_pin_new);
            binding.btnChangePinNext.setText(R.string.onboarding_continue);
        } else {
            binding.changePinStepLabel.setText(R.string.change_pin_confirm);
            binding.btnChangePinNext.setText(R.string.action_save);
        }
    }

    private void submitStep() {
        String entered = binding.changePatternView.getCurrentPattern();

        if (step == STEP_VERIFY_CURRENT) {
            if (entered.isEmpty()) {
                HapticHelper.error(requireContext());
                showError(getString(R.string.change_pin_wrong_current));
                return;
            }
            // Never allow modifying the real pattern while inside a Decoy session
            if (container.getVaultRepository().isDecoyMode()) {
                HapticHelper.error(requireContext());
                showError(getString(R.string.change_pin_wrong_current));
                binding.changePatternView.clearPattern(true);
                binding.btnChangePinClear.setVisibility(View.GONE);
                return;
            }

            binding.btnChangePinNext.setEnabled(false);
            container.getPinRepository().verifyClickedPatternAsync(entered, isMatch -> {
                if (binding == null || !isAdded()) return;
                binding.btnChangePinNext.setEnabled(true);
                if (isMatch) {
                    step = STEP_ENTER_NEW;
                    renderStep();
                } else {
                    HapticHelper.error(requireContext());
                    showError(getString(R.string.change_pin_wrong_current));
                    binding.changePatternView.clearPattern(true);
                    binding.btnChangePinClear.setVisibility(View.GONE);
                    binding.changePatternCounter.setText(R.string.onboarding_pin_hint);
                }
            });
        } else if (step == STEP_ENTER_NEW) {
            PinHasher.PatternValidationError error =
                    container.getPinRepository().validatePattern(entered);
            if (error == PinHasher.PatternValidationError.TOO_SHORT_OR_LONG) {
                HapticHelper.error(requireContext());
                showError(getString(R.string.pin_error_length));
                return;
            }
            if (error != null) {
                HapticHelper.error(requireContext());
                showError(getString(R.string.pin_error_digits_only));
                return;
            }
            pendingNewPattern = entered;
            step = STEP_CONFIRM_NEW;
            renderStep();
        } else {
            if (!entered.equals(pendingNewPattern)) {
                HapticHelper.error(requireContext());
                showError(getString(R.string.pin_error_mismatch));
                binding.changePatternView.clearPattern(true);
                binding.btnChangePinClear.setVisibility(View.GONE);
                binding.changePatternCounter.setText(R.string.onboarding_pin_hint);
                return;
            }
            binding.btnChangePinNext.setEnabled(false);
            container.getPinRepository().savePatternAsync(entered, () -> {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), R.string.change_pin_success, Toast.LENGTH_SHORT).show();
                if (getActivity() instanceof VaultNavigator) {
                    ((VaultNavigator) getActivity()).navigateBack();
                }
            });
        }
    }

    private void showError(String msg) {
        binding.changePinError.setText(msg);
        binding.changePinError.setVisibility(View.VISIBLE);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}