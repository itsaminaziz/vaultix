package com.example.ui.settings;

import android.Manifest;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import com.example.BuildConfig;
import com.example.R;
import com.example.VaultixApp;
import com.example.data.prefs.AppSettings;
import com.example.databinding.FragmentSettingsBinding;
import com.example.di.AppContainer;
import com.example.domain.model.AutoLockTimeout;
import com.example.domain.model.ThemeMode;
import com.example.domain.model.VaultStorageStats;
import com.example.ui.navigation.InPlaceThemeRefreshable;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassDialogHelper;
import com.example.ui.views.GlassStyleHelper;
import com.example.ui.views.PatternLockView;
import com.example.ui.views.ThemePreviewCardView;
import com.example.util.Formatters;
import com.example.util.HapticHelper;
import com.example.util.PermissionHelper;
import com.example.util.SfxManager;

/**
 * Grouped frosted-glass Settings screen covering Appearance (visual Light/Dark/System cards +
 * Haptic feedback toggle), Security, Storage statistics, Danger Zone, and About.
 * Scrolls cleanly behind the persistent Liquid Glass Dynamic Navigation Bar and updates in-place
 * across circular ripple theme transitions with zero lag or drawable glitches.
 */
public class SettingsFragment extends Fragment implements InPlaceThemeRefreshable {

    private FragmentSettingsBinding binding;
    private AppContainer container;
    private boolean isBindingSwitches = false;
    private boolean hasRenderedInitialState = false;
    private boolean requestedCameraOnce = false;
    private boolean awaitingCameraFromSettings = false;
    private int retainedScrollY = 0;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    container.getSettingsRepository().setCaptureOnFailedUnlock(true);
                }
                refreshCameraWarning();
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentSettingsBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        hasRenderedInitialState = false;
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        binding.settingsTopBar.setBlurSourceView(
                requireActivity().findViewById(R.id.screenBlurTarget)
        );

        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.settingsTopBar.setPadding(
                    dp(12),
                    bars.top + dp(8),
                    dp(12),
                    dp(8)
            );
            // Top clearance clears frosted Settings Top Bar; bottom clears Dynamic Navigation Bar
            binding.settingsScroll.setPadding(
                    0,
                    bars.top + dp(58),
                    0,
                    bars.bottom + dp(104)
            );
            return insets;
        });

        GlassBounceHelper.attachBubbleIcon(binding.btnSettingsBack);
        GlassBounceHelper.attachButton(binding.btnFixCamera);
        GlassBounceHelper.attachAllCards(
                binding.rowSettingsHaptic,
                binding.rowSettingsSound,
                binding.rowChangePin,
                binding.rowAutoLock,
                binding.rowFlagSecure,
                binding.rowIntruderCapture,
                binding.rowUnlockCaptures,
                binding.rowEraseVault
        );

        GlassStyleHelper.styleSwitch(binding.switchSettingsHaptic);
        GlassStyleHelper.styleSwitch(binding.switchSettingsSound);
        GlassStyleHelper.styleSwitch(binding.switchFlagSecure);
        GlassStyleHelper.styleSwitch(binding.switchIntruderCapture);

        binding.btnSettingsBack.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            v.postDelayed(() -> {
                if (isAdded() && getActivity() instanceof VaultNavigator) {
                    ((VaultNavigator) getActivity()).navigateBack();
                }
            }, 70L);
        });

        binding.aboutVersionText.setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));

        setupAppearanceControls();
        setupSecurityControls();
        setupDangerZone();
        applyDecoyVisibility(container.getVaultRepository().isDecoyMode());
        observeData();

        if (retainedScrollY > 0) {
            final int restoreY = retainedScrollY;
            binding.settingsScroll.post(() -> {
                if (binding != null) {
                    binding.settingsScroll.scrollTo(0, restoreY);
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (awaitingCameraFromSettings && PermissionHelper.hasCameraPermission(requireContext())) {
            awaitingCameraFromSettings = false;
            container.getSettingsRepository().setCaptureOnFailedUnlock(true);
        }
        refreshCameraWarning();
    }

    private void setupAppearanceControls() {
        binding.cardSettingsLight.setPreviewMode(ThemeMode.LIGHT);
        binding.cardSettingsDark.setPreviewMode(ThemeMode.DARK);
        binding.cardSettingsSystem.setPreviewMode(ThemeMode.SYSTEM);

        View.OnClickListener lightClick = v -> selectTheme(ThemeMode.LIGHT, binding.cardSettingsLight);
        View.OnClickListener darkClick = v -> selectTheme(ThemeMode.DARK, binding.cardSettingsDark);
        View.OnClickListener systemClick = v -> selectTheme(ThemeMode.SYSTEM, binding.cardSettingsSystem);

        binding.cardSettingsLight.setOnClickListener(lightClick);
        binding.colSettingsLight.setOnClickListener(lightClick);
        binding.cardSettingsDark.setOnClickListener(darkClick);
        binding.colSettingsDark.setOnClickListener(darkClick);
        binding.cardSettingsSystem.setOnClickListener(systemClick);
        binding.colSettingsSystem.setOnClickListener(systemClick);

        binding.rowSettingsHaptic.setOnClickListener(v ->
                binding.switchSettingsHaptic.setChecked(!binding.switchSettingsHaptic.isChecked())
        );
        binding.switchSettingsHaptic.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingSwitches) return;
            container.getSettingsRepository().setHapticFeedbackEnabled(isChecked);
            if (isChecked) {
                HapticHelper.confirmToggleOn(buttonView);
            }
        });

        binding.rowSettingsSound.setOnClickListener(v ->
                binding.switchSettingsSound.setChecked(!binding.switchSettingsSound.isChecked())
        );
        binding.switchSettingsSound.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingSwitches) return;
            container.getSettingsRepository().setSoundEffectsEnabled(isChecked);
            if (isChecked) {
                HapticHelper.confirmToggleOn(buttonView);
            }
        });
    }

    private void selectTheme(ThemeMode mode, ThemePreviewCardView anchorCard) {
        HapticHelper.tick(anchorCard);
        if (getActivity() instanceof VaultNavigator) {
            ((VaultNavigator) getActivity()).applyThemeMode(mode, anchorCard);
        }
    }

    private void setupSecurityControls() {
        binding.btnFixCamera.setOnClickListener(v -> {
            HapticHelper.tick(v);
            boolean showRationale = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
            if (requestedCameraOnce && !showRationale) {
                awaitingCameraFromSettings = true;
                PermissionHelper.openAppSettings(requireContext());
            } else {
                requestedCameraOnce = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        });

        binding.rowChangePin.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).openChangePin();
            }
        });

        binding.rowAutoLock.setOnClickListener(v -> {
            HapticHelper.tick(v);
            showAutoLockPicker();
        });

        binding.rowFlagSecure.setOnClickListener(v ->
                binding.switchFlagSecure.setChecked(!binding.switchFlagSecure.isChecked())
        );
        binding.switchFlagSecure.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingSwitches) return;
            HapticHelper.tick(buttonView);
            container.getSettingsRepository().setFlagSecureEnabled(isChecked);
        });

        binding.rowIntruderCapture.setOnClickListener(v ->
                binding.switchIntruderCapture.setChecked(!binding.switchIntruderCapture.isChecked())
        );
        binding.switchIntruderCapture.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingSwitches) return;
            HapticHelper.tick(buttonView);
            if (isChecked && !PermissionHelper.hasCameraPermission(requireContext())) {
                requestedCameraOnce = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
            container.getSettingsRepository().setCaptureOnFailedUnlock(isChecked);
        });

        binding.rowUnlockCaptures.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).openUnlockCaptures();
            }
        });
    }

    private void setupDangerZone() {
        binding.rowEraseVault.setOnClickListener(v -> {
            HapticHelper.tick(v);
            GlassDialogHelper.showPatternVerifyDialog(
                    requireContext(),
                    getString(R.string.settings_erase_confirm_title),
                    getString(R.string.settings_erase_confirm_body),
                    getString(R.string.settings_erase_vault),
                    (enteredPattern, gestureType, patternView, errorView, dialog) -> {
                        errorView.setVisibility(View.GONE);
                        if (gestureType == PatternLockView.GestureType.JOINED) {
                            container.getPinRepository().verifyJoinedPatternAsync(enteredPattern, isMatch -> {
                                if (!isAdded()) return;
                                if (isMatch && container.getVaultRepository().isDecoyMode()) {
                                    // Plausible deniability: pretend erase succeeded without touching real vault
                                    SfxManager.playDelete(requireContext());
                                    dialog.dismiss();
                                    Toast.makeText(
                                            requireContext(),
                                            R.string.settings_erase_vault,
                                            Toast.LENGTH_SHORT
                                    ).show();
                                } else {
                                    HapticHelper.error(requireContext());
                                    patternView.clearPattern(true);
                                    errorView.setText(R.string.lock_incorrect_pin);
                                    errorView.setVisibility(View.VISIBLE);
                                }
                            });
                            return;
                        }

                        container.getPinRepository().verifyClickedPatternAsync(enteredPattern, isMatch -> {
                            if (!isAdded()) return;
                            if (isMatch && !container.getVaultRepository().isDecoyMode()) {
                                SfxManager.playDelete(requireContext());
                                dialog.dismiss();
                                container.getVaultRepository().eraseEntireVaultAsync(() -> {
                                    if (isAdded()) {
                                        Toast.makeText(
                                                requireContext(),
                                                R.string.settings_erase_vault,
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    }
                                });
                            } else {
                                HapticHelper.error(requireContext());
                                patternView.clearPattern(true);
                                errorView.setText(R.string.lock_incorrect_pin);
                                errorView.setVisibility(View.VISIBLE);
                            }
                        });
                    }
            );
        });
    }

    private void observeData() {
        container.getSettingsRepository().observeSettings().observe(
                getViewLifecycleOwner(),
                settings -> renderSettings(settings, requireContext())
        );

        container.getVaultRepository().observeDecoyMode().observe(
                getViewLifecycleOwner(),
                isDecoy -> applyDecoyVisibility(Boolean.TRUE.equals(isDecoy))
        );

        container.getVaultRepository().observeUnseenCaptureCount().observe(getViewLifecycleOwner(), count -> {
            int safe = count != null ? count : 0;
            if (safe > 0) {
                binding.unseenBadgeCount.setVisibility(View.VISIBLE);
                binding.unseenBadgeCount.setText(String.valueOf(safe));
            } else {
                binding.unseenBadgeCount.setVisibility(View.GONE);
            }
        });

        container.getVaultRepository().observeStorageStats().observe(getViewLifecycleOwner(), this::renderStorage);
    }

    private void applyDecoyVisibility(boolean isDecoy) {
        if (binding == null) return;
        int ownerOnlyVisibility = isDecoy ? View.GONE : View.VISIBLE;
        binding.tvSectionSecurity.setVisibility(ownerOnlyVisibility);
        binding.cardSecurityGroup.setVisibility(ownerOnlyVisibility);
        binding.tvSectionStorage.setVisibility(ownerOnlyVisibility);
        binding.cardStorageGroup.setVisibility(ownerOnlyVisibility);
        binding.tvSectionDanger.setVisibility(ownerOnlyVisibility);
        binding.rowEraseVault.setVisibility(ownerOnlyVisibility);
        binding.tvSectionAbout.setVisibility(ownerOnlyVisibility);
        binding.cardAboutGroup.setVisibility(ownerOnlyVisibility);
        refreshCameraWarning();
    }

    private void renderSettings(AppSettings settings, @NonNull Context themeCtx) {
        if (settings == null || binding == null) return;

        boolean animate = hasRenderedInitialState;
        styleThemeColumn(
                binding.cardSettingsLight,
                binding.labelSettingsLight,
                settings.themeMode == ThemeMode.LIGHT,
                animate,
                themeCtx
        );
        styleThemeColumn(
                binding.cardSettingsDark,
                binding.labelSettingsDark,
                settings.themeMode == ThemeMode.DARK,
                animate,
                themeCtx
        );
        styleThemeColumn(
                binding.cardSettingsSystem,
                binding.labelSettingsSystem,
                settings.themeMode == ThemeMode.SYSTEM,
                animate,
                themeCtx
        );

        binding.autoLockValueText.setText(autoLockLabel(settings.autoLockTimeout));

        isBindingSwitches = true;
        binding.switchSettingsHaptic.setChecked(settings.hapticFeedbackEnabled);
        binding.switchSettingsSound.setChecked(settings.soundEffectsEnabled);
        binding.switchFlagSecure.setChecked(settings.flagSecureEnabled);
        binding.switchIntruderCapture.setChecked(settings.captureOnFailedUnlock);
        isBindingSwitches = false;

        hasRenderedInitialState = true;
        refreshCameraWarning();
    }

    private void styleThemeColumn(
            ThemePreviewCardView card,
            TextView label,
            boolean selected,
            boolean animate,
            @NonNull Context themeCtx
    ) {
        card.setCardSelected(selected, animate);
        label.setTextColor(ContextCompat.getColor(
                themeCtx,
                selected ? R.color.vaultix_text_primary : R.color.vaultix_text_secondary
        ));
        label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void renderStorage(VaultStorageStats stats) {
        if (stats == null || binding == null) return;
        binding.storageItemsText.setText(getString(
                R.string.settings_storage_items,
                stats.totalCount,
                stats.photoCount,
                stats.videoCount
        ));
        binding.storageSizeText.setText(Formatters.formatFileSize(stats.totalBytes));
    }

    private void refreshCameraWarning() {
        if (binding == null || !isAdded()) return;
        if (container.getVaultRepository().isDecoyMode()) {
            binding.cameraWarningCard.setVisibility(View.GONE);
            return;
        }
        boolean hasCamera = PermissionHelper.hasCameraPermission(requireContext());
        binding.cameraWarningCard.setVisibility(hasCamera ? View.GONE : View.VISIBLE);
    }

    private void showAutoLockPicker() {
        AutoLockTimeout[] values = AutoLockTimeout.values();
        String[] labels = new String[values.length];
        AutoLockTimeout current = container.getSettingsRepository().readSnapshot().autoLockTimeout;
        int selectedIndex = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = autoLockLabel(values[i]);
            if (values[i] == current) selectedIndex = i;
        }
        GlassDialogHelper.showSingleChoiceDialog(
                requireContext(),
                getString(R.string.settings_auto_lock),
                labels,
                selectedIndex,
                idx -> container.getSettingsRepository().setAutoLockTimeout(values[idx])
        );
    }

    private String autoLockLabel(AutoLockTimeout timeout) {
        switch (timeout) {
            case THIRTY_SECONDS:
                return getString(R.string.settings_autolock_30s);
            case ONE_MINUTE:
                return getString(R.string.settings_autolock_1m);
            case FIVE_MINUTES:
                return getString(R.string.settings_autolock_5m);
            case IMMEDIATELY:
            default:
                return getString(R.string.settings_autolock_immediate);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onThemeUpdatedInPlace() {
        if (binding == null || !isAdded()) return;
        Context freshCtx = GlassStyleHelper.createFreshThemeContext(requireContext());

        int textPrimary = ContextCompat.getColor(freshCtx, R.color.vaultix_text_primary);
        int textSecondary = ContextCompat.getColor(freshCtx, R.color.vaultix_text_secondary);
        int textMuted = ContextCompat.getColor(freshCtx, R.color.vaultix_text_muted);
        int textOnAccent = ContextCompat.getColor(freshCtx, R.color.vaultix_text_on_accent);
        int danger = ContextCompat.getColor(freshCtx, R.color.vaultix_danger);
        int warning = ContextCompat.getColor(freshCtx, R.color.vaultix_warning);
        int borderSubtle = ContextCompat.getColor(freshCtx, R.color.vaultix_glass_border_subtle);

        ColorStateList textPrimaryTint = ColorStateList.valueOf(textPrimary);
        ColorStateList textMutedTint = ColorStateList.valueOf(textMuted);
        ColorStateList dangerTint = ColorStateList.valueOf(danger);

        // Top bar
        GlassStyleHelper.setFreshBackground(binding.settingsTopBar, freshCtx, R.drawable.bg_glass_bar);
        binding.settingsTopBar.reloadColors(freshCtx);
        GlassStyleHelper.setFreshBackground(binding.btnSettingsBack, freshCtx, R.drawable.bg_glass_icon_bubble);
        ImageViewCompat.setImageTintList(binding.btnSettingsBack, textPrimaryTint);
        binding.tvSettingsTitle.setTextColor(textPrimary);

        // Camera warning card
        GlassStyleHelper.setFreshBackground(binding.cameraWarningCard, freshCtx, R.drawable.bg_glass_warning);
        ImageViewCompat.setImageTintList(binding.ivCameraWarning, ColorStateList.valueOf(warning));
        binding.tvCameraWarningTitle.setTextColor(warning);
        binding.tvCameraWarningBody.setTextColor(warning);
        GlassStyleHelper.setFreshBackground(binding.btnFixCamera, freshCtx, R.drawable.bg_glass_button_primary);
        binding.btnFixCamera.setTextColor(textOnAccent);

        // Section labels
        binding.tvSectionAppearance.setTextColor(textMuted);
        binding.tvSectionSecurity.setTextColor(textMuted);
        binding.tvSectionStorage.setTextColor(textMuted);
        binding.tvSectionDanger.setTextColor(danger);
        binding.tvSectionAbout.setTextColor(textMuted);

        // Glass cards
        GlassStyleHelper.setFreshBackground(binding.cardAppearanceGroup, freshCtx, R.drawable.bg_glass_card);
        GlassStyleHelper.setFreshBackground(binding.cardSecurityGroup, freshCtx, R.drawable.bg_glass_card);
        GlassStyleHelper.setFreshBackground(binding.cardStorageGroup, freshCtx, R.drawable.bg_glass_card);
        GlassStyleHelper.setFreshBackground(binding.rowEraseVault, freshCtx, R.drawable.bg_glass_button_danger);
        GlassStyleHelper.setFreshBackground(binding.cardAboutGroup, freshCtx, R.drawable.bg_glass_card);

        // Appearance contents
        ImageViewCompat.setImageTintList(binding.ivSettingsMoon, textPrimaryTint);
        binding.tvSettingsColorMode.setTextColor(textPrimary);
        binding.cardSettingsLight.refreshHostTheme();
        binding.cardSettingsDark.refreshHostTheme();
        binding.cardSettingsSystem.refreshHostTheme();
        binding.dividerAppearance.setBackgroundColor(borderSubtle);
        ImageViewCompat.setImageTintList(binding.ivSettingsHaptic, textPrimaryTint);
        binding.tvSettingsHaptic.setTextColor(textPrimary);
        GlassStyleHelper.styleSwitch(binding.switchSettingsHaptic, freshCtx);
        ImageViewCompat.setImageTintList(binding.ivSettingsSound, textPrimaryTint);
        binding.tvSettingsSound.setTextColor(textPrimary);
        GlassStyleHelper.styleSwitch(binding.switchSettingsSound, freshCtx);

        // Security contents
        binding.tvChangePinTitle.setTextColor(textPrimary);
        ImageViewCompat.setImageTintList(binding.ivChangePinChevron, textMutedTint);
        binding.dividerSec1.setBackgroundColor(borderSubtle);

        binding.tvAutoLockTitle.setTextColor(textPrimary);
        binding.autoLockValueText.setTextColor(textSecondary);
        ImageViewCompat.setImageTintList(binding.ivAutoLockChevron, textMutedTint);
        binding.dividerSec2.setBackgroundColor(borderSubtle);

        binding.tvFlagSecureTitle.setTextColor(textPrimary);
        binding.tvFlagSecureSubtitle.setTextColor(textSecondary);
        GlassStyleHelper.styleSwitch(binding.switchFlagSecure, freshCtx);
        binding.dividerSec3.setBackgroundColor(borderSubtle);

        binding.tvIntruderTitle.setTextColor(textPrimary);
        binding.tvIntruderSubtitle.setTextColor(textSecondary);
        GlassStyleHelper.styleSwitch(binding.switchIntruderCapture, freshCtx);
        binding.dividerSec4.setBackgroundColor(borderSubtle);

        binding.tvUnlockCapturesTitle.setTextColor(textPrimary);
        binding.tvUnlockCapturesSubtitle.setTextColor(textSecondary);
        GlassStyleHelper.setFreshBackground(binding.unseenBadgeCount, freshCtx, R.drawable.bg_glass_badge);
        binding.unseenBadgeCount.setTextColor(textOnAccent);
        ImageViewCompat.setImageTintList(binding.ivUnlockCapturesChevron, textMutedTint);

        // Storage, Danger Zone, About
        binding.storageItemsText.setTextColor(textPrimary);
        binding.storageSizeText.setTextColor(textSecondary);
        binding.tvEraseTitle.setTextColor(danger);
        binding.tvEraseSubtitle.setTextColor(textSecondary);
        ImageViewCompat.setImageTintList(binding.ivEraseDelete, dangerTint);
        binding.aboutVersionText.setTextColor(textPrimary);
        binding.tvAboutPrivacy.setTextColor(textSecondary);

        renderSettings(container.getSettingsRepository().readSnapshot(), freshCtx);
    }

    @Override
    public void onDestroyView() {
        if (binding != null) {
            retainedScrollY = binding.settingsScroll.getScrollY();
        }
        super.onDestroyView();
        binding = null;
    }
}
