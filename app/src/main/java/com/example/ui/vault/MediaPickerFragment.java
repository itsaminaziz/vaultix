package com.example.ui.vault;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import androidx.recyclerview.widget.GridLayoutManager;
import com.example.R;
import com.example.VaultixApp;
import com.example.databinding.FragmentMediaPickerBinding;
import com.example.di.AppContainer;
import com.example.domain.model.DeviceMediaItem;
import com.example.ui.navigation.VaultNavigator;
import com.example.ui.views.GlassBounceHelper;
import com.example.util.HapticHelper;
import com.example.util.PermissionHelper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-app glass-styled MediaStore picker querying genuine device photos & videos newest-first,
 * supporting API 26-36 permissions (including Android 14+ partial access "Manage access").
 */
public class MediaPickerFragment extends Fragment {

    private FragmentMediaPickerBinding binding;
    private AppContainer container;
    private DeviceMediaAdapter adapter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<Uri, DeviceMediaItem> selectedItems = new LinkedHashMap<>();
    private boolean hasRequestedPermissionsOnce = false;

    private final ActivityResultLauncher<String[]> mediaPermissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
                refreshPermissionAndLoad();
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup containerView,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentMediaPickerBinding.inflate(inflater, containerView, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        container = ((VaultixApp) requireActivity().getApplication()).getContainer();

        ViewCompat.setOnApplyWindowInsetsListener(binding.pickerRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.pickerTopBar.setPadding(
                    binding.pickerTopBar.getPaddingLeft(),
                    bars.top + dp(8),
                    binding.pickerTopBar.getPaddingRight(),
                    dp(8)
            );
            binding.pickerRecyclerView.setPadding(dp(2), dp(6), dp(2), bars.bottom + dp(24));
            return insets;
        });

        GlassBounceHelper.attachIcon(binding.btnPickerBack);
        GlassBounceHelper.attachAllButtons(
                binding.btnGrantMediaPermission,
                binding.btnManageAccess,
                binding.btnMoveToVault
        );

        binding.btnPickerBack.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).navigateBack();
            }
        });

        binding.btnGrantMediaPermission.setOnClickListener(v -> {
            HapticHelper.tick(v);
            launchPermissionPrompt(true);
        });
        binding.btnManageAccess.setOnClickListener(v -> {
            HapticHelper.tick(v);
            launchPermissionPrompt(true);
        });

        binding.btnMoveToVault.setOnClickListener(v -> {
            HapticHelper.tick(v);
            if (selectedItems.isEmpty()) return;
            List<DeviceMediaItem> toImport = new ArrayList<>(selectedItems.values());
            container.getVaultRepository().startImport(toImport);
            if (getActivity() instanceof VaultNavigator) {
                ((VaultNavigator) getActivity()).navigateBack();
            }
        });

        int spanCount = computeSpanCount();
        binding.pickerRecyclerView.setLayoutManager(new GridLayoutManager(requireContext(), spanCount));
        adapter = new DeviceMediaAdapter(container.getThumbnailLoader(), item -> {
            if (selectedItems.containsKey(item.contentUri)) {
                selectedItems.remove(item.contentUri);
            } else {
                selectedItems.put(item.contentUri, item);
            }
            adapter.updateSelectedUris(selectedItems.keySet());
            updateMoveButton();
        });
        binding.pickerRecyclerView.setAdapter(adapter);

        mainHandler.postDelayed(this::refreshPermissionAndLoad, 250L);
    }

    private void refreshPermissionAndLoad() {
        if (binding == null || !isAdded()) return;
        PermissionHelper.MediaAccessLevel level = PermissionHelper.getMediaAccessLevel(requireContext());

        if (level == PermissionHelper.MediaAccessLevel.NONE) {
            binding.pickerPermissionCard.setVisibility(View.VISIBLE);
            binding.partialAccessBar.setVisibility(View.GONE);
            binding.pickerRecyclerView.setVisibility(View.GONE);
            binding.pickerEmptyText.setVisibility(View.GONE);
            if (!hasRequestedPermissionsOnce) {
                hasRequestedPermissionsOnce = true;
                launchPermissionPrompt(false);
            }
            return;
        }

        binding.pickerPermissionCard.setVisibility(View.GONE);
        binding.partialAccessBar.setVisibility(
                level == PermissionHelper.MediaAccessLevel.PARTIAL ? View.VISIBLE : View.GONE
        );
        binding.pickerRecyclerView.setVisibility(View.VISIBLE);
        loadMediaStoreItems();
    }

    private void launchPermissionPrompt(boolean manualClick) {
        String[] perms = PermissionHelper.requiredMediaPermissions();
        boolean showRationale = false;
        for (String perm : perms) {
            if (shouldShowRequestPermissionRationale(perm)) {
                showRationale = true;
                break;
            }
        }

        if (manualClick && hasRequestedPermissionsOnce && !showRationale) {
            PermissionHelper.openAppSettings(requireContext());
        } else {
            hasRequestedPermissionsOnce = true;
            mediaPermissionsLauncher.launch(perms);
        }
    }

    private void loadMediaStoreItems() {
        binding.pickerLoading.setVisibility(View.VISIBLE);
        binding.pickerEmptyText.setVisibility(View.GONE);
        container.getIoExecutor().execute(() -> {
            List<DeviceMediaItem> items = container.getDeviceMediaSource().loadDeviceMediaBlocking();
            mainHandler.post(() -> {
                if (binding == null || !isAdded()) return;
                binding.pickerLoading.setVisibility(View.GONE);
                adapter.submitList(items);
                binding.pickerEmptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void updateMoveButton() {
        int count = selectedItems.size();
        if (count > 0) {
            binding.btnMoveToVault.setVisibility(View.VISIBLE);
            binding.btnMoveToVault.setText(getString(R.string.picker_move_action, count));
        } else {
            binding.btnMoveToVault.setVisibility(View.GONE);
        }
    }

    private int computeSpanCount() {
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
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
