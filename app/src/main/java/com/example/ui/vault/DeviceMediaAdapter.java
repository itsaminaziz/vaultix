package com.example.ui.vault;

import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.data.storage.ThumbnailLoader;
import com.example.databinding.ItemVaultMediaBinding;
import com.example.domain.model.DeviceMediaItem;
import com.example.ui.views.GlassBounceHelper;
import com.example.util.Formatters;
import com.example.util.HapticHelper;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * RecyclerView adapter for the in-app MediaStore picker with multi-select overlays.
 */
public class DeviceMediaAdapter extends ListAdapter<DeviceMediaItem, DeviceMediaAdapter.PickerViewHolder> {

    public interface OnToggleListener {
        void onToggle(DeviceMediaItem item);
    }

    private final ThumbnailLoader thumbnailLoader;
    private final OnToggleListener listener;
    private Set<Uri> selectedUris = Collections.emptySet();

    public DeviceMediaAdapter(ThumbnailLoader thumbnailLoader, OnToggleListener listener) {
        super(DIFF_CALLBACK);
        this.thumbnailLoader = thumbnailLoader;
        this.listener = listener;
        setHasStableIds(true);
    }

    public void updateSelectedUris(Set<Uri> uris) {
        this.selectedUris = uris != null ? new HashSet<>(uris) : Collections.emptySet();
        notifyItemRangeChanged(0, getItemCount(), "selection");
    }

    @Override
    public long getItemId(int position) {
        DeviceMediaItem item = getItem(position);
        return (item.isVideo() ? 1L : 0L) << 62 ^ item.mediaStoreId;
    }

    @NonNull
    @Override
    public PickerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemVaultMediaBinding binding = ItemVaultMediaBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new PickerViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull PickerViewHolder holder, int position) {
        DeviceMediaItem item = getItem(position);
        boolean isSelected = selectedUris.contains(item.contentUri);
        holder.bind(item, isSelected, thumbnailLoader, listener);
    }

    static class PickerViewHolder extends RecyclerView.ViewHolder {
        private final ItemVaultMediaBinding binding;

        PickerViewHolder(ItemVaultMediaBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            GlassBounceHelper.attachCard(binding.getRoot());
        }

        void bind(
                DeviceMediaItem item,
                boolean isSelected,
                ThumbnailLoader loader,
                OnToggleListener listener
        ) {
            loader.loadDeviceMediaThumbnail(binding.thumbnailImage, item);

            if (item.isVideo()) {
                binding.videoBadge.setVisibility(View.VISIBLE);
                binding.videoDurationText.setText(Formatters.formatDuration(item.durationMs));
            } else {
                binding.videoBadge.setVisibility(View.GONE);
            }

            binding.selectionScrim.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            binding.selectionCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            float scale = isSelected ? 0.92f : 1.0f;
            binding.tileContainer.setScaleX(scale);
            binding.tileContainer.setScaleY(scale);

            binding.getRoot().setOnClickListener(v -> {
                HapticHelper.tick(v);
                listener.onToggle(item);
            });
        }
    }

    private static final DiffUtil.ItemCallback<DeviceMediaItem> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<DeviceMediaItem>() {
                @Override
                public boolean areItemsTheSame(@NonNull DeviceMediaItem oldItem, @NonNull DeviceMediaItem newItem) {
                    return oldItem.contentUri.equals(newItem.contentUri);
                }

                @Override
                public boolean areContentsTheSame(@NonNull DeviceMediaItem oldItem, @NonNull DeviceMediaItem newItem) {
                    return oldItem.contentUri.equals(newItem.contentUri)
                            && oldItem.sizeBytes == newItem.sizeBytes;
                }
            };
}
