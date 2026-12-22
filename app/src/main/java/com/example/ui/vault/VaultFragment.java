package com.example.ui.vault;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import com.example.R;
import com.example.VaultixApp;
import com.example.data.media.MediaDeleter;
import com.example.databinding.FragmentVaultBinding;
import com.example.di.AppContainer;
import com.example.domain.model.ImportState;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.VaultMediaItem;
import com.example.ui.navigation.InPlaceThemeRefreshable;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassDialogHelper;
import com.example.ui.views.GlassStyleHelper;
import com.example.util.HapticHelper;
import com.example.util.SfxManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Main Vault screen featuring:
 * - Adaptive 3–5 column media grid floating over Vaultix's glass backdrop
 * - Flexible spring-animated filter chips & multi-select contextual glass bar
 * - Sub-millisecond glitch-free in-place theme refresh via {@link InPlaceThemeRefreshable}
 */
public class VaultFragment extends Fragment implements InPlaceThemeRefreshable {

    private FragmentVaultBinding binding;
    private AppContainer container;
    private VaultViewModel viewModel;
    private VaultGridAdapter adapter;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Uri> activeDeleteFailedAccumulator = new ArrayList<>();
    private MediaDeleter.DeleteStep activeDeleteStep = null;

    private final ActivityResultLauncher<IntentSenderRequest> deleteConsentLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                MediaDeleter.DeleteStep step = activeDeleteStep;
                activeDeleteStep = null;
                if (step == null) return;

                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (step.isApi29SingleRetry && !step.activeBatch.isEmpty()) {
                        Uri singleUri = step.activeBatch.get(0);
                        container.getIoExecutor().execute(() -> {
                            boolean deleted = container.getMediaDeleter().deleteSingleDirect(singleUri);
                            if (!deleted) {
                                activeDeleteFailedAccumulator.add(singleUri);
                            }
                            continueDeleteQueue(step.remainingUris);
                        });
                    } else {
                        continueDeleteQueue(step.remainingUris);
                    }
                } else {
                    activeDeleteFailedAccumulator.addAll(step.activeBatch);
                    activeDeleteFailedAccumulator.addAll(step.remainingUris);
                    container.getVaultRepository().recordOriginalsLeftBehind(
                            new ArrayList<>(activeDeleteFailedAccumulator)
                    );
                    activeDeleteFailedAccumulator.clear();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentVaultBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();
        viewModel = new ViewModelProvider(
                this,
                new VaultViewModel.Factory(container.getVaultRepository())
        ).get(VaultViewModel.class);

        setupEdgeToEdgeInsets();
        setupRecyclerView();
        setupFlexiblePhysics();
        setupClickListeners();
        setupBackHandling();
        observeViewModel();
    }

    private void setupEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.vaultRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.normalTopBar.setPadding(
                    binding.normalTopBar.getPaddingLeft(),
                    bars.top + dp(8),
                    binding.normalTopBar.getPaddingRight(),
                    dp(8)
            );
            binding.selectionTopBar.setPadding(
                    binding.selectionTopBar.getPaddingLeft(),
                    bars.top + dp(8),
                    binding.selectionTopBar.getPaddingRight(),
                    dp(8)
            );
            binding.vaultRecyclerView.setPadding(
                    dp(4),
                    0,
                    dp(4),
                    bars.bottom + dp(108)
            );
            ViewGroup.MarginLayoutParams sheetLp =
                    (ViewGroup.MarginLayoutParams) binding.importProgressSheet.getLayoutParams();
            sheetLp.bottomMargin = bars.bottom + dp(16);
            binding.importProgressSheet.setLayoutParams(sheetLp);
            return insets;
        });
    }

    private void setupRecyclerView() {
        int spanCount = computeAdaptiveSpanCount();
        binding.vaultRecyclerView.setLayoutManager(new GridLayoutManager(requireContext(), spanCount));
        binding.vaultRecyclerView.setHasFixedSize(true);

        adapter = new VaultGridAdapter(container.getThumbnailLoader(), new VaultGridAdapter.Listener() {
            @Override
            public void onItemClick(VaultMediaItem item) {
                if (viewModel.isInSelectionMode()) {
                    HapticHelper.tick(binding.vaultRecyclerView);
                    viewModel.toggleSelection(item.id);
                } else if (getActivity() instanceof VaultNavigator) {
                    HapticHelper.tick(binding.vaultRecyclerView);
                    ((VaultNavigator) getActivity()).openViewer(item.id, viewModel.getCurrentFilter());
                }
            }

            @Override
            public void onItemLongClick(VaultMediaItem item) {
                HapticHelper.heavyClick(binding.vaultRecyclerView);
                viewModel.toggleSelection(item.id);
            }
        });
        binding.vaultRecyclerView.setAdapter(adapter);
    }

    private void setupFlexiblePhysics() {
        GlassBounceHelper.attachAllButtons(
                binding.chipAll,
                binding.chipPhotos,
                binding.chipVideos,
                binding.btnRetryDelete
        );
        GlassBounceHelper.attachAllIcons(
                binding.btnClearSelection,
                binding.btnDismissUnseenBanner
        );
        GlassBounceHelper.attachAllBubbleIcons(
                binding.btnSelectAll,
                binding.btnRestoreSelected,
                binding.btnDeleteSelected
        );
        GlassBounceHelper.attachCard(binding.unseenCapturesBanner);
    }

    private void setupClickListeners() {
        binding.chipAll.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.setFilter(MediaFilter.ALL);
        });
        binding.chipPhotos.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.setFilter(MediaFilter.PHOTOS);
        });
        binding.chipVideos.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.setFilter(MediaFilter.VIDEOS);
        });

        binding.btnClearSelection.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.clearSelection();
        });
        binding.btnSelectAll.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            List<VaultMediaItem> visible = viewModel.observeMediaItems().getValue();
            boolean willDeselectAll = visible != null
                    && !visible.isEmpty()
                    && viewModel.getSelectedIdsSnapshot().size() == visible.size();
            if (willDeselectAll) {
                mainHandler.postDelayed(() -> {
                    if (isAdded()) {
                        viewModel.selectAllVisible();
                    }
                }, 115L);
            } else {
                viewModel.selectAllVisible();
            }
        });

        binding.btnRestoreSelected.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            List<String> ids = new ArrayList<>(viewModel.getSelectedIdsSnapshot());
            if (ids.isEmpty()) return;
            mainHandler.postDelayed(() -> {
                if (!isAdded()) return;
                viewModel.clearSelection();
                container.getVaultRepository().restoreVaultItemsAsync(ids, count -> {
                    if (!isAdded()) return;
                    if (count > 0) {
                        Toast.makeText(requireContext(), R.string.vault_restore_success, Toast.LENGTH_SHORT).show();
                    }
                });
            }, 115L);
        });

        binding.btnDeleteSelected.setOnClickListener(v -> {
            HapticHelper.bubblePop(v);
            List<String> ids = new ArrayList<>(viewModel.getSelectedIdsSnapshot());
            if (ids.isEmpty()) return;
            GlassDialogHelper.showConfirmDialog(
                    requireContext(),
                    getString(R.string.vault_delete_confirm_title),
                    getString(R.string.vault_delete_confirm_message),
                    getString(R.string.action_delete),
                    true,
                    () -> {
                        SfxManager.playDelete(requireContext());
                        viewModel.clearSelection();
                        container.getVaultRepository().deleteVaultItemsAsync(ids, null);
                    }
            );
        });

        binding.unseenCapturesBanner.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.dismissUnseenBanner();
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).openUnlockCaptures();
            }
        });

        binding.btnDismissUnseenBanner.setOnClickListener(v -> {
            HapticHelper.tick(v);
            viewModel.dismissUnseenBanner();
        });

        binding.btnRetryDelete.setOnClickListener(v -> {
            HapticHelper.tick(v);
            container.getVaultRepository().retryDeleteOriginals();
        });
    }

    private void setupBackHandling() {
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (viewModel.isInSelectionMode()) {
                            viewModel.clearSelection();
                        } else {
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher().onBackPressed();
                        }
                    }
                }
        );
    }

    private void observeViewModel() {
        viewModel.observeFilter().observe(
                getViewLifecycleOwner(),
                active -> renderFilterChips(active, requireContext())
        );

        viewModel.observeMediaItems().observe(getViewLifecycleOwner(), items -> {
            List<VaultMediaItem> safeList = items != null ? items : new ArrayList<>();
            adapter.submitList(safeList);
            binding.emptyStateView.setVisibility(safeList.isEmpty() ? View.VISIBLE : View.GONE);
            if (safeList.isEmpty()) {
                MediaFilter filter = viewModel.getCurrentFilter();
                int emptyStringRes = R.string.vault_empty_title_all;
                if (filter == MediaFilter.PHOTOS) emptyStringRes = R.string.vault_empty_title_photos;
                else if (filter == MediaFilter.VIDEOS) emptyStringRes = R.string.vault_empty_title_videos;
                binding.tvEmptyTitle.setText(emptyStringRes);
            }
        });

        viewModel.observeSelectedIds().observe(getViewLifecycleOwner(), this::renderSelectionState);

        viewModel.observeUnseenCaptureCount().observe(getViewLifecycleOwner(), count -> renderUnseenBanner());
        viewModel.observeUnseenBannerDismissed().observe(getViewLifecycleOwner(), dismissed -> renderUnseenBanner());

        viewModel.observeImportState().observe(getViewLifecycleOwner(), this::renderImportState);
    }

    private void updateImportBlur() {
        if (binding == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        ImportState importState = viewModel.observeImportState().getValue();
        boolean importing = importState != null && importState.isImporting;
        binding.vaultContentLayer.setRenderEffect(
                importing ? RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP) : null
        );
    }

    private void renderFilterChips(MediaFilter active, @NonNull Context themeCtx) {
        if (binding == null) return;
        styleChip(binding.chipAll, active == MediaFilter.ALL, themeCtx);
        styleChip(binding.chipPhotos, active == MediaFilter.PHOTOS, themeCtx);
        styleChip(binding.chipVideos, active == MediaFilter.VIDEOS, themeCtx);
    }

    private void styleChip(TextView chip, boolean selected, @NonNull Context themeCtx) {
        GlassStyleHelper.setFreshBackground(
                chip,
                themeCtx,
                selected ? R.drawable.bg_glass_chip_selected : R.drawable.bg_glass_chip_unselected
        );
        chip.setTextColor(ContextCompat.getColor(
                themeCtx,
                selected ? R.color.vaultix_text_on_accent : R.color.vaultix_text_primary
        ));
    }

    private void renderSelectionState(Set<String> selectedIds) {
        adapter.updateSelectedIds(selectedIds);
        boolean selecting = selectedIds != null && !selectedIds.isEmpty();
        binding.normalTopBar.setVisibility(selecting ? View.GONE : View.VISIBLE);
        binding.selectionTopBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (getActivity() instanceof VaultNavigator) {
            ((VaultNavigator) getActivity()).setDockSuppressed(selecting);
        }
        if (selecting) {
            binding.selectedCountText.setText(
                    getString(R.string.vault_selected_count, selectedIds.size())
            );
        }
    }

    private void renderUnseenBanner() {
        Integer unseen = viewModel.observeUnseenCaptureCount().getValue();
        Boolean dismissed = viewModel.observeUnseenBannerDismissed().getValue();
        int count = unseen != null ? unseen : 0;
        boolean show = count > 0 && !Boolean.TRUE.equals(dismissed);
        binding.unseenCapturesBanner.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            String label = count == 1
                    ? getString(R.string.vault_unseen_captures_single)
                    : getString(R.string.vault_unseen_captures_plural, count);
            binding.unseenCapturesText.setText(label);
        }
    }

    private void renderImportState(ImportState state) {
        if (state == null) return;

        if (state.isImporting) {
            binding.importProgressOverlay.setVisibility(View.VISIBLE);
            binding.importProgressBar.setProgress(state.getProgressPercent());
            binding.importProgressLabel.setText(getString(
                    R.string.vault_importing_progress,
                    state.processedCount,
                    state.totalCount,
                    state.getProgressPercent()
            ));
        } else {
            binding.importProgressOverlay.setVisibility(View.GONE);
        }
        updateImportBlur();

        if (!state.isImporting && !state.pendingDeleteUris.isEmpty() && activeDeleteStep == null) {
            List<Uri> urisToDelete = new ArrayList<>(state.pendingDeleteUris);
            container.getVaultRepository().consumePendingDeleteUris();
            activeDeleteFailedAccumulator.clear();
            continueDeleteQueue(urisToDelete);
        }

        boolean showRetry = !state.isImporting && !state.originalsLeftBehindUris.isEmpty();
        binding.retryDeleteBanner.setVisibility(showRetry ? View.VISIBLE : View.GONE);
    }

    private void continueDeleteQueue(List<Uri> remainingUris) {
        if (remainingUris == null || remainingUris.isEmpty()) {
            finishDeleteQueue();
            return;
        }
        container.getIoExecutor().execute(() -> {
            MediaDeleter.DeleteStep step = container.getMediaDeleter().prepareNextDeleteStep(remainingUris);
            if (!step.failedUris.isEmpty()) {
                activeDeleteFailedAccumulator.addAll(step.failedUris);
            }
            mainHandler.post(() -> {
                if (!isAdded()) return;
                if (step.requiresUserConsent && step.intentSenderRequest != null) {
                    activeDeleteStep = step;
                    try {
                        deleteConsentLauncher.launch(step.intentSenderRequest);
                    } catch (Exception e) {
                        activeDeleteStep = null;
                        activeDeleteFailedAccumulator.addAll(step.activeBatch);
                        activeDeleteFailedAccumulator.addAll(step.remainingUris);
                        finishDeleteQueue();
                    }
                } else {
                    finishDeleteQueue();
                }
            });
        });
    }

    private void finishDeleteQueue() {
        List<Uri> failed = new ArrayList<>(activeDeleteFailedAccumulator);
        activeDeleteFailedAccumulator.clear();
        if (!failed.isEmpty()) {
            container.getVaultRepository().recordOriginalsLeftBehind(failed);
        } else {
            container.getVaultRepository().clearOriginalsLeftBehind();
        }
    }

    private int computeAdaptiveSpanCount() {
        float widthDp = getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density;
        if (widthDp >= 720f) return 5;
        if (widthDp >= 540f) return 4;
        return 3;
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
        int textOnAccent = ContextCompat.getColor(freshCtx, R.color.vaultix_text_on_accent);
        int accent = ContextCompat.getColor(freshCtx, R.color.vaultix_accent_violet);
        int danger = ContextCompat.getColor(freshCtx, R.color.vaultix_danger);
        int warning = ContextCompat.getColor(freshCtx, R.color.vaultix_warning);
        int scrim = ContextCompat.getColor(freshCtx, R.color.vaultix_scrim);

        ColorStateList textPrimaryTint = ColorStateList.valueOf(textPrimary);
        ColorStateList warningTint = ColorStateList.valueOf(warning);

        // Top bars
        GlassStyleHelper.setFreshBackground(binding.normalTopBar, freshCtx, R.drawable.bg_glass_bar);
        binding.tvVaultTitle.setTextColor(textPrimary);
        GlassStyleHelper.setFreshBackground(binding.selectionTopBar, freshCtx, R.drawable.bg_glass_bar);
        binding.selectedCountText.setTextColor(textPrimary);
        GlassStyleHelper.setFreshBackground(binding.btnSelectAll, freshCtx, R.drawable.bg_glass_icon_bubble);
        GlassStyleHelper.setFreshBackground(binding.btnRestoreSelected, freshCtx, R.drawable.bg_glass_icon_bubble);
        GlassStyleHelper.setFreshBackground(binding.btnDeleteSelected, freshCtx, R.drawable.bg_glass_icon_bubble);
        ImageViewCompat.setImageTintList(binding.btnClearSelection, textPrimaryTint);
        ImageViewCompat.setImageTintList(binding.btnSelectAll, textPrimaryTint);
        ImageViewCompat.setImageTintList(binding.btnRestoreSelected, textPrimaryTint);
        ImageViewCompat.setImageTintList(binding.btnDeleteSelected, ColorStateList.valueOf(danger));

        // Banners
        GlassStyleHelper.setFreshBackground(binding.unseenCapturesBanner, freshCtx, R.drawable.bg_glass_warning);
        ImageViewCompat.setImageTintList(binding.ivUnseenCamera, warningTint);
        binding.unseenCapturesText.setTextColor(warning);
        ImageViewCompat.setImageTintList(binding.btnDismissUnseenBanner, warningTint);

        GlassStyleHelper.setFreshBackground(binding.retryDeleteBanner, freshCtx, R.drawable.bg_glass_card);
        binding.tvRetryBody.setTextColor(textPrimary);
        GlassStyleHelper.setFreshBackground(binding.btnRetryDelete, freshCtx, R.drawable.bg_glass_button_primary);
        binding.btnRetryDelete.setTextColor(textOnAccent);

        // Filter chips & media grid
        renderFilterChips(viewModel.getCurrentFilter(), freshCtx);
        if (adapter != null) {
            adapter.refreshThemeInPlace();
        }

        // Empty state
        int isNight = freshCtx.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        if (isNight == android.content.res.Configuration.UI_MODE_NIGHT_YES) {
            binding.ivEmptyIcon.setImageResource(R.drawable.bg_glass_folder_dark);
        } else {
            binding.ivEmptyIcon.setImageResource(R.drawable.bg_glass_folder_light);
        }
        binding.ivEmptyIcon.setImageTintList(null);

        binding.tvEmptyTitle.setTextColor(textPrimary);
        binding.tvEmptySubtitle.setTextColor(textSecondary);

        // Import progress sheet
        binding.importProgressOverlay.setBackgroundColor(scrim);
        GlassStyleHelper.setFreshBackground(binding.importProgressSheet, freshCtx, R.drawable.bg_glass_dialog);
        binding.tvImportTitle.setTextColor(textPrimary);
        binding.importProgressLabel.setTextColor(textSecondary);
        binding.importProgressBar.setProgressTintList(ColorStateList.valueOf(accent));
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacksAndMessages(null);
        if (getActivity() instanceof VaultNavigator) {
            ((VaultNavigator) getActivity()).setDockSuppressed(false);
        }
        if (binding != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            binding.vaultContentLayer.setRenderEffect(null);
        }
        super.onDestroyView();
        binding = null;
    }
}
