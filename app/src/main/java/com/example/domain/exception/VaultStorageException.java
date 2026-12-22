package com.example.domain.exception;

/**
 * Checked exception indicating a failure while reading, writing, verifying,
 * or cleaning up files inside Vaultix's private internal storage sandbox.
 */
public class VaultStorageException extends Exception {

    /**
     * Creates a storage exception with a message.
     *
     * @param message diagnostic description of the storage error
     */
    public VaultStorageException(String message) {
        super(message);
    }

    /**
     * Creates a storage exception wrapping an underlying I/O cause.
     *
     * @param message diagnostic description of the storage error
     * @param cause   underlying exception
     */
    public VaultStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
