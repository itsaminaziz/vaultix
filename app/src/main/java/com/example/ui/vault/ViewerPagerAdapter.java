package com.example.ui.vault;

import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.recyclerview.widget.RecyclerView;
import com.example.data.storage.ThumbnailLoader;
import com.example.databinding.ItemViewerPageBinding;
import com.example.domain.model.VaultMediaItem;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * ViewPager2 adapter displaying full-resolution zoomable photos and Media3 ExoPlayer videos.
 * Only one shared ExoPlayer instance is bound to the currently active video page to conserve memory.
 */
public class ViewerPagerAdapter extends RecyclerView.Adapter<ViewerPagerAdapter.PageViewHolder> {

    public interface PageInteractionListener {
        void onToggleChrome();
        void onSwipeDismiss();
    }

    private final ThumbnailLoader thumbnailLoader;
    private final PageInteractionListener listener;
    private final List<VaultMediaItem> items = new ArrayList<>();
    private final List<PageViewHolder> attachedHolders = new ArrayList<>();

    private ExoPlayer activePlayer;
    private int activePosition = -1;

    public ViewerPagerAdapter(ThumbnailLoader thumbnailLoader, PageInteractionListener listener) {
        this.thumbnailLoader = thumbnailLoader;
        this.listener = listener;
        setHasStableIds(true);
    }

    public void submitItems(List<VaultMediaItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public VaultMediaItem getItemAt(int position) {
        if (position < 0 || position >= items.size()) return null;
        return items.get(position);
    }

    public int indexOfId(String id) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(id)) return i;
        }
        return -1;
    }

    public void bindActivePlayer(int position, ExoPlayer player) {
        this.activePosition = position;
        this.activePlayer = player;

        // Detach player from all other views first
        for (PageViewHolder holder : attachedHolders) {
            if (holder.getBindingAdapterPosition() != position) {
                holder.binding.viewerPlayerView.setPlayer(null);
            }
        }

        VaultMediaItem item = getItemAt(position);
        if (item == null || !item.isVideo()) {
            if (player != null) {
                player.pause();
                player.stop();
                player.clearMediaItems();
            }
            return;
        }

        if (player != null) {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(new File(item.filePath))));
            player.prepare();
            player.setPlayWhenReady(true);

            for (PageViewHolder holder : attachedHolders) {
                if (holder.getBindingAdapterPosition() == position) {
                    holder.binding.viewerPlayerView.setPlayer(player);
                }
            }
        }
    }

    public void detachAllPlayers() {
        for (PageViewHolder holder : attachedHolders) {
            holder.binding.viewerPlayerView.setPlayer(null);
        }
        activePlayer = null;
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id.hashCode();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemViewerPageBinding binding = ItemViewerPageBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new PageViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
        VaultMediaItem item = items.get(position);
        if (item.isVideo()) {
            holder.binding.viewerPhoto.setVisibility(View.GONE);
            holder.binding.viewerPlayerView.setVisibility(View.VISIBLE);
            if (position == activePosition && activePlayer != null) {
                holder.binding.viewerPlayerView.setPlayer(activePlayer);
            } else {
                holder.binding.viewerPlayerView.setPlayer(null);
            }
        } else {
            holder.binding.viewerPlayerView.setPlayer(null);
            holder.binding.viewerPlayerView.setVisibility(View.GONE);
            holder.binding.viewerPhoto.setVisibility(View.VISIBLE);
            holder.binding.viewerPhoto.resetZoom();
            holder.binding.viewerPhoto.setOnSingleTapListener(listener::onToggleChrome);
            holder.binding.viewerPhoto.setOnSwipeDismissListener(listener::onSwipeDismiss);
            thumbnailLoader.loadFullResolutionImage(holder.binding.viewerPhoto, item.filePath);
        }
    }

    @Override
    public void onViewAttachedToWindow(@NonNull PageViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        if (!attachedHolders.contains(holder)) {
            attachedHolders.add(holder);
        }
        int pos = holder.getBindingAdapterPosition();
        if (pos == activePosition && activePlayer != null) {
            VaultMediaItem item = getItemAt(pos);
            if (item != null && item.isVideo()) {
                holder.binding.viewerPlayerView.setPlayer(activePlayer);
            }
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull PageViewHolder holder) {
        holder.binding.viewerPlayerView.setPlayer(null);
        attachedHolders.remove(holder);
        super.onViewDetachedFromWindow(holder);
    }

    static class PageViewHolder extends RecyclerView.ViewHolder {
        final ItemViewerPageBinding binding;

        PageViewHolder(ItemViewerPageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
