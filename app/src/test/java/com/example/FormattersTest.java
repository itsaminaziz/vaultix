package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import com.example.util.Formatters;
import org.junit.Test;

/**
 * Unit tests for {@link Formatters} covering boundary values, invalid byte preconditions,
 * duration formatting, and lockout countdown rounding.
 */
public class FormattersTest {

    @Test
    public void formatDuration_boundariesAndNegative_formatsCorrectly() {
        assertEquals("0:00", Formatters.formatDuration(-5_000L));
        assertEquals("0:00", Formatters.formatDuration(0L));
        assertEquals("0:09", Formatters.formatDuration(9_000L));
        assertEquals("1:05", Formatters.formatDuration(65_000L));
        assertEquals("1:01:01", Formatters.formatDuration(3_661_000L));
    }

    @Test
    public void formatFileSize_unitBoundaries_formatsB_KB_MB_GB() {
        assertEquals("0 B", Formatters.formatFileSize(0L));
        assertEquals("1023 B", Formatters.formatFileSize(1023L));
        assertEquals("1.0 KB", Formatters.formatFileSize(1024L));
        assertEquals("1.0 MB", Formatters.formatFileSize(1024L * 1024L));
        assertEquals("1.50 GB", Formatters.formatFileSize((long) (1.5 * 1024L * 1024L * 1024L)));
    }

    @Test
    public void formatFileSize_negativeBytes_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> Formatters.formatFileSize(-1L));
    }

    @Test
    public void formatCountdown_roundsUpPartialSeconds() {
        assertEquals("0:00", Formatters.formatCountdown(0L));
        assertEquals("0:01", Formatters.formatCountdown(1L));
        assertEquals("0:30", Formatters.formatCountdown(30_000L));
        assertEquals("1:01", Formatters.formatCountdown(60_001L));
    }

    @Test
    public void formatDateTime_validEpoch_returnsNonEmptyText() {
        String formatted = Formatters.formatDateTime(1_700_000_000_000L);
        assertFalse(formatted.trim().isEmpty());
    }
}
