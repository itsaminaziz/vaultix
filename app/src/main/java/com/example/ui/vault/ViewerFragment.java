package com.example.ui.vault;

import android.os.Bundle;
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
import androidx.media3.exoplayer.ExoPlayer;
import androidx.viewpager2.widget.ViewPager2;
import com.example.R;
import com.example.VaultixApp;
import com.example.databinding.FragmentViewerBinding;
import com.example.di.AppContainer;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.VaultMediaItem;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassDialogHelper;
import com.example.util.Formatters;
import com.example.util.HapticHelper;
import com.example.util.SfxManager;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Full-screen HorizontalPager media viewer with pinch/double-tap zoom, swipe-down dismiss,
 * lazy Media3 ExoPlayer video playback, and auto-hiding glass Restore/Delete controls.
 */
public class ViewerFragment extends Fragment {

    private static final Logger LOGGER = Logger.getLogger(ViewerFragment.class.getName());
    private static final String ARG_START_ID = "start_item_id";
    private static final String ARG_FILTER = "media_filter";

    public static ViewerFragment newInstance(String startItemId, MediaFilter filter) {
        ViewerFragment fragment = new ViewerFragment();
        Bundle args = new Bundle();
        args.putString(ARG_START_ID, startItemId);
        args.putString(ARG_FILTER, filter != null ? filter.name() : MediaFilter.ALL.name());
        fragment.setArguments(args);
        return fragment;
    }

    private FragmentViewerBinding binding;
    private AppContainer container;
    private ViewerPagerAdapter adapter;
    private ExoPlayer exoPlayer;

    private String pendingStartId;
    private boolean hasAppliedInitialPage = false;
    private boolean chromeVisible = true;

    private final ViewPager2.OnPageChangeCallback pageChangeCallback = new ViewPager2.OnPageChangeCallback() {
        @Override
        public void onPageSelected(int position) {
            onCurrentPageChanged(position);
        }
    };

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentViewerBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        Bundle args = getArguments();
        pendingStartId = args != null ? args.getString(ARG_START_ID, "") : "";
        MediaFilter filter = MediaFilter.ALL;
        if (args != null) {
            try {
                filter = MediaFilter.valueOf(args.getString(ARG_FILTER, MediaFilter.ALL.name()));
            } catch (IllegalArgumentException e) {
                LOGGER.log(Level.WARNING, "Invalid MediaFilter argument; defaulting to ALL", e);
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.viewerRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.viewerTopBar.setPadding(
                    dp(8),
                    bars.top + dp(8),
                    dp(8),
                    dp(8)
            );
            binding.viewerBottomBar.setPadding(
                    dp(20),
                    dp(12),
                    dp(20),
                    bars.bottom + dp(14)
            );
            return insets;
        });

        adapter = new ViewerPagerAdapter(
                container.getThumbnailLoader(),
                new ViewerPagerAdapter.PageInteractionListener() {
                    @Override
                    public void onToggleChrome() {
                        toggleChrome();
                    }

                    @Override
                    public void onSwipeDismiss() {
                        navigateBack();
                    }
                }
        );

        binding.viewerPager.setAdapter(adapter);
        binding.viewerPager.registerOnPageChangeCallback(pageChangeCallback);

        GlassBounceHelper.attachIcon(binding.btnViewerBack);
        GlassBounceHelper.attachAllButtons(binding.btnViewerRestore, binding.btnViewerDelete);

        binding.btnViewerBack.setOnClickListener(v -> {
            HapticHelper.tick(v);
            navigateBack();
        });
        binding.btnViewerRestore.setOnClickListener(v -> {
            HapticHelper.tick(v);
            confirmRestoreCurrent();
        });
        binding.btnViewerDelete.setOnClickListener(v -> {
            HapticHelper.tick(v);
            confirmDeleteCurrent();
        });

        container.getVaultRepository().observeMedia(filter).observe(getViewLifecycleOwner(), items -> {
            List<VaultMediaItem> safe = items != null ? items : Collections.emptyList();
            if (safe.isEmpty()) {
                navigateBack();
                return;
            }
            int prevPos = binding.viewerPager.getCurrentItem();
            adapter.submitItems(safe);

            if (!hasAppliedInitialPage) {
                hasAppliedInitialPage = true;
                int startIdx = adapter.indexOfId(pendingStartId);
                int target = startIdx >= 0 ? startIdx : 0;
                binding.viewerPager.setCurrentItem(target, false);
                onCurrentPageChanged(target);
            } else {
                int clamped = Math.min(prevPos, safe.size() - 1);
                binding.viewerPager.setCurrentItem(clamped, false);
                onCurrentPageChanged(clamped);
            }
        });
    }

    private void onCurrentPageChanged(int position) {
        VaultMediaItem item = adapter.getItemAt(position);
        if (item == null || binding == null) return;

        binding.viewerTitle.setText(item.originalName);
        String counter = (position + 1) + " / " + adapter.getItemCount();
        binding.viewerSubtitle.setText(counter + "  •  " + Formatters.formatDateTime(item.addedAtEpochMs));

        if (item.isVideo()) {
            ExoPlayer player = getOrCreateExoPlayer();
            adapter.bindActivePlayer(position, player);
        } else {
            adapter.bindActivePlayer(position, exoPlayer);
        }
    }

    private ExoPlayer getOrCreateExoPlayer() {
        if (exoPlayer == null) {
            exoPlayer = new ExoPlayer.Builder(requireContext()).build();
        }
        return exoPlayer;
    }

    private void toggleChrome() {
        chromeVisible = !chromeVisible;
        float targetAlpha = chromeVisible ? 1f : 0f;
        if (chromeVisible) {
            binding.viewerTopBar.setVisibility(View.VISIBLE);
            binding.viewerBottomBar.setVisibility(View.VISIBLE);
        }
        binding.viewerTopBar.animate().alpha(targetAlpha).setDuration(180L).withEndAction(() -> {
            if (binding != null && !chromeVisible) {
                binding.viewerTopBar.setVisibility(View.GONE);
            }
        }).start();
        binding.viewerBottomBar.animate().alpha(targetAlpha).setDuration(180L).withEndAction(() -> {
            if (binding != null && !chromeVisible) {
                binding.viewerBottomBar.setVisibility(View.GONE);
            }
        }).start();
    }

    private void confirmRestoreCurrent() {
        VaultMediaItem current = adapter.getItemAt(binding.viewerPager.getCurrentItem());
        if (current == null) return;

        GlassDialogHelper.showConfirmDialog(
                requireContext(),
                getString(R.string.viewer_restore_title),
                getString(R.string.viewer_restore_body),
                getString(R.string.vault_restore),
                false,
                () -> container.getVaultRepository().restoreVaultItemsAsync(
                        Collections.singletonList(current.id),
                        count -> {
                            if (isAdded() && count > 0) {
                                Toast.makeText(
                                        requireContext(),
                                        R.string.vault_restore_success,
                                        Toast.LENGTH_SHORT
                                ).show();
                            }
                        }
                )
        );
    }

    private void confirmDeleteCurrent() {
        VaultMediaItem current = adapter.getItemAt(binding.viewerPager.getCurrentItem());
        if (current == null) return;

        GlassDialogHelper.showConfirmDialog(
                requireContext(),
                getString(R.string.viewer_delete_title),
                getString(R.string.viewer_delete_body),
                getString(R.string.action_delete),
                true,
                () -> {
                    SfxManager.playDelete(requireContext());
                    container.getVaultRepository().deleteVaultItemsAsync(
                            Collections.singletonList(current.id),
                            null
                    );
                }
        );
    }

    private void navigateBack() {
        if (getActivity() instanceof VaultNavigator) {
            ((VaultNavigator) getActivity()).navigateBack();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (exoPlayer != null) {
            exoPlayer.pause();
        }
    }

    @Override
    public void onDestroyView() {
        if (binding != null) {
            binding.viewerPager.unregisterOnPageChangeCallback(pageChangeCallback);
        }
        if (adapter != null) {
            adapter.detachAllPlayers();
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        super.onDestroyView();
        binding = null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
