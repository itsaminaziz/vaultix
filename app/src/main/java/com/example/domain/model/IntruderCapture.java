package com.example.domain.model;

import androidx.annotation.NonNull;

import java.io.File;

public final class IntruderCapture {
    public final String id;
    public final String filePath;
    public final String thumbnailPath;
    public final long timestampEpochMs;
    public final int attemptNumber;
    public final boolean isSeen;

    public IntruderCapture(
            @NonNull String id,
            @NonNull String filePath,
            @NonNull String thumbnailPath,
            long timestampEpochMs,
            int attemptNumber,
            boolean isSeen
    ) {
        this.id = id;
        this.filePath = filePath;
        this.thumbnailPath = thumbnailPath;
        this.timestampEpochMs = timestampEpochMs;
        this.attemptNumber = attemptNumber;
        this.isSeen = isSeen;
    }

    public boolean hasPhoto() {
        if (filePath == null || filePath.trim().isEmpty()) {
            return false;
        }
        File file = new File(filePath);
        return file.exists() && file.length() > 0L;
    }
}
