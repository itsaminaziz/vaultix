package com.example.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;
import com.example.domain.model.MediaType;
import com.example.domain.model.VaultMediaItem;

@Entity(tableName = "vault_media")
public class MediaItemEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    public String id;

    @NonNull
    @ColumnInfo(name = "original_name")
    public String originalName;

    @NonNull
    @ColumnInfo(name = "mime_type")
    public String mimeType;

    @NonNull
    @ColumnInfo(name = "media_type")
    public MediaType mediaType;

    @NonNull
    @ColumnInfo(name = "file_path")
    public String filePath;

    @NonNull
    @ColumnInfo(name = "thumbnail_path")
    public String thumbnailPath;

    @ColumnInfo(name = "size_bytes")
    public long sizeBytes;

    @ColumnInfo(name = "duration_ms")
    public long durationMs;

    @ColumnInfo(name = "added_at_epoch_ms")
    public long addedAtEpochMs;

    public MediaItemEntity(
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

    public VaultMediaItem toDomain() {
        return new VaultMediaItem(
                id,
                originalName,
                mimeType,
                mediaType,
                filePath,
                thumbnailPath,
                sizeBytes,
                durationMs,
                addedAtEpochMs
        );
    }
}
