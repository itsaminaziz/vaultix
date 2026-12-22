package com.example;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import com.example.data.media.DeviceMediaSource;
import com.example.data.prefs.AppSettings;
import com.example.di.AppContainer;
import com.example.domain.model.DeviceMediaItem;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.ThemeMode;
import com.example.ui.lock.LockFragment;
import com.example.ui.navigation.InPlaceThemeRefreshable;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.vault.MediaPickerFragment;
import com.example.ui.onboarding.OnboardingFragment;
import com.example.ui.settings.ChangePinFragment;
import com.example.ui.settings.SettingsFragment;
import com.example.ui.settings.UnlockCapturesFragment;
import com.example.ui.vault.VaultFragment;
import com.example.ui.vault.ViewerFragment;
import com.example.ui.views.AnimatedGradientBackgroundView;
import com.example.ui.views.FlexibleGlassDockLayout;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassStyleHelper;
import com.example.ui.views.ThemePreviewCardView;
import com.example.ui.views.ThemeRippleOverlayView;
import com.example.util.HapticHelper;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.ArrayList;
import java.util.List;

/**
 * Single-Activity host managing:
 * - Instant SplashScreen hold until theme & onboarding state are loaded (zero theme flash)
 * - Persistent iOS-style Liquid Glass Dynamic Navigation Bar & Theme Popover across Vault & Settings
 * - Glitch-free, zero-latency circular liquid-glass ripple transitions between Light, Dark, and System
 * - Activity-scoped background auto-lock enforcement
 */
public class MainActivity extends AppCompatActivity implements VaultNavigator {

    private static final String STATE_UNLOCKED = "vaultix_unlocked";
    private static final String STATE_DECOY_MODE = "vaultix_decoy_mode";
    private static final String STATE_POPOVER_OPEN = "vaultix_popover_open";
    private static final long THEME_RIPPLE_DURATION_MS = 950L;
    private static final long UNLOCK_RIPPLE_DURATION_MS = 640L;

    private AppContainer container;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FrameLayout rootContainer;
    private ImageView themeTransitionBackdrop;
    private FrameLayout appContentFrame;
    private FrameLayout screenBlurTarget;
    private AnimatedGradientBackgroundView animatedBackdrop;
    private ThemeRippleOverlayView themeRippleOverlay;

    // Persistent Liquid Glass Dynamic Dock & Theme Popover views
    private FlexibleGlassDockLayout bottomMenuBar;
    private ImageView ivDockSettings;
    private TextView tvDockSettings;
    private FrameLayout flDockAddCircle;
    private ImageView ivDockAdd;
    private TextView tvDockAdd;
    private LinearLayout btnTheme;
    private ImageView ivDockTheme;
    private TextView tvDockTheme;

    private FrameLayout themePopoverOverlay;
    private LinearLayout themePopoverCard;
    private ImageView ivPopoverMoon;
    private TextView tvPopoverColorMode;
    private ThemePreviewCardView previewCardLight;
    private ThemePreviewCardView previewCardDark;
    private ThemePreviewCardView previewCardSystem;
    private TextView labelThemeLight;
    private TextView labelThemeDark;
    private TextView labelThemeSystem;
    private View dividerPopover;
    private LinearLayout rowPopoverHaptic;
    private ImageView ivPopoverHaptic;
    private TextView tvPopoverHaptic;
    private MaterialSwitch switchPopoverHaptic;
    private LinearLayout rowPopoverSound;
    private ImageView ivPopoverSound;
    private TextView tvPopoverSound;
    private MaterialSwitch switchPopoverSound;

    private boolean isUnlocked = false;
    private boolean isDecoySession = false;
    private boolean isInitialBootReady = false;
    private boolean isThemePopoverOpen = false;
    private boolean isDockSuppressedBySelection = false;
    private boolean isBindingPopoverSwitch = false;
    private boolean hasRenderedPopoverSettingsOnce = false;
    private boolean pendingDeferredLock = false;
    private long backgroundedAtMs = 0L;
    private int currentNightBits = Configuration.UI_MODE_NIGHT_UNDEFINED;

    private float pendingRevealX = -1f;
    private float pendingRevealY = -1f;
    private float pendingRevealStartRadius = 0f;
    private boolean hasArmedThemeSnapshot = false;
    private boolean didTriggerThemeReveal = false;
    private final Bitmap[] snapshotPool = new Bitmap[2];
    private final Canvas snapshotCanvas = new Canvas();
    private int activePoolSlot = 0;
    @Nullable
    private AnimatorSet activeThemeAnimator;

    private final List<Uri> pendingSharedUris = new ArrayList<>();

    private final OnBackPressedCallback popoverBackCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            setThemePopoverOpen(false, true);
        }
    };

    private final FragmentManager.FragmentLifecycleCallbacks fragmentBarCallbacks =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentResumed(
                        @NonNull FragmentManager fm,
                        @NonNull Fragment f
                ) {
                    updateSystemBarAppearance(f instanceof ViewerFragment);
                    if (animatedBackdrop != null) {
                        animatedBackdrop.setVisibility(
                                f instanceof ViewerFragment ? View.INVISIBLE : View.VISIBLE
                        );
                    }
                    if (!(f instanceof VaultFragment)) {
                        isDockSuppressedBySelection = false;
                    }
                    syncDockForFragment(f);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splashScreen = SplashScreen.installSplashScreen(this);
        splashScreen.setKeepOnScreenCondition(() -> !isInitialBootReady);

        container = ((VaultixApp) getApplication()).getContainer();
        AppSettings initialSettings = container.getSettingsRepository().readSnapshot();
        applyNightModeDelegate(initialSettings.themeMode);

        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        bindViews();
        setupPersistentDockAndPopover();

        currentNightBits = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        updateSystemBarAppearance(false);

        applyFlagSecure(initialSettings.flagSecureEnabled);
        container.getSettingsRepository().observeSettings().observe(this, settings -> {
            if (settings != null) {
                applyFlagSecure(settings.flagSecureEnabled);
                renderPopoverAppearanceSettings(settings, this);
            }
        });

        getOnBackPressedDispatcher().addCallback(this, popoverBackCallback);
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(fragmentBarCallbacks, false);

        if (savedInstanceState != null) {
            isUnlocked = savedInstanceState.getBoolean(STATE_UNLOCKED, false);
            isDecoySession = savedInstanceState.getBoolean(STATE_DECOY_MODE, false);
            isThemePopoverOpen = savedInstanceState.getBoolean(STATE_POPOVER_OPEN, false);
            container.getVaultRepository().setDecoyMode(isUnlocked && isDecoySession);
        }

        if (savedInstanceState == null) {
            boolean needsOnboarding = !initialSettings.onboardingCompleted
                    || !container.getPinRepository().hasPattern();
            Fragment startFragment = needsOnboarding ? new OnboardingFragment() : new LockFragment();
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainer, startFragment)
                    .commit();
        } else {
            renderThemePopoverVisibility(isThemePopoverOpen, false);
        }

        isInitialBootReady = true;
        
        if (appContentFrame != null) {
            appContentFrame.setBackgroundColor(ContextCompat.getColor(this, R.color.vaultix_bg_top));
        }

        Looper.myQueue().addIdleHandler(() -> {
            if (!isDestroyed() && rootContainer != null
                    && rootContainer.getWidth() > 0 && rootContainer.getHeight() > 0) {
                obtainPoolBitmap(0, rootContainer.getWidth(), rootContainer.getHeight());
            }
            return false;
        });

        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        List<Uri> extracted = DeviceMediaSource.extractSharedUris(intent);
        if (!extracted.isEmpty()) {
            pendingSharedUris.addAll(extracted);
        }
        processPendingSharedUris();
    }

    private void processPendingSharedUris() {
        if (isUnlocked && !pendingSharedUris.isEmpty()) {
            List<Uri> urisToProcess = new ArrayList<>(pendingSharedUris);
            pendingSharedUris.clear();

            container.getIoExecutor().execute(() -> {
                DeviceMediaSource mediaSource = container.getDeviceMediaSource();
                List<DeviceMediaItem> mapped = mediaSource.mapImportUris(urisToProcess, true);
                if (mapped.isEmpty() || isFinishing() || isDestroyed()) return;

                List<DeviceMediaItem> normalized = new ArrayList<>(mapped.size());
                for (DeviceMediaItem item : mapped) {
                    Uri deletable = mediaSource.resolveDeletableMediaStoreUri(this, item);
                    if (DeviceMediaSource.isDirectMediaStoreUri(deletable)) {
                        normalized.add(new DeviceMediaItem(
                                item.mediaStoreId,
                                item.contentUri,
                                deletable,
                                item.displayName,
                                item.mimeType,
                                item.mediaType,
                                item.sizeBytes,
                                item.durationMs,
                                item.dateAddedSeconds,
                                true
                        ));
                    } else {
                        normalized.add(item);
                    }
                }

                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        FragmentManager fm = getSupportFragmentManager();
                        Fragment active = fm.findFragmentById(R.id.fragmentContainer);
                        if (active instanceof SettingsFragment && !fm.isStateSaved()) {
                            fm.popBackStack();
                        }
                        container.getVaultRepository().startImport(normalized);
                    }
                });
            });
        }
    }

    private void bindViews() {
        rootContainer = findViewById(R.id.rootContainer);
        themeTransitionBackdrop = findViewById(R.id.themeTransitionBackdrop);
        appContentFrame = findViewById(R.id.appContentFrame);
        screenBlurTarget = findViewById(R.id.screenBlurTarget);
        animatedBackdrop = findViewById(R.id.animatedBackdrop);
        themeRippleOverlay = findViewById(R.id.themeRippleOverlay);

        bottomMenuBar = findViewById(R.id.bottomMenuBar);
        ivDockSettings = findViewById(R.id.ivDockSettings);
        tvDockSettings = findViewById(R.id.tvDockSettings);
        flDockAddCircle = findViewById(R.id.flDockAddCircle);
        ivDockAdd = findViewById(R.id.ivDockAdd);
        tvDockAdd = findViewById(R.id.tvDockAdd);
        btnTheme = findViewById(R.id.btnTheme);
        ivDockTheme = findViewById(R.id.ivDockTheme);
        tvDockTheme = findViewById(R.id.tvDockTheme);

        themePopoverOverlay = findViewById(R.id.themePopoverOverlay);
        themePopoverCard = findViewById(R.id.themePopoverCard);
        ivPopoverMoon = findViewById(R.id.ivPopoverMoon);
        tvPopoverColorMode = findViewById(R.id.tvPopoverColorMode);
        previewCardLight = findViewById(R.id.previewCardLight);
        previewCardDark = findViewById(R.id.previewCardDark);
        previewCardSystem = findViewById(R.id.previewCardSystem);
        labelThemeLight = findViewById(R.id.labelThemeLight);
        labelThemeDark = findViewById(R.id.labelThemeDark);
        labelThemeSystem = findViewById(R.id.labelThemeSystem);
        dividerPopover = findViewById(R.id.dividerPopover);
        rowPopoverHaptic = findViewById(R.id.rowPopoverHaptic);
        ivPopoverHaptic = findViewById(R.id.ivPopoverHaptic);
        tvPopoverHaptic = findViewById(R.id.tvPopoverHaptic);
        switchPopoverHaptic = findViewById(R.id.switchPopoverHaptic);
        rowPopoverSound = findViewById(R.id.rowPopoverSound);
        ivPopoverSound = findViewById(R.id.ivPopoverSound);
        tvPopoverSound = findViewById(R.id.tvPopoverSound);
        switchPopoverSound = findViewById(R.id.switchPopoverSound);
    }

    private void setupPersistentDockAndPopover() {
        bottomMenuBar.setBlurSourceView(screenBlurTarget);

        ViewCompat.setOnApplyWindowInsetsListener(appContentFrame, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());

            ViewGroup.MarginLayoutParams menuLp =
                    (ViewGroup.MarginLayoutParams) bottomMenuBar.getLayoutParams();
            menuLp.bottomMargin = bars.bottom + dp(12);
            bottomMenuBar.setLayoutParams(menuLp);

            ViewGroup.MarginLayoutParams popoverLp =
                    (ViewGroup.MarginLayoutParams) themePopoverCard.getLayoutParams();
            popoverLp.bottomMargin = bars.bottom + dp(100);
            int maxWidthPx = dp(344);
            int availWidth = getResources().getDisplayMetrics().widthPixels - dp(36);
            if (availWidth > 0) {
                popoverLp.width = Math.min(maxWidthPx, availWidth);
            }
            themePopoverCard.setLayoutParams(popoverLp);
            return insets;
        });

        GlassBounceHelper.attachCard(rowPopoverHaptic);
        GlassStyleHelper.styleSwitch(switchPopoverHaptic);
        GlassBounceHelper.attachCard(rowPopoverSound);
        GlassStyleHelper.styleSwitch(switchPopoverSound);

        previewCardLight.setPreviewMode(ThemeMode.LIGHT);
        previewCardDark.setPreviewMode(ThemeMode.DARK);
        previewCardSystem.setPreviewMode(ThemeMode.SYSTEM);

        View.OnClickListener lightClick = v -> onPopoverThemeClicked(ThemeMode.LIGHT, previewCardLight);
        View.OnClickListener darkClick = v -> onPopoverThemeClicked(ThemeMode.DARK, previewCardDark);
        View.OnClickListener systemClick = v -> onPopoverThemeClicked(ThemeMode.SYSTEM, previewCardSystem);

        previewCardLight.setOnClickListener(lightClick);
        findViewById(R.id.colThemeLight).setOnClickListener(lightClick);
        previewCardDark.setOnClickListener(darkClick);
        findViewById(R.id.colThemeDark).setOnClickListener(darkClick);
        previewCardSystem.setOnClickListener(systemClick);
        findViewById(R.id.colThemeSystem).setOnClickListener(systemClick);

        rowPopoverHaptic.setOnClickListener(v ->
                switchPopoverHaptic.setChecked(!switchPopoverHaptic.isChecked())
        );
        switchPopoverHaptic.setOnCheckedChangeListener((btn, isChecked) -> {
            if (isBindingPopoverSwitch) return;
            container.getSettingsRepository().setHapticFeedbackEnabled(isChecked);
            if (isChecked) {
                HapticHelper.confirmToggleOn(btn);
            }
        });

        rowPopoverSound.setOnClickListener(v ->
                switchPopoverSound.setChecked(!switchPopoverSound.isChecked())
        );
        switchPopoverSound.setOnCheckedChangeListener((btn, isChecked) -> {
            if (isBindingPopoverSwitch) return;
            container.getSettingsRepository().setSoundEffectsEnabled(isChecked);
            if (isChecked) {
                HapticHelper.confirmToggleOn(btn);
            }
        });

        themePopoverOverlay.setOnClickListener(v -> setThemePopoverOpen(false, true));

        bottomMenuBar.setOnDockItemSelectedListener((index, itemView) -> {
            if (index == 0) {
                boolean wasPopoverOpen = isThemePopoverOpen;
                setThemePopoverOpen(false, true);
                Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
                if (current instanceof SettingsFragment) {
                    if (!wasPopoverOpen) {
                        mainHandler.postDelayed(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                navigateBack();
                            }
                        }, 75L);
                    }
                } else {
                    mainHandler.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            openSettings();
                        }
                    }, 80L);
                }
            } else if (index == 1) {
                setThemePopoverOpen(false, true);
                Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
                if (current instanceof SettingsFragment) {
                    mainHandler.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            navigateBack();
                        }
                    }, 75L);
                } else {
                    mainHandler.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            openMediaPicker();
                        }
                    }, 75L);
                }
            } else if (index == 2) {
                setThemePopoverOpen(!isThemePopoverOpen, true);
            }
        });
    }

    private void onPopoverThemeClicked(ThemeMode mode, ThemePreviewCardView cardView) {
        HapticHelper.tick(cardView);
        applyThemeMode(mode, cardView);
    }

    private void syncDockForFragment(@Nullable Fragment activeFragment) {
        if (bottomMenuBar == null) return;
        boolean eligibleScreen = (activeFragment instanceof VaultFragment)
                || (activeFragment instanceof SettingsFragment);
        boolean shouldShow = isUnlocked && eligibleScreen && !isDockSuppressedBySelection;

        if (!shouldShow) {
            if (isThemePopoverOpen) {
                setThemePopoverOpen(false, false);
            }
            bottomMenuBar.setVisibility(View.GONE);
            bottomMenuBar.setPinnedSlot(-1);
            return;
        }

        bottomMenuBar.setVisibility(View.VISIBLE);
        updatePinnedSlotForState(activeFragment);
    }

    private void updatePinnedSlotForState(@Nullable Fragment activeFragment) {
        if (bottomMenuBar == null) return;
        boolean isSettings = activeFragment instanceof SettingsFragment;

        if (isThemePopoverOpen) {
            bottomMenuBar.setPinnedSlot(2);
        } else if (isSettings) {
            bottomMenuBar.setPinnedSlot(0);
        } else {
            bottomMenuBar.setPinnedSlot(-1);
        }

        int targetIcon = isSettings ? R.drawable.ic_home : R.drawable.ic_add;
        int targetText = isSettings ? R.string.vault_home : R.string.vault_add;

        if (tvDockAdd != null && !tvDockAdd.getText().toString().equals(getString(targetText))) {
            ivDockAdd.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                if (isDestroyed()) return;
                ivDockAdd.setImageResource(targetIcon);
                ivDockAdd.animate().alpha(1f).setDuration(120).start();
            }).start();

            tvDockAdd.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                if (isDestroyed()) return;
                tvDockAdd.setText(targetText);
                tvDockAdd.animate().alpha(1f).setDuration(120).start();
            }).start();
        }
    }

    private void setThemePopoverOpen(boolean open, boolean animate) {
        if (isThemePopoverOpen == open
                && (themePopoverOverlay == null
                || (open == (themePopoverOverlay.getVisibility() == View.VISIBLE)))) {
            return;
        }
        isThemePopoverOpen = open;
        popoverBackCallback.setEnabled(open);
        renderThemePopoverVisibility(open, animate);
    }

    private void renderThemePopoverVisibility(boolean open, boolean animate) {
        if (themePopoverOverlay == null || themePopoverCard == null || bottomMenuBar == null) return;

        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        updatePinnedSlotForState(current);
        btnTheme.setSelected(open);
        updatePopoverBackdropBlur(open);

        themePopoverCard.animate().cancel();
        if (open) {
            themePopoverOverlay.setVisibility(View.VISIBLE);
            if (!animate) {
                themePopoverCard.setAlpha(1f);
                themePopoverCard.setScaleX(1f);
                themePopoverCard.setScaleY(1f);
                themePopoverCard.setTranslationY(0f);
            } else {
                themePopoverCard.setAlpha(0f);
                themePopoverCard.setScaleX(0.90f);
                themePopoverCard.setScaleY(0.90f);
                themePopoverCard.setTranslationY(dp(18));
                themePopoverCard.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(240L)
                        .setInterpolator(new OvershootInterpolator(0.75f))
                        .start();
            }
        } else {
            if (!animate || themePopoverOverlay.getVisibility() != View.VISIBLE) {
                themePopoverOverlay.setVisibility(View.GONE);
            } else {
                themePopoverCard.animate()
                        .alpha(0f)
                        .scaleX(0.93f)
                        .scaleY(0.93f)
                        .translationY(dp(14))
                        .setDuration(170L)
                        .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                        .withEndAction(() -> {
                            if (themePopoverOverlay != null && !isThemePopoverOpen) {
                                themePopoverOverlay.setVisibility(View.GONE);
                            }
                        })
                        .start();
            }
        }
    }

    @Override
    public void setScreenBlur(boolean blur) {
        updatePopoverBackdropBlur(blur);
    }

    private void updatePopoverBackdropBlur(boolean blur) {
        if (screenBlurTarget == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        screenBlurTarget.setRenderEffect(
                blur ? RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP) : null
        );
    }

    private void renderPopoverAppearanceSettings(AppSettings settings, @NonNull Context themeCtx) {
        if (settings == null || previewCardLight == null) return;
        boolean animateCards = hasRenderedPopoverSettingsOnce;
        stylePopoverThemeColumn(
                previewCardLight,
                labelThemeLight,
                settings.themeMode == ThemeMode.LIGHT,
                animateCards,
                themeCtx
        );
        stylePopoverThemeColumn(
                previewCardDark,
                labelThemeDark,
                settings.themeMode == ThemeMode.DARK,
                animateCards,
                themeCtx
        );
        stylePopoverThemeColumn(
                previewCardSystem,
                labelThemeSystem,
                settings.themeMode == ThemeMode.SYSTEM,
                animateCards,
                themeCtx
        );

        isBindingPopoverSwitch = true;
        switchPopoverHaptic.setChecked(settings.hapticFeedbackEnabled);
        switchPopoverSound.setChecked(settings.soundEffectsEnabled);
        isBindingPopoverSwitch = false;
        hasRenderedPopoverSettingsOnce = true;
    }

    private void stylePopoverThemeColumn(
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

    private void refreshPersistentChromeThemeInPlace(@NonNull Context freshCtx) {
        int textPrimary = ContextCompat.getColor(freshCtx, R.color.vaultix_text_primary);
        int textSecondary = ContextCompat.getColor(freshCtx, R.color.vaultix_text_secondary);
        int textOnAccent = ContextCompat.getColor(freshCtx, R.color.vaultix_text_on_accent);
        int accent = ContextCompat.getColor(freshCtx, R.color.vaultix_accent_violet);
        int borderSubtle = ContextCompat.getColor(freshCtx, R.color.vaultix_glass_border_subtle);
        ColorStateList textPrimaryTint = ColorStateList.valueOf(textPrimary);

        // Theme Popover
        GlassStyleHelper.setFreshBackground(themePopoverCard, freshCtx, R.drawable.bg_theme_popup);
        ImageViewCompat.setImageTintList(ivPopoverMoon, textPrimaryTint);
        tvPopoverColorMode.setTextColor(textPrimary);
        previewCardLight.refreshHostTheme();
        previewCardDark.refreshHostTheme();
        previewCardSystem.refreshHostTheme();
        dividerPopover.setBackgroundColor(borderSubtle);
        ImageViewCompat.setImageTintList(ivPopoverHaptic, textPrimaryTint);
        tvPopoverHaptic.setTextColor(textPrimary);
        GlassStyleHelper.styleSwitch(switchPopoverHaptic, freshCtx);
        ImageViewCompat.setImageTintList(ivPopoverSound, textPrimaryTint);
        tvPopoverSound.setTextColor(textPrimary);
        GlassStyleHelper.styleSwitch(switchPopoverSound, freshCtx);
        renderPopoverAppearanceSettings(container.getSettingsRepository().readSnapshot(), freshCtx);

        // Persistent Liquid Glass Dynamic Dock
        GlassStyleHelper.setFreshBackground(bottomMenuBar, freshCtx, R.drawable.bg_bottom_menu);
        bottomMenuBar.reloadColors(freshCtx);
        ImageViewCompat.setImageTintList(ivDockSettings, textPrimaryTint);
        tvDockSettings.setTextColor(textSecondary);
        GlassStyleHelper.setFreshBackground(flDockAddCircle, freshCtx, R.drawable.bg_bottom_add_button);
        ImageViewCompat.setImageTintList(ivDockAdd, ColorStateList.valueOf(textOnAccent));
        tvDockAdd.setTextColor(accent);
        ImageViewCompat.setImageTintList(ivDockTheme, textPrimaryTint);
        tvDockTheme.setTextColor(textSecondary);
    }

    @Override
    public void setDockSuppressed(boolean suppressed) {
        if (this.isDockSuppressedBySelection == suppressed) return;
        this.isDockSuppressedBySelection = suppressed;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        syncDockForFragment(current);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (pendingDeferredLock) {
            lockVaultImmediately();
        } else if (isUnlocked && backgroundedAtMs > 0L) {
            AppSettings settings = container.getSettingsRepository().readSnapshot();
            long elapsed = System.currentTimeMillis() - backgroundedAtMs;
            backgroundedAtMs = 0L;
            if (elapsed >= settings.autoLockTimeout.getDurationMs()) {
                lockVaultImmediately();
            }
        } else {
            backgroundedAtMs = 0L;
        }
    }

    @Override
    protected void onStop() {
        if (isUnlocked && !isChangingConfigurations()) {
            backgroundedAtMs = System.currentTimeMillis();
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_UNLOCKED, isUnlocked);
        outState.putBoolean(STATE_DECOY_MODE, isDecoySession);
        outState.putBoolean(STATE_POPOVER_OPEN, isThemePopoverOpen);
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        cancelActiveThemeTransition();
        recycleSnapshotPool();
        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(fragmentBarCallbacks);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int newNightBits = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (newNightBits == currentNightBits) {
            return;
        }
        currentNightBits = newNightBits;

        EdgeToEdge.enable(this);

        boolean isActivityStarted =
                getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED);

        if (isActivityStarted
                && !hasArmedThemeSnapshot
                && rootContainer != null
                && rootContainer.getWidth() > 0) {
            if (themeRippleOverlay != null) {
                themeRippleOverlay.resetDefaultThemeWaveStyle();
            }
            pendingRevealX = rootContainer.getWidth() * 0.5f;
            pendingRevealY = rootContainer.getHeight() * 0.12f;
            pendingRevealStartRadius = 0f;
            capturePreThemeSnapshot();
        }

        Context freshCtx = GlassStyleHelper.createFreshThemeContext(this);

        if (rootContainer != null) {
            int bgColor = ContextCompat.getColor(freshCtx, R.color.vaultix_bg_top);
            rootContainer.setBackgroundColor(bgColor);
            if (appContentFrame != null) {
                appContentFrame.setBackgroundColor(bgColor);
            }
        }
        if (animatedBackdrop != null) {
            animatedBackdrop.reloadPalette();
        }
        refreshPersistentChromeThemeInPlace(freshCtx);

        Fragment activeFragment = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        updateSystemBarAppearance(activeFragment instanceof ViewerFragment);

        boolean refreshedInPlace = false;
        if (activeFragment instanceof InPlaceThemeRefreshable) {
            ((InPlaceThemeRefreshable) activeFragment).onThemeUpdatedInPlace();
            refreshedInPlace = true;
        } else if (activeFragment != null && isActivityStarted) {
            FragmentManager fm = getSupportFragmentManager();
            fm.beginTransaction().detach(activeFragment).commitNowAllowingStateLoss();
            fm.beginTransaction().attach(activeFragment).commitNowAllowingStateLoss();
            if (appContentFrame != null) {
                ViewCompat.requestApplyInsets(appContentFrame);
                int w = appContentFrame.getWidth();
                int h = appContentFrame.getHeight();
                if (w > 0 && h > 0) {
                    appContentFrame.measure(
                            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                    );
                    appContentFrame.layout(0, 0, w, h);
                }
            }
        }

        if (isActivityStarted && hasArmedThemeSnapshot && appContentFrame != null) {
            didTriggerThemeReveal = true;
            startCircularThemeReveal(refreshedInPlace);
        } else {
            cancelActiveThemeTransition();
        }
    }

    private void lockVaultImmediately() {
        isUnlocked = false;
        isDecoySession = false;
        container.getVaultRepository().setDecoyMode(false);
        setThemePopoverOpen(false, false);
        AppSettings settings = container.getSettingsRepository().readSnapshot();
        if (!settings.onboardingCompleted || !container.getPinRepository().hasPattern()) {
            pendingDeferredLock = false;
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) {
            pendingDeferredLock = true;
            return;
        }
        pendingDeferredLock = false;
        fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        fm.beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, new LockFragment())
                .commit();
    }

    private void applyFlagSecure(boolean enabled) {
        if (enabled) {
            getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
            );
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private void updateSystemBarAppearance(boolean forceLightIconsOnDarkSurface) {
        boolean isNight = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean useDarkSystemBarIcons = !forceLightIconsOnDarkSurface && !isNight;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(useDarkSystemBarIcons);
        controller.setAppearanceLightNavigationBars(useDarkSystemBarIcons);
    }

    private int toDelegateNightMode(ThemeMode mode) {
        if (mode == ThemeMode.LIGHT) {
            return AppCompatDelegate.MODE_NIGHT_NO;
        } else if (mode == ThemeMode.DARK) {
            return AppCompatDelegate.MODE_NIGHT_YES;
        }
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    private void applyNightModeDelegate(ThemeMode mode) {
        int desiredMode = toDelegateNightMode(mode);
        if (AppCompatDelegate.getDefaultNightMode() != desiredMode) {
            AppCompatDelegate.setDefaultNightMode(desiredMode);
        }
    }

    @Override
    public void applyThemeMode(ThemeMode mode, @Nullable View anchorView) {
        if (themeRippleOverlay != null) {
            themeRippleOverlay.resetDefaultThemeWaveStyle();
        }
        if (rootContainer != null && rootContainer.getWidth() > 0 && rootContainer.getHeight() > 0) {
            if (anchorView != null && anchorView.isAttachedToWindow()) {
                int[] rootLoc = new int[2];
                int[] anchorLoc = new int[2];
                rootContainer.getLocationInWindow(rootLoc);
                anchorView.getLocationInWindow(anchorLoc);
                pendingRevealX = (anchorLoc[0] - rootLoc[0]) + anchorView.getWidth() * 0.5f;
                pendingRevealY = (anchorLoc[1] - rootLoc[1]) + anchorView.getHeight() * 0.5f;
                pendingRevealStartRadius = Math.min(anchorView.getWidth(), anchorView.getHeight()) * 0.38f;
            } else {
                pendingRevealX = rootContainer.getWidth() * 0.5f;
                pendingRevealY = rootContainer.getHeight() * 0.5f;
                pendingRevealStartRadius = 0f;
            }
        }

        container.getSettingsRepository().setThemeMode(mode);

        int desiredMode = toDelegateNightMode(mode);
        if (AppCompatDelegate.getDefaultNightMode() == desiredMode) {
            return;
        }

        didTriggerThemeReveal = false;
        capturePreThemeSnapshot();
        AppCompatDelegate.setDefaultNightMode(desiredMode);

        if (!didTriggerThemeReveal) {
            cancelActiveThemeTransition();
        }
    }

    @Nullable
    private Bitmap obtainPoolBitmap(int slot, int w, int h) {
        Bitmap existing = snapshotPool[slot];
        if (existing != null && !existing.isRecycled()
                && existing.getWidth() == w && existing.getHeight() == h) {
            return existing;
        }
        if (existing != null && !existing.isRecycled()) {
            existing.recycle();
        }
        try {
            Bitmap created = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            snapshotPool[slot] = created;
            return created;
        } catch (OutOfMemoryError ignored) {
            snapshotPool[slot] = null;
            return null;
        }
    }

    private void recycleSnapshotPool() {
        for (int i = 0; i < snapshotPool.length; i++) {
            Bitmap b = snapshotPool[i];
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
            snapshotPool[i] = null;
        }
    }

    private void capturePreThemeSnapshot() {
        if (rootContainer == null || appContentFrame == null) return;
        int w = rootContainer.getWidth();
        int h = rootContainer.getHeight();
        if (w <= 0 || h <= 0) return;

        if (activeThemeAnimator != null) {
            activeThemeAnimator.cancel();
            activeThemeAnimator = null;
        }
        if (themeRippleOverlay != null) {
            themeRippleOverlay.setVisibility(View.GONE);
        }

        int nextSlot = 1 - activePoolSlot;
        Bitmap snapshot = obtainPoolBitmap(nextSlot, w, h);
        if (snapshot == null) {
            hasArmedThemeSnapshot = false;
            return;
        }

        snapshotCanvas.setBitmap(snapshot);
        rootContainer.draw(snapshotCanvas);
        snapshotCanvas.setBitmap(null);

        activePoolSlot = nextSlot;
        themeTransitionBackdrop.setImageBitmap(snapshot);
        themeTransitionBackdrop.setVisibility(View.VISIBLE);
        hasArmedThemeSnapshot = true;
    }

    private void startCircularThemeReveal(boolean immediateSyncReady) {
        hasArmedThemeSnapshot = false;
        if (appContentFrame == null || themeTransitionBackdrop == null) return;

        final float cx = pendingRevealX;
        final float cy = pendingRevealY;
        final float startRadius = Math.max(0f, pendingRevealStartRadius);

        if (appContentFrame.isAttachedToWindow()
                && appContentFrame.getWidth() > 0
                && appContentFrame.getHeight() > 0) {
            launchRevealAnimatorNow(cx, cy, startRadius);
        } else if (!immediateSyncReady) {
            appContentFrame.setVisibility(View.INVISIBLE);
            OneShotPreDrawListener.add(appContentFrame, () -> {
                if (!isFinishing() && !isDestroyed() && appContentFrame != null) {
                    launchRevealAnimatorNow(cx, cy, startRadius);
                }
            });
            appContentFrame.invalidate();
        }
    }

    private void launchRevealAnimatorNow(float cx, float cy, float startRadius) {
        if (appContentFrame == null || themeTransitionBackdrop == null) return;
        int w = appContentFrame.getWidth();
        int h = appContentFrame.getHeight();
        if (w <= 0 || h <= 0) {
            appContentFrame.setVisibility(View.VISIBLE);
            cancelActiveThemeTransition();
            return;
        }

        float clampedX = Math.max(0f, Math.min(w, cx));
        float clampedY = Math.max(0f, Math.min(h, cy));
        float maxDx = Math.max(clampedX, w - clampedX);
        float maxDy = Math.max(clampedY, h - clampedY);
        float endRadius = (float) Math.hypot(maxDx, maxDy);

        appContentFrame.setVisibility(View.VISIBLE);

        Animator reveal = ViewAnimationUtils.createCircularReveal(
                appContentFrame,
                Math.round(clampedX),
                Math.round(clampedY),
                startRadius,
                endRadius
        );

        PathInterpolator interpolator = new PathInterpolator(0.25f, 0.46f, 0.45f, 0.94f);
        reveal.setDuration(THEME_RIPPLE_DURATION_MS);
        reveal.setInterpolator(interpolator);

        ValueAnimator waveRingAnimator = ValueAnimator.ofFloat(0f, 1f);
        waveRingAnimator.setDuration(THEME_RIPPLE_DURATION_MS);
        waveRingAnimator.setInterpolator(interpolator);
        if (themeRippleOverlay != null) {
            themeRippleOverlay.setVisibility(View.VISIBLE);
            themeRippleOverlay.updateWave(clampedX, clampedY, startRadius, 0f);
            waveRingAnimator.addUpdateListener(anim -> {
                float fraction = (float) anim.getAnimatedValue();
                float radius = startRadius + (endRadius - startRadius) * fraction;
                themeRippleOverlay.updateWave(clampedX, clampedY, radius, fraction);
            });
        }

        AnimatorSet set = new AnimatorSet();
        set.playTogether(reveal, waveRingAnimator);
        activeThemeAnimator = set;
        set.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!cancelled && activeThemeAnimator == set) {
                    activeThemeAnimator = null;
                    clearSnapshotBackdrop();
                }
            }
        });
        set.start();
    }

    private void cancelActiveThemeTransition() {
        hasArmedThemeSnapshot = false;
        if (activeThemeAnimator != null) {
            activeThemeAnimator.cancel();
            activeThemeAnimator = null;
        }
        if (appContentFrame != null) {
            appContentFrame.setVisibility(View.VISIBLE);
        }
        clearSnapshotBackdrop();
    }

    private void clearSnapshotBackdrop() {
        if (themeRippleOverlay != null) {
            themeRippleOverlay.setVisibility(View.GONE);
            themeRippleOverlay.resetDefaultThemeWaveStyle();
        }
        if (themeTransitionBackdrop != null) {
            themeTransitionBackdrop.setImageDrawable(null);
            themeTransitionBackdrop.setVisibility(View.GONE);
        }
    }

    @Override
    public void onOnboardingCompleted() {
        isUnlocked = true;
        isDecoySession = false;
        container.getVaultRepository().setDecoyMode(false);
        replaceRoot(new VaultFragment());
        processPendingSharedUris();
    }

    @Override
    public void onUnlocked() {
        onUnlocked(null);
    }

    @Override
    public void onUnlocked(@Nullable View rippleOrigin) {
        transitionUnlockWithRipple(false, rippleOrigin);
    }

    @Override
    public void onDecoyUnlocked() {
        onDecoyUnlocked(null);
    }

    @Override
    public void onDecoyUnlocked(@Nullable View rippleOrigin) {
        transitionUnlockWithRipple(true, rippleOrigin);
    }

    private void transitionUnlockWithRipple(boolean decoyMode, @Nullable View rippleOrigin) {
        float cx = -1f;
        float cy = -1f;
        float startRadius = 0f;
        boolean canRipple = rootContainer != null
                && appContentFrame != null
                && rootContainer.getWidth() > 0
                && rootContainer.getHeight() > 0;

        if (canRipple) {
            if (rippleOrigin != null && rippleOrigin.isAttachedToWindow()) {
                int[] rootLoc = new int[2];
                int[] originLoc = new int[2];
                rootContainer.getLocationInWindow(rootLoc);
                rippleOrigin.getLocationInWindow(originLoc);
                cx = (originLoc[0] - rootLoc[0]) + rippleOrigin.getWidth() * 0.5f;
                cy = (originLoc[1] - rootLoc[1]) + rippleOrigin.getHeight() * 0.5f;
                startRadius = Math.min(rippleOrigin.getWidth(), rippleOrigin.getHeight()) * 0.45f;
            } else {
                cx = rootContainer.getWidth() * 0.5f;
                cy = rootContainer.getHeight() * 0.28f;
                startRadius = 0f;
            }
            capturePreThemeSnapshot();
        }

        isUnlocked = true;
        isDecoySession = decoyMode;
        container.getVaultRepository().setDecoyMode(decoyMode);

        FragmentManager fm = getSupportFragmentManager();
        fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        VaultFragment vaultFragment = new VaultFragment();

        if (canRipple && hasArmedThemeSnapshot) {
            hasArmedThemeSnapshot = false;
            fm.beginTransaction()
                    .replace(R.id.fragmentContainer, vaultFragment)
                    .commitNowAllowingStateLoss();

            ViewCompat.requestApplyInsets(appContentFrame);
            int w = appContentFrame.getWidth();
            int h = appContentFrame.getHeight();
            if (w > 0 && h > 0) {
                appContentFrame.measure(
                        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                );
                appContentFrame.layout(0, 0, w, h);
            }
            launchUnlockRippleAnimator(cx, cy, startRadius);
        } else {
            replaceRoot(vaultFragment);
        }

        if (!decoyMode) {
            processPendingSharedUris();
        }
    }

    private void launchUnlockRippleAnimator(float cx, float cy, float startRadius) {
        if (appContentFrame == null || themeTransitionBackdrop == null) return;
        int w = appContentFrame.getWidth();
        int h = appContentFrame.getHeight();
        if (w <= 0 || h <= 0) {
            appContentFrame.setVisibility(View.VISIBLE);
            cancelActiveThemeTransition();
            return;
        }

        float clampedX = Math.max(0f, Math.min(w, cx));
        float clampedY = Math.max(0f, Math.min(h, cy));
        float maxDx = Math.max(clampedX, w - clampedX);
        float maxDy = Math.max(clampedY, h - clampedY);
        float endRadius = (float) Math.hypot(maxDx, maxDy);

        appContentFrame.setVisibility(View.VISIBLE);

        Animator reveal = ViewAnimationUtils.createCircularReveal(
                appContentFrame,
                Math.round(clampedX),
                Math.round(clampedY),
                Math.max(0f, startRadius),
                endRadius
        );

        PathInterpolator interpolator = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        reveal.setDuration(UNLOCK_RIPPLE_DURATION_MS);
        reveal.setInterpolator(interpolator);

        ValueAnimator waveRingAnimator = ValueAnimator.ofFloat(0f, 1f);
        waveRingAnimator.setDuration(UNLOCK_RIPPLE_DURATION_MS);
        waveRingAnimator.setInterpolator(interpolator);
        if (themeRippleOverlay != null) {
            int glowColor = ContextCompat.getColor(this, R.color.vaultix_unlock_ripple_glow);
            int rimColor = ContextCompat.getColor(this, R.color.vaultix_unlock_ripple_rim);
            themeRippleOverlay.setWaveStyle(glowColor, rimColor, 24f, 2.2f, 92f, 220f);
            themeRippleOverlay.setVisibility(View.VISIBLE);
            themeRippleOverlay.updateWave(clampedX, clampedY, startRadius, 0f);
            waveRingAnimator.addUpdateListener(anim -> {
                float fraction = (float) anim.getAnimatedValue();
                float radius = startRadius + (endRadius - startRadius) * fraction;
                themeRippleOverlay.updateWave(clampedX, clampedY, radius, fraction);
            });
        }

        AnimatorSet set = new AnimatorSet();
        set.playTogether(reveal, waveRingAnimator);
        activeThemeAnimator = set;
        set.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!cancelled && activeThemeAnimator == set) {
                    activeThemeAnimator = null;
                    clearSnapshotBackdrop();
                }
            }
        });
        set.start();
    }

    @Override
    public void openMediaPicker() {
        setThemePopoverOpen(false, false);
        pushFragment(new MediaPickerFragment());
    }

    @Override
    public void openViewer(String startItemId, MediaFilter filter) {
        setThemePopoverOpen(false, false);
        pushFragment(ViewerFragment.newInstance(startItemId, filter));
    }

    @Override
    public void openSettings() {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        if (current instanceof SettingsFragment) return;
        setThemePopoverOpen(false, false);
        pushFragment(new SettingsFragment());
    }

    @Override
    public void openChangePin() {
        if (isDecoySession) return;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        if (current instanceof ChangePinFragment) return;
        setThemePopoverOpen(false, false);
        pushFragment(new ChangePinFragment());
    }

    @Override
    public void openUnlockCaptures() {
        if (isDecoySession) return;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        if (current instanceof UnlockCapturesFragment) return;
        setThemePopoverOpen(false, false);
        pushFragment(new UnlockCapturesFragment());
    }

    @Override
    public void navigateBack() {
        FragmentManager fm = getSupportFragmentManager();
        if (!fm.isStateSaved()) {
            fm.popBackStack();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void replaceRoot(Fragment fragment) {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;
        fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        fm.beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }

    private void pushFragment(Fragment fragment) {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;
        fm.beginTransaction()
                .setReorderingAllowed(true)
                .setCustomAnimations(
                        R.anim.slide_in_right,
                        R.anim.slide_out_left,
                        R.anim.slide_in_left,
                        R.anim.slide_out_right
                )
                .replace(R.id.fragmentContainer, fragment)
                .addToBackStack(null)
                .commit();
    }
}
