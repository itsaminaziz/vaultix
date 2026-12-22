package com.example.domain;

import com.example.domain.model.MediaFilter;
import com.example.domain.model.MediaType;
import com.example.domain.model.VaultMediaItem;
import com.example.domain.model.VaultStorageStats;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Pure-Java media filtering, searching, and storage reporting utilities built
 * with the Java Streams API.
 */
public final class VaultAnalytics {

    private VaultAnalytics() {}

    /**
     * Computes aggregate item counts and byte totals from a list of vaulted items
     * using Java Streams.
     *
     * <p><b>Precondition:</b> {@code items} may be null or empty (treated as empty).</p>
     * <p><b>Postcondition:</b> {@code totalCount == photoCount + videoCount} and
     * {@code totalBytes >= 0}.</p>
     *
     * @param items list of vaulted media items
     * @return computed {@link VaultStorageStats} summary
     */
    public static VaultStorageStats computeStorageStats(List<VaultMediaItem> items) {
        if (items == null || items.isEmpty()) {
            return VaultStorageStats.empty();
        }
        List<VaultMediaItem> nonNull = items.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        int videoCount = (int) nonNull.stream()
                .filter(item -> item.mediaType == MediaType.VIDEO)
                .count();
        int photoCount = nonNull.size() - videoCount;
        long totalBytes = nonNull.stream()
                .mapToLong(item -> Math.max(0L, item.sizeBytes))
                .sum();

        VaultStorageStats stats = new VaultStorageStats(
                nonNull.size(),
                photoCount,
                videoCount,
                totalBytes
        );

        // Postconditions & class invariants
        assert stats.totalCount == stats.photoCount + stats.videoCount;
        assert stats.totalBytes >= 0L;
        return stats;
    }

    /**
     * Filters vaulted media items by {@link MediaFilter} and optional case-insensitive
     * filename query, returning newest items first via Java Streams.
     *
     * @param items  source list of vaulted media items
     * @param filter media type filter ({@code ALL}, {@code PHOTOS}, or {@code VIDEOS})
     * @param query  optional substring to match against {@code originalName}
     * @return filtered and sorted list of matching media items
     */
    public static List<VaultMediaItem> filterAndSearch(
            List<VaultMediaItem> items,
            MediaFilter filter,
            String query
    ) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        MediaFilter effectiveFilter = filter != null ? filter : MediaFilter.ALL;
        String normalizedQuery = query != null ? query.trim().toLowerCase(Locale.US) : "";

        return items.stream()
                .filter(Objects::nonNull)
                .filter(item -> matchesFilter(item, effectiveFilter))
                .filter(item -> normalizedQuery.isEmpty()
                        || (item.originalName != null
                        && item.originalName.toLowerCase(Locale.US).contains(normalizedQuery)))
                .sorted(Comparator.comparingLong((VaultMediaItem item) -> item.addedAtEpochMs).reversed())
                .collect(Collectors.toList());
    }

    private static boolean matchesFilter(VaultMediaItem item, MediaFilter filter) {
        if (filter == MediaFilter.PHOTOS) {
            return item.mediaType == MediaType.PHOTO;
        }
        if (filter == MediaFilter.VIDEOS) {
            return item.mediaType == MediaType.VIDEO;
        }
        return true;
    }
}
