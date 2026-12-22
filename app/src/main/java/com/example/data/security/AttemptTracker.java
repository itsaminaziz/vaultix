package com.example.data.security;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.domain.exception.VaultLockedException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Tracks consecutive failed PIN attempts and escalating brute-force lockouts across app restarts.
 *
 * Rules:
 * - Intruder capture triggers starting at consecutive wrong attempt 2 (INTRUDER_CAPTURE_THRESHOLD)
 *   and on every subsequent wrong attempt until a correct PIN or a lockout occurs.
 * - Starting at 5 consecutive wrong attempts, escalating lockouts apply:
 *   Tier 1: 30 seconds -> Tier 2: 1 minute -> Tier 3+: 5 minutes.
 */
public class AttemptTracker {

    private static final Logger LOGGER = Logger.getLogger(AttemptTracker.class.getName());

    public static final int INTRUDER_CAPTURE_THRESHOLD = 2;
    public static final int LOCKOUT_START_ATTEMPTS = 5;

    public static final long LOCKOUT_TIER_1_MS = 30_000L;
    public static final long LOCKOUT_TIER_2_MS = 60_000L;
    public static final long LOCKOUT_TIER_3_MS = 300_000L;

    public static final class AttemptState {
        public final int failedAttempts;
        public final int lockoutTier;
        public final long lockoutUntilEpochMs;

        public AttemptState(int failedAttempts, int lockoutTier, long lockoutUntilEpochMs) {
            this.failedAttempts = failedAttempts;
            this.lockoutTier = lockoutTier;
            this.lockoutUntilEpochMs = lockoutUntilEpochMs;
        }
    }

    public static final class FailedAttemptOutcome {
        public final int attemptNumber;
        public final boolean shouldCaptureIntruder;
        public final long lockoutDurationMs;
        public final long lockoutUntilEpochMs;

        public FailedAttemptOutcome(
                int attemptNumber,
                boolean shouldCaptureIntruder,
                long lockoutDurationMs,
                long lockoutUntilEpochMs
        ) {
            this.attemptNumber = attemptNumber;
            this.shouldCaptureIntruder = shouldCaptureIntruder;
            this.lockoutDurationMs = lockoutDurationMs;
            this.lockoutUntilEpochMs = lockoutUntilEpochMs;
        }
    }

    public interface Storage {
        AttemptState read();
        void write(AttemptState state);
    }

    public static class PrefsStorage implements Storage {
        private static final String PREFS_NAME = "vaultix_attempt_tracker";
        private static final String KEY_ATTEMPTS = "failed_attempts";
        private static final String KEY_TIER = "lockout_tier";
        private static final String KEY_UNTIL = "lockout_until_ms";

        private final SharedPreferences prefs;

        public PrefsStorage(Context context) {
            this.prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }

        @Override
        public AttemptState read() {
            return new AttemptState(
                    prefs.getInt(KEY_ATTEMPTS, 0),
                    prefs.getInt(KEY_TIER, 0),
                    prefs.getLong(KEY_UNTIL, 0L)
            );
        }

        @Override
        public void write(AttemptState state) {
            prefs.edit()
                    .putInt(KEY_ATTEMPTS, state.failedAttempts)
                    .putInt(KEY_TIER, state.lockoutTier)
                    .putLong(KEY_UNTIL, state.lockoutUntilEpochMs)
                    .commit();
        }
    }

    private final Storage storage;

    public AttemptTracker(Storage storage) {
        this.storage = storage;
    }

    public AttemptState getCurrentState() {
        return storage.read();
    }

    public long getRemainingLockoutMs(long nowEpochMs) {
        AttemptState state = storage.read();
        return Math.max(0L, state.lockoutUntilEpochMs - nowEpochMs);
    }

    /**
     * Throws {@link VaultLockedException} if the vault is currently under an active cooldown.
     *
     * @param nowEpochMs current epoch timestamp in milliseconds
     * @throws VaultLockedException if remaining lockout duration is positive
     */
    public void ensureNotLockedOut(long nowEpochMs) {
        long remaining = getRemainingLockoutMs(nowEpochMs);
        if (remaining > 0L) {
            LOGGER.log(Level.WARNING, "Unlock blocked by active lockout ({0} ms remaining)", remaining);
            throw new VaultLockedException(
                    remaining,
                    "Vault is locked for another " + remaining + " ms"
            );
        }
    }

    public FailedAttemptOutcome recordFailedAttempt(long nowEpochMs) {
        return recordFailedAttempt(nowEpochMs, false);
    }

    /**
     * Records a failed unlock attempt. When {@code immediateIntruderCapture} is {@code true}
     * (e.g. an intruder joins/swipes nodes in a wrong pattern), intruder capture triggers
     * immediately on the very first attempt instead of waiting for threshold 2.
     *
     * <p><b>Precondition:</b> {@code nowEpochMs >= 0}.</p>
     * <p><b>Postcondition:</b> Persisted failed attempt count increments by exactly 1.</p>
     * <p><b>Invariant:</b> {@code failedAttempts >= 0} and {@code lockoutDuration >= 0}.</p>
     */
    public FailedAttemptOutcome recordFailedAttempt(
            long nowEpochMs,
            boolean immediateIntruderCapture
    ) {
        // Precondition
        if (nowEpochMs < 0L) {
            throw new IllegalArgumentException("Timestamp must be non-negative: " + nowEpochMs);
        }

        AttemptState current = storage.read();
        int nextAttempts = current.failedAttempts + 1;

        int nextTier = current.lockoutTier;
        long lockoutDuration = 0L;
        long lockoutUntil = 0L;

        if (nextAttempts >= LOCKOUT_START_ATTEMPTS) {
            nextTier = current.lockoutTier + 1;
            lockoutDuration = lockoutDurationForTier(nextTier);
            lockoutUntil = nowEpochMs + lockoutDuration;
            LOGGER.log(
                    Level.WARNING,
                    "Brute-force lockout tier {0} activated for {1} ms (attempt #{2})",
                    new Object[] { nextTier, lockoutDuration, nextAttempts }
            );
        }

        AttemptState updated = new AttemptState(nextAttempts, nextTier, lockoutUntil);
        storage.write(updated);

        // Postconditions and invariants
        assert updated.failedAttempts == current.failedAttempts + 1;
        assert updated.failedAttempts > 0;
        assert lockoutDuration >= 0L;
        assert updated.lockoutTier >= current.lockoutTier;

        boolean meetsThreshold = immediateIntruderCapture
                || nextAttempts >= INTRUDER_CAPTURE_THRESHOLD;
        boolean shouldCapture = meetsThreshold && lockoutDuration == 0L;
        return new FailedAttemptOutcome(nextAttempts, shouldCapture, lockoutDuration, lockoutUntil);
    }

    public void resetOnUnlock() {
        storage.write(new AttemptState(0, 0, 0L));
        LOGGER.log(Level.INFO, "Reset failed unlock attempts after successful authentication");
    }

    public static long lockoutDurationForTier(int tier) {
        if (tier <= 0) return 0L;
        if (tier == 1) return LOCKOUT_TIER_1_MS;
        if (tier == 2) return LOCKOUT_TIER_2_MS;
        return LOCKOUT_TIER_3_MS;
    }
}