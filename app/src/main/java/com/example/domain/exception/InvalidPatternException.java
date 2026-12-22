package com.example.domain.exception;

import com.example.data.security.PinHasher;

/**
 * Thrown when a user-provided 3x3 pattern fails validation preconditions
 * (too short/long, out-of-range node indices, or duplicate nodes).
 */
public class InvalidPatternException extends IllegalArgumentException {

    private final PinHasher.PatternValidationError reason;

    /**
     * Creates an exception describing why pattern validation failed.
     *
     * @param reason  the validation error category
     * @param message human-readable diagnostic message
     */
    public InvalidPatternException(PinHasher.PatternValidationError reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** Returns the structured validation error reason. */
    public PinHasher.PatternValidationError getReason() {
        return reason;
    }
}
