package com.example.domain.model;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class DeviceMediaItem {
    public final long mediaStoreId;
    public final Uri contentUri;
    @Nullable
    public final Uri deleteTargetUri;
    public final String displayName;
    public final String mimeType;
    public final MediaType mediaType;
    public final long sizeBytes;
    public final long durationMs;
    public final long dateAddedSeconds;
    public final boolean canDeleteOriginal;

    public DeviceMediaItem(
            long mediaStoreId,
            @NonNull Uri contentUri,
            @NonNull String displayName,
            @NonNull String mimeType,
            @NonNull MediaType mediaType,
            long sizeBytes,
            long durationMs,
            long dateAddedSeconds
    ) {
        this(mediaStoreId, contentUri, null, displayName, mimeType, mediaType,
                sizeBytes, durationMs, dateAddedSeconds, true);
    }

    public DeviceMediaItem(
            long mediaStoreId,
            @NonNull Uri contentUri,
            @NonNull String displayName,
            @NonNull String mimeType,
            @NonNull MediaType mediaType,
            long sizeBytes,
            long durationMs,
            long dateAddedSeconds,
            boolean canDeleteOriginal
    ) {
        this(mediaStoreId, contentUri, null, displayName, mimeType, mediaType,
                sizeBytes, durationMs, dateAddedSeconds, canDeleteOriginal);
    }

    public DeviceMediaItem(
            long mediaStoreId,
            @NonNull Uri contentUri,
            @Nullable Uri deleteTargetUri,
            @NonNull String displayName,
            @NonNull String mimeType,
            @NonNull MediaType mediaType,
            long sizeBytes,
            long durationMs,
            long dateAddedSeconds,
            boolean canDeleteOriginal
    ) {
        this.mediaStoreId = mediaStoreId;
        this.contentUri = contentUri;
        this.deleteTargetUri = deleteTargetUri;
        this.displayName = displayName;
        this.mimeType = mimeType;
        this.mediaType = mediaType;
        this.sizeBytes = sizeBytes;
        this.durationMs = durationMs;
        this.dateAddedSeconds = dateAddedSeconds;
        this.canDeleteOriginal = canDeleteOriginal;
    }

    public boolean isVideo() {
        return mediaType == MediaType.VIDEO;
    }
}
