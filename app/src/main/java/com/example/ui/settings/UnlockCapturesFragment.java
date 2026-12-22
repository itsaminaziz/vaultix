package com.example.ui.settings;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import com.example.R;
import com.example.VaultixApp;
import com.example.databinding.FragmentUnlockCapturesBinding;
import com.example.di.AppContainer;
import com.example.domain.model.IntruderCapture;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassDialogHelper;
import com.example.ui.views.ZoomableImageView;
import com.example.util.Formatters;
import com.example.util.HapticHelper;
import com.example.util.SfxManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Built-in permanent "Unlock Captures" system folder inside Settings.
 * Cannot be renamed or deleted. Marks unseen captures as seen on entry, provides a full-screen
 * viewer, supports single & multi-select deletion, and includes "Clear all" with confirmation.
 */
public class UnlockCapturesFragment extends Fragment {

    private FragmentUnlockCapturesBinding binding;
    private AppContainer container;
    private IntruderCaptureAdapter adapter;
    private final Set<String> selectedIds = new HashSet<>();

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentUnlockCapturesBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        // Mark unseen intruder captures as seen immediately upon entering the folder.
        container.getVaultRepository().markAllCapturesSeen();

        ViewCompat.setOnApplyWindowInsetsListener(binding.capturesRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.capturesNormalBar.setPadding(dp(8), bars.top + dp(8), dp(8), dp(8));
            binding.capturesSelectionBar.setPadding(dp(8), bars.top + dp(8), dp(8), dp(8));
            binding.capturesRecyclerView.setPadding(dp(12), dp(12), dp(12), bars.bottom + dp(20));
            return insets;
        });

        GlassBounceHelper.attachAllIcons(
                binding.btnCapturesBack,
                binding.btnCapturesClearSelection,
                binding.btnDeleteSelectedCaptures
        );
        GlassBounceHelper.attachButton(binding.btnClearAllCaptures);

        binding.btnCapturesBack.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).navigateBack();
            }
        });

        binding.btnClearAllCaptures.setOnClickListener(v -> {
            HapticHelper.tick(v);
            GlassDialogHelper.showConfirmDialog(
                    requireContext(),
                    getString(R.string.captures_clear_all_title),
                    getString(R.string.captures_clear_all_body),
                    getString(R.string.captures_clear_all),
                    true,
                    () -> {
                        SfxManager.playDelete(requireContext());
                        clearSelection();
                        container.getVaultRepository().clearAllIntruderCapturesAsync(null);
                    }
            );
        });

        binding.btnCapturesClearSelection.setOnClickListener(v -> {
            HapticHelper.tick(v);
            clearSelection();
        });
        binding.btnDeleteSelectedCaptures.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (selectedIds.isEmpty()) return;
            List<String> toDelete = new ArrayList<>(selectedIds);
            GlassDialogHelper.showConfirmDialog(
                    requireContext(),
                    getString(R.string.vault_delete_confirm_title),
                    getString(R.string.vault_delete_confirm_message),
                    getString(R.string.action_delete),
                    true,
                    () -> {
                        SfxManager.playDelete(requireContext());
                        clearSelection();
                        container.getVaultRepository().deleteIntruderCapturesAsync(toDelete, null);
                    }
            );
        });

        int span = computeSpanCount();
        binding.capturesRecyclerView.setLayoutManager(new GridLayoutManager(requireContext(), span));
        adapter = new IntruderCaptureAdapter(container.getThumbnailLoader(), new IntruderCaptureAdapter.Listener() {
            @Override
            public void onCaptureClick(IntruderCapture capture) {
                if (!selectedIds.isEmpty()) {
                    toggleSelection(capture.id);
                } else {
                    openFullScreenCapture(capture);
                }
            }

            @Override
            public void onCaptureLongClick(IntruderCapture capture) {
                HapticHelper.heavyClick(binding.capturesRecyclerView);
                toggleSelection(capture.id);
            }
        });
        
        binding.capturesRecyclerView.setAdapter(adapter);

        container.getVaultRepository().observeIntruderCaptures().observe(getViewLifecycleOwner(), list -> {
            List<IntruderCapture> safe = list != null ? list : Collections.emptyList();
            adapter.submitList(safe);
            binding.capturesEmptyView.setVisibility(safe.isEmpty() ? View.VISIBLE : View.GONE);
            binding.btnClearAllCaptures.setVisibility(safe.isEmpty() ? View.GONE : View.VISIBLE);
        });

        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (!selectedIds.isEmpty()) {
                            clearSelection();
                        } else {
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher().onBackPressed();
                        }
                    }
                }
        );
    }

    private void toggleSelection(String id) {
        if (!selectedIds.remove(id)) {
            selectedIds.add(id);
        }
        renderSelectionUi();
    }

    private void clearSelection() {
        selectedIds.clear();
        renderSelectionUi();
    }

    private void renderSelectionUi() {
        adapter.updateSelectedIds(selectedIds);
        boolean selecting = !selectedIds.isEmpty();
        binding.capturesNormalBar.setVisibility(selecting ? View.GONE : View.VISIBLE);
        binding.capturesSelectionBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (selecting) {
            binding.capturesSelectedCount.setText(
                    getString(R.string.vault_selected_count, selectedIds.size())
            );
        }
    }

    private void openFullScreenCapture(IntruderCapture capture) {
        Dialog dialog = new Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_capture_viewer, null);

        ZoomableImageView imageView = view.findViewById(R.id.captureFullImage);
        View noPhotoPlaceholder = view.findViewById(R.id.captureViewerNoPhotoPlaceholder);
        TextView attemptText = view.findViewById(R.id.captureViewerAttempt);
        TextView dateText = view.findViewById(R.id.captureViewerDate);
        ImageButton closeBtn = view.findViewById(R.id.btnCloseCaptureViewer);
        ImageButton deleteBtn = view.findViewById(R.id.btnDeleteSingleCapture);

        attemptText.setText(getString(R.string.captures_attempt_label, capture.attemptNumber));
        dateText.setText(Formatters.formatDateTime(capture.timestampEpochMs));

        if (capture.hasPhoto()) {
            noPhotoPlaceholder.setVisibility(View.GONE);
            imageView.setVisibility(View.VISIBLE);
            container.getThumbnailLoader().loadFullResolutionImage(imageView, capture.filePath);
        } else {
            imageView.setVisibility(View.GONE);
            noPhotoPlaceholder.setVisibility(View.VISIBLE);
        }
        imageView.setOnSwipeDismissListener(dialog::dismiss);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        deleteBtn.setOnClickListener(v ->
                GlassDialogHelper.showConfirmDialog(
                        requireContext(),
                        getString(R.string.viewer_delete_title),
                        getString(R.string.viewer_delete_body),
                        getString(R.string.action_delete),
                        true,
                        () -> {
                            SfxManager.playDelete(requireContext());
                            dialog.dismiss();
                            container.getVaultRepository().deleteIntruderCapturesAsync(
                                    Collections.singletonList(capture.id),
                                    null
                            );
                        }
                )
        );

        dialog.setContentView(view);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    private int computeSpanCount() {
        float widthDp = getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density;
        return widthDp >= 600f ? 3 : 2;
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
