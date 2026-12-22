package com.example.ui.share;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.example.MainActivity;
import com.example.R;
import com.example.VaultixApp;
import com.example.data.media.DeviceMediaSource;
import com.example.data.media.MediaDeleter;
import com.example.data.prefs.AppSettings;
import com.example.data.repository.VaultRepository;
import com.example.di.AppContainer;
import com.example.domain.model.DeviceMediaItem;
import com.example.domain.model.ThemeMode;
import com.example.ui.views.GlassBounceHelper;
import com.example.util.HapticHelper;
import com.example.util.PermissionHelper;
import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated Liquid Glass Share Target Activity ("Hide") invoked when sharing photos or videos
 * from any Gallery, Photos, or Files app. Copies shared media into Vaultix's private storage,
 * resolves canonical MediaStore URIs, and deletes the original device file(s).
 */
public class HideShareActivity extends AppCompatActivity {

    private AppContainer container;

    private LinearLayout shareGlassCard;
    private ImageView ivShareEmblem;
    private TextView tvShareTitle;
    private TextView tvShareSubtitle;
    private ProgressBar shareProgressBar;
    private LinearLayout shareActionRow;
    private TextView btnSharePrimary;

    private final List<DeviceMediaItem> importedItemsToClear = new ArrayList<>();
    private final List<Uri> activeDeleteFailedAccumulator = new ArrayList<>();
    @Nullable
    private MediaDeleter.DeleteStep activeDeleteStep = null;

    private int totalImportedCount = 0;
    private boolean didRequestMediaPermission = false;
    private boolean isOperationRunning = true;

    private final ActivityResultLauncher<String[]> mediaPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (isFinishing() || isDestroyed()) return;
                resolveAndDeleteOriginals(false);
            });

    private final ActivityResultLauncher<IntentSenderRequest> deleteConsentLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (isFinishing() || isDestroyed()) return;
                MediaDeleter.DeleteStep step = activeDeleteStep;
                activeDeleteStep = null;
                if (step == null) return;

                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (step.isApi29SingleRetry && !step.activeBatch.isEmpty()) {
                        Uri singleUri = step.activeBatch.get(0);
                        container.getIoExecutor().execute(() -> {
                            boolean deleted = container.getMediaDeleter().deleteSingleDirect(singleUri);
                            if (!deleted) {
                                synchronized (activeDeleteFailedAccumulator) {
                                    activeDeleteFailedAccumulator.add(singleUri);
                                }
                            }
                            continueDeleteQueue(step.remainingUris, false);
                        });
                    } else {
                        continueDeleteQueue(step.remainingUris, false);
                    }
                } else {
                    synchronized (activeDeleteFailedAccumulator) {
                        activeDeleteFailedAccumulator.addAll(step.activeBatch);
                        activeDeleteFailedAccumulator.addAll(step.remainingUris);
                    }
                    onDeletionFinished();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        container = ((VaultixApp) getApplication()).getContainer();
        AppSettings settings = container.getSettingsRepository().readSnapshot();
        applySavedNightMode(settings.themeMode);

        super.onCreate(savedInstanceState);

        // If Vaultix onboarding / Pattern has not been set up yet, route to MainActivity first
        // so the user creates their pattern, after which MainActivity imports & deletes the share.
        if (!settings.onboardingCompleted || !container.getPinRepository().hasPattern()) {
            forwardToMainActivityOnboarding();
            return;
        }

        EdgeToEdge.enable(this);
        if (settings.flagSecureEnabled) {
            getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
            );
        }
        setContentView(R.layout.activity_hide_share);
        updateSystemBars();

        bindViews();
        animateCardEntrance();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!isOperationRunning) {
                    finishSmoothly();
                }
            }
        });

        beginHideWorkflow();
    }

    private void bindViews() {
        shareGlassCard = findViewById(R.id.shareGlassCard);
        ivShareEmblem = findViewById(R.id.ivShareEmblem);
        tvShareTitle = findViewById(R.id.tvShareTitle);
        tvShareSubtitle = findViewById(R.id.tvShareSubtitle);
        shareProgressBar = findViewById(R.id.shareProgressBar);
        shareActionRow = findViewById(R.id.shareActionRow);
        TextView btnShareSecondary = findViewById(R.id.btnShareSecondary);
        btnSharePrimary = findViewById(R.id.btnSharePrimary);

        int maxWidthPx = Math.round(380 * getResources().getDisplayMetrics().density);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int marginPx = Math.round(48 * getResources().getDisplayMetrics().density);
        int targetWidth = Math.min(maxWidthPx, Math.max(0, screenWidth - marginPx));
        if (targetWidth > 0) {
            ViewGroup.LayoutParams lp = shareGlassCard.getLayoutParams();
            lp.width = targetWidth;
            shareGlassCard.setLayoutParams(lp);
        }

        GlassBounceHelper.attachAllButtons(btnShareSecondary, btnSharePrimary);

        btnShareSecondary.setOnClickListener(v -> {
            HapticHelper.tick(v);
            finishSmoothly();
        });

        btnSharePrimary.setOnClickListener(v -> {
            HapticHelper.tick(v);
            isOperationRunning = true;
            shareActionRow.setVisibility(View.GONE);
            shareProgressBar.setVisibility(View.VISIBLE);
            shareProgressBar.setIndeterminate(true);
            tvShareTitle.setText(R.string.share_deleting_title);
            tvShareSubtitle.setText(R.string.share_deleting_subtitle);
            didRequestMediaPermission = false;
            resolveAndDeleteOriginals(true);
        });
    }

    private void animateCardEntrance() {
        shareGlassCard.setAlpha(0f);
        shareGlassCard.setScaleX(0.91f);
        shareGlassCard.setScaleY(0.91f);
        shareGlassCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(new OvershootInterpolator(0.75f))
                .start();
    }

    private void beginHideWorkflow() {
        final List<Uri> sharedUris = DeviceMediaSource.extractSharedUris(getIntent());
        if (sharedUris.isEmpty()) {
            Toast.makeText(this, R.string.share_unsupported_media, Toast.LENGTH_SHORT).show();
            finishSmoothly();
            return;
        }

        tvShareTitle.setText(R.string.share_hiding_title);
        tvShareSubtitle.setText(getString(R.string.share_hiding_progress, 0, sharedUris.size()));
        shareProgressBar.setIndeterminate(true);

        container.getIoExecutor().execute(() -> {
            List<DeviceMediaItem> items =
                    container.getDeviceMediaSource().mapImportUris(sharedUris, true);
            if (isFinishing() || isDestroyed()) return;

            if (items.isEmpty()) {
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.share_unsupported_media, Toast.LENGTH_SHORT).show();
                    finishSmoothly();
                });
                return;
            }

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                shareProgressBar.setIndeterminate(false);
                shareProgressBar.setProgress(0);
                tvShareSubtitle.setText(getString(R.string.share_hiding_progress, 0, items.size()));
            });

            container.getVaultRepository().importSharedItemsAsync(items, new VaultRepository.ShareImportCallback() {
                @Override
                public void onProgress(int processedCount, int totalCount, int importedCount) {
                    if (isFinishing() || isDestroyed()) return;
                    int pct = totalCount > 0 ? Math.round((processedCount * 100f) / totalCount) : 0;
                    shareProgressBar.setProgress(pct);
                    tvShareSubtitle.setText(
                            getString(R.string.share_hiding_progress, processedCount, totalCount)
                    );
                }

                @Override
                public void onComplete(List<DeviceMediaItem> importedItems, int totalRequested) {
                    if (isFinishing() || isDestroyed()) return;
                    if (importedItems.isEmpty()) {
                        Toast.makeText(
                                HideShareActivity.this,
                                R.string.share_unsupported_media,
                                Toast.LENGTH_SHORT
                        ).show();
                        finishSmoothly();
                        return;
                    }
                    totalImportedCount = importedItems.size();
                    importedItemsToClear.clear();
                    importedItemsToClear.addAll(importedItems);
                    resolveAndDeleteOriginals(true);
                }
            });
        });
    }

    private void resolveAndDeleteOriginals(boolean allowPermissionPrompt) {
        synchronized (activeDeleteFailedAccumulator) {
            activeDeleteFailedAccumulator.clear();
        }
        container.getIoExecutor().execute(() -> {
            List<Uri> resolvedUris = new ArrayList<>();
            boolean hasUnresolvedThirdPartyUri = false;

            for (DeviceMediaItem item : importedItemsToClear) {
                Uri resolved = container.getDeviceMediaSource().resolveDeletableMediaStoreUri(this, item);
                if (resolved != null) {
                    resolvedUris.add(resolved);
                } else {
                    hasUnresolvedThirdPartyUri = true;
                    resolvedUris.add(item.contentUri);
                }
            }

            boolean needsLegacyStoragePerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.R;
            boolean hasFullMediaPerm = PermissionHelper.getMediaAccessLevel(this)
                    == PermissionHelper.MediaAccessLevel.FULL;

            if ((hasUnresolvedThirdPartyUri || needsLegacyStoragePerm)
                    && !hasFullMediaPerm
                    && allowPermissionPrompt
                    && !didRequestMediaPermission) {
                didRequestMediaPermission = true;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    tvShareTitle.setText(R.string.share_deleting_title);
                    tvShareSubtitle.setText(R.string.share_permission_subtitle);
                    shareProgressBar.setIndeterminate(true);
                    mediaPermissionLauncher.launch(PermissionHelper.requiredMediaPermissions());
                });
                return;
            }

            continueDeleteQueue(resolvedUris, allowPermissionPrompt);
        });
    }

    private void continueDeleteQueue(List<Uri> remaining, boolean allowPermissionFallback) {
        if (remaining == null || remaining.isEmpty()) {
            runOnUiThread(this::onDeletionFinished);
            return;
        }

        container.getIoExecutor().execute(() -> {
            MediaDeleter.DeleteStep step = container.getMediaDeleter().prepareNextDeleteStep(remaining);

            if (step.permissionDeniedOnMediaStore
                    && allowPermissionFallback
                    && !didRequestMediaPermission
                    && PermissionHelper.getMediaAccessLevel(this)
                            != PermissionHelper.MediaAccessLevel.FULL) {
                didRequestMediaPermission = true;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    tvShareTitle.setText(R.string.share_deleting_title);
                    tvShareSubtitle.setText(R.string.share_permission_subtitle);
                    shareProgressBar.setIndeterminate(true);
                    mediaPermissionLauncher.launch(PermissionHelper.requiredMediaPermissions());
                });
                return;
            }

            if (!step.failedUris.isEmpty()) {
                synchronized (activeDeleteFailedAccumulator) {
                    activeDeleteFailedAccumulator.addAll(step.failedUris);
                }
            }

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (step.requiresUserConsent && step.intentSenderRequest != null) {
                    activeDeleteStep = step;
                    tvShareTitle.setText(R.string.share_deleting_title);
                    tvShareSubtitle.setText(R.string.share_deleting_subtitle);
                    shareProgressBar.setIndeterminate(true);
                    try {
                        deleteConsentLauncher.launch(step.intentSenderRequest);
                    } catch (Exception e) {
                        synchronized (activeDeleteFailedAccumulator) {
                            activeDeleteFailedAccumulator.addAll(step.activeBatch);
                            activeDeleteFailedAccumulator.addAll(step.remainingUris);
                        }
                        onDeletionFinished();
                    }
                } else {
                    onDeletionFinished();
                }
            });
        });
    }

    private void onDeletionFinished() {
        if (isFinishing() || isDestroyed()) return;
        boolean allDeleted;
        synchronized (activeDeleteFailedAccumulator) {
            allDeleted = activeDeleteFailedAccumulator.isEmpty();
        }

        if (allDeleted) {
            isOperationRunning = false;
            HapticHelper.bubblePop(shareGlassCard);
            String msg = totalImportedCount == 1
                    ? getString(R.string.share_hidden_toast_single)
                    : getString(R.string.share_hidden_toast_plural, totalImportedCount);
            Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
            finishSmoothly();
        } else {
            isOperationRunning = false;
            ivShareEmblem.setImageResource(R.drawable.ic_check_circle);
            tvShareTitle.setText(R.string.share_saved_original_kept_title);
            tvShareSubtitle.setText(R.string.share_saved_original_kept_body);
            shareProgressBar.setVisibility(View.GONE);
            shareActionRow.setVisibility(View.VISIBLE);
        }
    }

    private void forwardToMainActivityOnboarding() {
        Intent incoming = getIntent();
        Intent forward = new Intent(this, MainActivity.class);
        if (incoming != null) {
            forward.setAction(incoming.getAction());
            forward.setType(incoming.getType());
            if (incoming.getExtras() != null) {
                forward.putExtras(incoming.getExtras());
            }
            if (incoming.getClipData() != null) {
                forward.setClipData(incoming.getClipData());
            }
            forward.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        forward.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(forward);
        finishWithoutAnimation();
    }

    private void finishSmoothly() {
        if (shareGlassCard != null) {
            shareGlassCard.animate()
                    .alpha(0f)
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .setDuration(120L)
                    .withEndAction(this::finishWithFadeOut)
                    .start();
        } else {
            finishWithFadeOut();
        }
    }

    @SuppressWarnings("deprecation")
    private void finishWithoutAnimation() {
        finish();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        } else {
            overridePendingTransition(0, 0);
        }
    }

    @SuppressWarnings("deprecation")
    private void finishWithFadeOut() {
        finish();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out);
        } else {
            overridePendingTransition(0, android.R.anim.fade_out);
        }
    }

    private void applySavedNightMode(ThemeMode mode) {
        int desired;
        if (mode == ThemeMode.LIGHT) {
            desired = AppCompatDelegate.MODE_NIGHT_NO;
        } else if (mode == ThemeMode.DARK) {
            desired = AppCompatDelegate.MODE_NIGHT_YES;
        } else {
            desired = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        if (AppCompatDelegate.getDefaultNightMode() != desired) {
            AppCompatDelegate.setDefaultNightMode(desired);
        }
    }

    private void updateSystemBars() {
        boolean isNight = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);
    }
}
