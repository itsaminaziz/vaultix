# Code Specifications Evidence (`Phase A`)

Preconditions, postconditions, and invariants are documented in Javadoc and enforced directly in code via explicit guards and Java `assert` statements across critical core-logic methods.

| # | Class & Method | Preconditions | Postconditions & Invariants |
| :---: | :--- | :--- | :--- |
| 1 | `PinHasher.hashPattern(String pattern)` | `pattern` must pass `requireValidPattern(pattern)` (non-null, length `4..9`, unique digits `'1'..'9'`); otherwise throws `InvalidPatternException`. | Returned `HashedPattern` has non-empty Base64 `hashBase64` & `saltBase64`, `iterations > 0`, and `patternLength == pattern.length()`. Invariant: 16-byte random salt per hash & constant-time comparison. |
| 2 | `AttemptTracker.recordFailedAttempt(long nowEpochMs, boolean immediateIntruderCapture)` | `nowEpochMs >= 0`; otherwise throws `IllegalArgumentException`. (`ensureNotLockedOut` throws `VaultLockedException` when cooldown > 0.) | Persisted `failedAttempts` increments by exactly `+1` (`updated.failedAttempts == current.failedAttempts + 1`). Invariants: `failedAttempts > 0`, `lockoutDuration >= 0`, `lockoutTier` is monotonically non-decreasing until `resetOnUnlock()`. |
| 3 | `VaultFileStore.copyStreamVerified(InputStream inStream, File targetFile)` | `inStream != null` and `targetFile != null`; otherwise throws `VaultStorageException`. | Exact written byte count equals streamed byte count and `actualLength > 0` (`assert actualLength == totalCopied && actualLength > 0L`); partial/empty files are deleted immediately and `VaultStorageException` is thrown. |
| 4 | `VaultAnalytics.computeStorageStats(List<VaultMediaItem> items)` | `items` may be null or empty (safely mapped to `VaultStorageStats.empty()`). | `assert stats.totalCount == stats.photoCount + stats.videoCount` and `assert stats.totalBytes >= 0L`. |
| 5 | `Formatters.formatFileSize(long bytes)` | `bytes >= 0`; negative input throws `IllegalArgumentException`. | Returned formatted string (`B`/`KB`/`MB`/`GB`) is guaranteed non-null and non-empty (`assert formatted != null && !formatted.isEmpty()`). |

All five specifications are directly verified by automated JUnit tests in `PinHasherTest`, `AttemptTrackerTest`, `VaultFileStoreStreamTest`, `VaultAnalyticsTest`, and `FormattersTest`.
*Verified by:* Muhammad Saqib (@its-muhammad-saqib) — PinHasher, Pattern Lock, Decoy Mode & AttemptTracker specs reviewed.
