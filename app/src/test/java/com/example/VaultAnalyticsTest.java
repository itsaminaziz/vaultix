package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.domain.VaultAnalytics;
import com.example.domain.exception.VaultStorageException;
import com.example.domain.model.AutoLockTimeout;
import com.example.domain.model.FontMode;
import com.example.domain.model.ImportState;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.MediaType;
import com.example.domain.model.ThemeMode;
import com.example.domain.model.VaultMediaItem;
import com.example.domain.model.VaultStorageStats;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/**
 * Unit tests for {@link VaultAnalytics} (Java Streams filtering, searching, and reporting)
 * and pure-Java domain models.
 */
public class VaultAnalyticsTest {

    private static VaultMediaItem sampleItem(
            String id,
            String name,
            MediaType type,
            long sizeBytes,
            long addedAtMs
    ) {
        return new VaultMediaItem(
                id,
                name,
                type == MediaType.VIDEO ? "video/mp4" : "image/jpeg",
                type,
                "/vault/" + id,
                "/thumbs/" + id,
                sizeBytes,
                type == MediaType.VIDEO ? 12_000L : 0L,
                addedAtMs
        );
    }

    @Test
    public void computeStorageStats_nullOrEmpty_returnsZeroStats() {
        VaultStorageStats nullStats = VaultAnalytics.computeStorageStats(null);
        assertEquals(0, nullStats.totalCount);
        assertEquals(0, nullStats.photoCount);
        assertEquals(0, nullStats.videoCount);
        assertEquals(0L, nullStats.totalBytes);

        VaultStorageStats emptyStats = VaultAnalytics.computeStorageStats(Collections.emptyList());
        assertEquals(0, emptyStats.totalCount);
        assertEquals(0L, emptyStats.totalBytes);
    }

    @Test
    public void computeStorageStats_mixedMedia_aggregatesCountsAndBytesAccurately() {
        List<VaultMediaItem> items = Arrays.asList(
                sampleItem("1", "beach.jpg", MediaType.PHOTO, 1_500L, 100L),
                sampleItem("2", "trip.mp4", MediaType.VIDEO, 8_500L, 200L),
                sampleItem("3", "note.png", MediaType.PHOTO, -50L, 300L),
                null
        );

        VaultStorageStats stats = VaultAnalytics.computeStorageStats(items);
        assertEquals(3, stats.totalCount);
        assertEquals(2, stats.photoCount);
        assertEquals(1, stats.videoCount);
        assertEquals(10_000L, stats.totalBytes);
    }

    @Test
    public void filterAndSearch_byTypeAndQuery_filtersAndSortsNewestFirst() {
        List<VaultMediaItem> items = Arrays.asList(
                sampleItem("1", "Vacation_Photo.jpg", MediaType.PHOTO, 500L, 1000L),
                sampleItem("2", "Vacation_Clip.mp4", MediaType.VIDEO, 5000L, 3000L),
                sampleItem("3", "Receipt.jpg", MediaType.PHOTO, 200L, 2000L)
        );

        List<VaultMediaItem> allSorted = VaultAnalytics.filterAndSearch(items, MediaFilter.ALL, "");
        assertEquals(3, allSorted.size());
        assertEquals("2", allSorted.get(0).id);
        assertEquals("3", allSorted.get(1).id);
        assertEquals("1", allSorted.get(2).id);

        List<VaultMediaItem> onlyPhotos = VaultAnalytics.filterAndSearch(items, MediaFilter.PHOTOS, null);
        assertEquals(2, onlyPhotos.size());
        assertFalse(onlyPhotos.get(0).isVideo());

        List<VaultMediaItem> onlyVideos = VaultAnalytics.filterAndSearch(items, MediaFilter.VIDEOS, "vacation");
        assertEquals(1, onlyVideos.size());
        assertTrue(onlyVideos.get(0).isVideo());

        assertTrue(VaultAnalytics.filterAndSearch(null, MediaFilter.ALL, "x").isEmpty());
        assertEquals(3, VaultAnalytics.filterAndSearch(items, null, "  ").size());
    }

    @Test
    public void domainEnumsAndModels_exposeExpectedConstantsAndState() {
        assertEquals(0L, AutoLockTimeout.IMMEDIATELY.getDurationMs());
        assertEquals(30_000L, AutoLockTimeout.THIRTY_SECONDS.getDurationMs());
        assertEquals(60_000L, AutoLockTimeout.ONE_MINUTE.getDurationMs());
        assertEquals(300_000L, AutoLockTimeout.FIVE_MINUTES.getDurationMs());

        assertEquals(3, ThemeMode.values().length);
        assertEquals(2, FontMode.values().length);

        ImportState idle = ImportState.idle();
        assertFalse(idle.isImporting);
        assertEquals(0, idle.totalCount);
        assertEquals(0, idle.getProgressPercent());

        ImportState halfway = new ImportState(true, 3, 6, 3, Collections.emptyList(), Collections.emptyList());
        assertEquals(50, halfway.getProgressPercent());

        VaultStorageException ex = new VaultStorageException("disk error", new IOException("full"));
        assertEquals("disk error", ex.getMessage());
        assertTrue(ex.getCause() instanceof IOException);
    }
}
