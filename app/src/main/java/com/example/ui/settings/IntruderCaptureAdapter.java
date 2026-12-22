package com.example.ui.settings;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.R;
import com.example.data.storage.ThumbnailLoader;
import com.example.databinding.ItemIntruderCaptureBinding;
import com.example.domain.model.IntruderCapture;
import com.example.util.Formatters;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * RecyclerView adapter rendering secret intruder capture cards with timestamp and attempt number.
 */
public class IntruderCaptureAdapter
        extends ListAdapter<IntruderCapture, IntruderCaptureAdapter.CaptureViewHolder> {

    public interface Listener {
        void onCaptureClick(IntruderCapture capture);
        void onCaptureLongClick(IntruderCapture capture);
    }

    private final ThumbnailLoader thumbnailLoader;
    private final Listener listener;
    private Set<String> selectedIds = Collections.emptySet();

    public IntruderCaptureAdapter(ThumbnailLoader thumbnailLoader, Listener listener) {
        super(DIFF_CALLBACK);
        this.thumbnailLoader = thumbnailLoader;
        this.listener = listener;
        setHasStableIds(true);
    }

    public void updateSelectedIds(Set<String> ids) {
        this.selectedIds = ids != null ? new HashSet<>(ids) : Collections.emptySet();
        notifyItemRangeChanged(0, getItemCount(), "selection");
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).id.hashCode();
    }

    @NonNull
    @Override
    public CaptureViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemIntruderCaptureBinding binding = ItemIntruderCaptureBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new CaptureViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull CaptureViewHolder holder, int position) {
        IntruderCapture capture = getItem(position);
        holder.bind(capture, selectedIds.contains(capture.id), thumbnailLoader, listener);
    }

    static class CaptureViewHolder extends RecyclerView.ViewHolder {
        private final ItemIntruderCaptureBinding binding;

        CaptureViewHolder(ItemIntruderCaptureBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(
                IntruderCapture capture,
                boolean selected,
                ThumbnailLoader loader,
                Listener listener
        ) {
            Context ctx = binding.getRoot().getContext();
            binding.captureAttemptBadge.setText(
                    ctx.getString(R.string.captures_attempt_label, capture.attemptNumber)
            );
            binding.captureTimestampText.setText(Formatters.formatDateTime(capture.timestampEpochMs));

            if (capture.hasPhoto()) {
                binding.captureNoPhotoPlaceholder.setVisibility(View.GONE);
                binding.captureImage.setVisibility(View.VISIBLE);
                loader.loadFileThumbnail(binding.captureImage, capture.thumbnailPath, capture.filePath);
            } else {
                binding.captureImage.setVisibility(View.GONE);
                binding.captureImage.setImageBitmap(null);
                binding.captureNoPhotoPlaceholder.setVisibility(View.VISIBLE);
            }

            binding.captureSelectionScrim.setVisibility(selected ? View.VISIBLE : View.GONE);
            binding.captureSelectionCheck.setVisibility(selected ? View.VISIBLE : View.GONE);

            binding.getRoot().setOnClickListener(v -> listener.onCaptureClick(capture));
            binding.getRoot().setOnLongClickListener(v -> {
                listener.onCaptureLongClick(capture);
                return true;
            });
        }
    }

    private static final DiffUtil.ItemCallback<IntruderCapture> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<IntruderCapture>() {
                @Override
                public boolean areItemsTheSame(@NonNull IntruderCapture oldItem, @NonNull IntruderCapture newItem) {
                    return oldItem.id.equals(newItem.id);
                }

                @Override
                public boolean areContentsTheSame(@NonNull IntruderCapture oldItem, @NonNull IntruderCapture newItem) {
                    return oldItem.id.equals(newItem.id)
                            && oldItem.timestampEpochMs == newItem.timestampEpochMs
                            && oldItem.attemptNumber == newItem.attemptNumber
                            && oldItem.filePath.equals(newItem.filePath)
                            && oldItem.thumbnailPath.equals(newItem.thumbnailPath);
                }
            };
}
