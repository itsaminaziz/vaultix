package com.example.domain.model;

import androidx.annotation.NonNull;

public final class VaultMediaItem {
    public final String id;
    public final String originalName;
    public final String mimeType;
    public final MediaType mediaType;
    public final String filePath;
    public final String thumbnailPath;
    public final long sizeBytes;
    public final long durationMs;
    public final long addedAtEpochMs;

    public VaultMediaItem(
            @NonNull String id,
            @NonNull String originalName,
            @NonNull String mimeType,
            @NonNull MediaType mediaType,
            @NonNull String filePath,
            @NonNull String thumbnailPath,
            long sizeBytes,
            long durationMs,
            long addedAtEpochMs
    ) {
        this.id = id;
        this.originalName = originalName;
        this.mimeType = mimeType;
        this.mediaType = mediaType;
        this.filePath = filePath;
        this.thumbnailPath = thumbnailPath;
        this.sizeBytes = sizeBytes;
        this.durationMs = durationMs;
        this.addedAtEpochMs = addedAtEpochMs;
    }

    public boolean isVideo() {
        return mediaType == MediaType.VIDEO;
    }
}
