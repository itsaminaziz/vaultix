package com.example.ui.vault;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.R;
import com.example.data.storage.ThumbnailLoader;
import com.example.databinding.ItemVaultMediaBinding;
import com.example.domain.model.VaultMediaItem;
import com.example.ui.views.GlassBounceHelper;
import com.example.ui.views.GlassStyleHelper;
import com.example.util.Formatters;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * High-speed RecyclerView adapter with stable IDs and pre-generated WebP thumbnails.
 */
public class VaultGridAdapter extends ListAdapter<VaultMediaItem, VaultGridAdapter.MediaViewHolder> {

    public interface Listener {
        void onItemClick(VaultMediaItem item);
        void onItemLongClick(VaultMediaItem item);
    }

    private final ThumbnailLoader thumbnailLoader;
    private final Listener listener;
    private Set<String> selectedIds = Collections.emptySet();

    public VaultGridAdapter(ThumbnailLoader thumbnailLoader, Listener listener) {
        super(DIFF_CALLBACK);
        this.thumbnailLoader = thumbnailLoader;
        this.listener = listener;
        setHasStableIds(true);
    }

    public void updateSelectedIds(Set<String> ids) {
        this.selectedIds = ids != null ? new HashSet<>(ids) : Collections.emptySet();
        notifyItemRangeChanged(0, getItemCount(), "selection");
    }

    /** Updates tile glass borders & selection scrims in-place. */
    @SuppressLint("NotifyDataSetChanged")
    public void refreshThemeInPlace() {
        notifyDataSetChanged();
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).id.hashCode();
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).isVideo() ? 1 : 0;
    }

    @NonNull
    @Override
    public MediaViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemVaultMediaBinding binding = ItemVaultMediaBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new MediaViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull MediaViewHolder holder, int position) {
        VaultMediaItem item = getItem(position);
        boolean isSelected = selectedIds.contains(item.id);
        holder.bind(item, isSelected, thumbnailLoader, listener);
    }

    static class MediaViewHolder extends RecyclerView.ViewHolder {
        private final ItemVaultMediaBinding binding;

        MediaViewHolder(ItemVaultMediaBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            GlassBounceHelper.attachCard(binding.getRoot());
        }

        void bind(
                VaultMediaItem item,
                boolean isSelected,
                ThumbnailLoader loader,
                Listener listener
        ) {
            loader.loadFileThumbnail(binding.thumbnailImage, item.thumbnailPath, item.filePath);

            if (item.isVideo()) {
                binding.videoBadge.setVisibility(View.VISIBLE);
                binding.videoDurationText.setText(Formatters.formatDuration(item.durationMs));
            } else {
                binding.videoBadge.setVisibility(View.GONE);
            }

            binding.selectionScrim.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            binding.selectionCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            float scale = isSelected ? 0.92f : 1.0f;
            binding.tileContainer.animate().scaleX(scale).scaleY(scale).setDuration(140L).start();

            binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
            binding.getRoot().setOnLongClickListener(v -> {
                listener.onItemLongClick(item);
                return true;
            });
        }

        void refreshTheme(@NonNull Context freshCtx, int selectionScrimColor) {
            GlassStyleHelper.setFreshBackground(binding.tileContainer, freshCtx, R.drawable.bg_glass_tile);
            binding.selectionScrim.setBackgroundColor(selectionScrimColor);
        }
    }

    private static final DiffUtil.ItemCallback<VaultMediaItem> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<VaultMediaItem>() {
                @Override
                public boolean areItemsTheSame(@NonNull VaultMediaItem oldItem, @NonNull VaultMediaItem newItem) {
                    return oldItem.id.equals(newItem.id);
                }

                @Override
                public boolean areContentsTheSame(@NonNull VaultMediaItem oldItem, @NonNull VaultMediaItem newItem) {
                    return oldItem.id.equals(newItem.id)
                            && oldItem.thumbnailPath.equals(newItem.thumbnailPath)
                            && oldItem.durationMs == newItem.durationMs
                            && oldItem.sizeBytes == newItem.sizeBytes;
                }
            };
}
