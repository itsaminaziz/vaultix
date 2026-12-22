package com.example.util;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Stateless formatting utilities for media durations, byte sizes, dates, and lockout countdowns.
 */
public final class Formatters {

    private static final long MS_PER_SECOND = 1_000L;
    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3_600L;
    private static final long BYTES_PER_UNIT = 1_024L;
    private static final double BYTES_PER_UNIT_DOUBLE = 1_024.0;

    private Formatters() {}

    /**
     * Formats a media duration in milliseconds as {@code m:ss} or {@code h:mm:ss}.
     *
     * @param durationMs duration in milliseconds (negative values clamp to {@code 0:00})
     * @return formatted duration string
     */
    public static String formatDuration(long durationMs) {
        long totalSeconds = Math.max(0L, durationMs / MS_PER_SECOND);
        long hours = totalSeconds / SECONDS_PER_HOUR;
        long minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE;
        long seconds = totalSeconds % SECONDS_PER_MINUTE;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    /**
     * Formats a non-negative byte size into human-readable B, KB, MB, or GB units.
     *
     * <p><b>Precondition:</b> {@code bytes >= 0}.</p>
     * <p><b>Postcondition:</b> Returned label is non-null and non-empty.</p>
     *
     * @param bytes non-negative byte count
     * @return formatted size label
     * @throws IllegalArgumentException if {@code bytes < 0}
     */
    public static String formatFileSize(long bytes) {
        // Precondition
        if (bytes < 0L) {
            throw new IllegalArgumentException("Byte size must be non-negative: " + bytes);
        }

        String formatted;
        if (bytes < BYTES_PER_UNIT) {
            formatted = bytes + " B";
        } else {
            double kb = bytes / BYTES_PER_UNIT_DOUBLE;
            if (kb < BYTES_PER_UNIT_DOUBLE) {
                formatted = String.format(Locale.US, "%.1f KB", kb);
            } else {
                double mb = kb / BYTES_PER_UNIT_DOUBLE;
                if (mb < BYTES_PER_UNIT_DOUBLE) {
                    formatted = String.format(Locale.US, "%.1f MB", mb);
                } else {
                    double gb = mb / BYTES_PER_UNIT_DOUBLE;
                    formatted = String.format(Locale.US, "%.2f GB", gb);
                }
            }
        }

        // Postcondition
        assert formatted != null && !formatted.isEmpty();
        return formatted;
    }

    /** Formats an epoch timestamp into the device's medium date and short time format. */
    public static String formatDateTime(long epochMs) {
        DateFormat formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        return formatter.format(new Date(epochMs));
    }

    /** Formats a remaining lockout countdown in milliseconds rounded up to whole seconds. */
    public static String formatCountdown(long remainingMs) {
        long totalSeconds = Math.max(0L, (remainingMs + MS_PER_SECOND - 1L) / MS_PER_SECOND);
        long minutes = totalSeconds / SECONDS_PER_MINUTE;
        long seconds = totalSeconds % SECONDS_PER_MINUTE;
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }
}
