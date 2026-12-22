package com.example.domain.model;

public final class VaultStorageStats {
    public final int totalCount;
    public final int photoCount;
    public final int videoCount;
    public final long totalBytes;

    public VaultStorageStats(int totalCount, int photoCount, int videoCount, long totalBytes) {
        this.totalCount = totalCount;
        this.photoCount = photoCount;
        this.videoCount = videoCount;
        this.totalBytes = totalBytes;
    }

    public static VaultStorageStats empty() {
        return new VaultStorageStats(0, 0, 0, 0L);
    }
}
