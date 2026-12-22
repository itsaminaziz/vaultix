package com.example.domain.model;

import android.net.Uri;
import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ImportState {
    public final boolean isImporting;
    public final int processedCount;
    public final int totalCount;
    public final int importedCount;
    public final List<Uri> pendingDeleteUris;
    public final List<Uri> originalsLeftBehindUris;

    public ImportState(
            boolean isImporting,
            int processedCount,
            int totalCount,
            int importedCount,
            @NonNull List<Uri> pendingDeleteUris,
            @NonNull List<Uri> originalsLeftBehindUris
    ) {
        this.isImporting = isImporting;
        this.processedCount = processedCount;
        this.totalCount = totalCount;
        this.importedCount = importedCount;
        this.pendingDeleteUris = Collections.unmodifiableList(new ArrayList<>(pendingDeleteUris));
        this.originalsLeftBehindUris = Collections.unmodifiableList(new ArrayList<>(originalsLeftBehindUris));
    }

    public static ImportState idle() {
        return new ImportState(false, 0, 0, 0, Collections.emptyList(), Collections.emptyList());
    }

    public int getProgressPercent() {
        if (totalCount <= 0) return 0;
        int pct = (int) ((processedCount * 100L) / totalCount);
        return Math.max(0, Math.min(100, pct));
    }
}
