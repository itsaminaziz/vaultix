package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.data.security.AttemptTracker;
import com.example.domain.exception.VaultLockedException;
import org.junit.Test;

/**
 * Unit tests for {@link AttemptTracker} covering equivalence partitions, lockout boundaries,
 * restart persistence, precondition checks, and {@link VaultLockedException}.
 */
public class AttemptTrackerTest {

    private static class InMemoryStorage implements AttemptTracker.Storage {
        private AttemptTracker.AttemptState state = new AttemptTracker.AttemptState(0, 0, 0L);

        @Override
        public AttemptTracker.AttemptState read() {
            return state;
        }

        @Override
        public void write(AttemptTracker.AttemptState state) {
            this.state = state;
        }
    }

    @Test
    public void recordFailedAttempt_thresholdTwoToFive_capturesUntilLockout() {
        InMemoryStorage storage = new InMemoryStorage();
        AttemptTracker tracker = new AttemptTracker(storage);
        long now = 1_000_000L;

        // Attempt 1: below threshold
        AttemptTracker.FailedAttemptOutcome o1 = tracker.recordFailedAttempt(now);
        assertEquals(1, o1.attemptNumber);
        assertFalse(o1.shouldCaptureIntruder);
        assertEquals(0L, o1.lockoutDurationMs);

        // Attempts 2, 3, 4: capture silently, no lockout yet
        for (int expected = 2; expected <= 4; expected++) {
            AttemptTracker.FailedAttemptOutcome outcome = tracker.recordFailedAttempt(now);
            assertEquals(expected, outcome.attemptNumber);
            assertTrue(outcome.shouldCaptureIntruder);
            assertEquals(0L, outcome.lockoutDurationMs);
        }

        // Attempt 5: Tier 1 lockout (30s)
        AttemptTracker.FailedAttemptOutcome o5 = tracker.recordFailedAttempt(now);
        assertEquals(5, o5.attemptNumber);
        assertFalse(o5.shouldCaptureIntruder);
        assertEquals(AttemptTracker.LOCKOUT_TIER_1_MS, o5.lockoutDurationMs);
        assertEquals(AttemptTracker.LOCKOUT_TIER_1_MS, tracker.getRemainingLockoutMs(now));
    }

    @Test
    public void recordFailedAttempt_acrossRestarts_escalatesTiersAndResetsOnUnlock() {
        InMemoryStorage sharedStorage = new InMemoryStorage();
        AttemptTracker trackerBeforeRestart = new AttemptTracker(sharedStorage);
        long t0 = 5_000_000L;

        for (int i = 0; i < 5; i++) {
            trackerBeforeRestart.recordFailedAttempt(t0);
        }

        // Simulate app restart with a fresh AttemptTracker reading persisted storage
        AttemptTracker trackerAfterRestart = new AttemptTracker(sharedStorage);
        assertEquals(20_000L, trackerAfterRestart.getRemainingLockoutMs(t0 + 10_000L));

        // Attempt 6 after Tier 1 expires -> Tier 2 (1 minute)
        long t1 = t0 + 35_000L;
        AttemptTracker.FailedAttemptOutcome o6 = trackerAfterRestart.recordFailedAttempt(t1);
        assertEquals(AttemptTracker.LOCKOUT_TIER_2_MS, o6.lockoutDurationMs);

        // Attempt 7 after Tier 2 expires -> Tier 3 (5 minutes)
        long t2 = t1 + 65_000L;
        AttemptTracker.FailedAttemptOutcome o7 = trackerAfterRestart.recordFailedAttempt(t2);
        assertEquals(AttemptTracker.LOCKOUT_TIER_3_MS, o7.lockoutDurationMs);

        // Attempt 8 -> stays at max Tier 3 (5 minutes)
        long t3 = t2 + 305_000L;
        AttemptTracker.FailedAttemptOutcome o8 = trackerAfterRestart.recordFailedAttempt(t3);
        assertEquals(AttemptTracker.LOCKOUT_TIER_3_MS, o8.lockoutDurationMs);

        // Correct pattern resets attempts and lockout completely
        trackerAfterRestart.resetOnUnlock();
        assertEquals(0, trackerAfterRestart.getCurrentState().failedAttempts);
        assertEquals(0L, trackerAfterRestart.getRemainingLockoutMs(t3));
    }

    @Test
    public void recordFailedAttempt_joinedWrongPattern_capturesImmediatelyOnFirstAttempt() {
        InMemoryStorage storage = new InMemoryStorage();
        AttemptTracker tracker = new AttemptTracker(storage);

        AttemptTracker.FailedAttemptOutcome firstJoinedAttempt =
                tracker.recordFailedAttempt(2_000_000L, true);
        assertEquals(1, firstJoinedAttempt.attemptNumber);
        assertTrue(firstJoinedAttempt.shouldCaptureIntruder);
        assertEquals(0L, firstJoinedAttempt.lockoutDurationMs);
    }

    @Test
    public void ensureNotLockedOut_whenLocked_throwsVaultLockedException() {
        InMemoryStorage storage = new InMemoryStorage();
        AttemptTracker tracker = new AttemptTracker(storage);
        long now = 10_000L;

        // No lockout initially
        tracker.ensureNotLockedOut(now);

        for (int i = 0; i < AttemptTracker.LOCKOUT_START_ATTEMPTS; i++) {
            tracker.recordFailedAttempt(now);
        }

        VaultLockedException ex = assertThrows(
                VaultLockedException.class,
                () -> tracker.ensureNotLockedOut(now + 5_000L)
        );
        assertEquals(25_000L, ex.getRemainingLockoutMs());

        // Once lockout expires, ensureNotLockedOut succeeds
        tracker.ensureNotLockedOut(now + AttemptTracker.LOCKOUT_TIER_1_MS);
    }

    @Test
    public void recordFailedAttempt_negativeTimestamp_throwsIllegalArgumentException() {
        AttemptTracker tracker = new AttemptTracker(new InMemoryStorage());
        assertThrows(IllegalArgumentException.class, () -> tracker.recordFailedAttempt(-1L, false));
    }

    @Test
    public void lockoutDurationForTier_allBoundaryValues_returnsExpectedDurations() {
        assertEquals(0L, AttemptTracker.lockoutDurationForTier(-1));
        assertEquals(0L, AttemptTracker.lockoutDurationForTier(0));
        assertEquals(AttemptTracker.LOCKOUT_TIER_1_MS, AttemptTracker.lockoutDurationForTier(1));
        assertEquals(AttemptTracker.LOCKOUT_TIER_2_MS, AttemptTracker.lockoutDurationForTier(2));
        assertEquals(AttemptTracker.LOCKOUT_TIER_3_MS, AttemptTracker.lockoutDurationForTier(3));
        assertEquals(AttemptTracker.LOCKOUT_TIER_3_MS, AttemptTracker.lockoutDurationForTier(10));
    }
}
