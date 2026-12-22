package com.example.domain.exception;

/**
 * Thrown when an unlock or security-sensitive action is attempted while the vault
 * is under an active brute-force cooldown lockout.
 */
public class VaultLockedException extends IllegalStateException {

    private final long remainingLockoutMs;

    /**
     * Creates a lockout exception with the remaining cooldown duration.
     *
     * @param remainingLockoutMs positive remaining lockout duration in milliseconds
     * @param message            human-readable diagnostic message
     */
    public VaultLockedException(long remainingLockoutMs, String message) {
        super(message);
        this.remainingLockoutMs = Math.max(0L, remainingLockoutMs);
    }

    /** Returns the remaining lockout duration in milliseconds. */
    public long getRemainingLockoutMs() {
        return remainingLockoutMs;
    }
}
