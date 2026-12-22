# Error Handling & Logging Note (`Phase A`)

## 1. Custom Domain Exceptions (`com.example.domain.exception`)
1. **`InvalidPatternException`** (extends `IllegalArgumentException`):
   - Thrown by `PinHasher.requireValidPattern(...)` and `PinHasher.hashFast(...)` when a pattern violates length (`4..9`), range (`'1'..'9'`), or unique-node preconditions.
   - Carries the structured `PinHasher.PatternValidationError` reason so callers and tests can inspect exact failure causes.
2. **`VaultLockedException`** (extends `IllegalStateException`):
   - Thrown by `AttemptTracker.ensureNotLockedOut(long nowEpochMs)` whenever a protected unlock attempt occurs during an active brute-force cooldown.
   - Exposes `getRemainingLockoutMs()` for UI countdowns and unit-test assertions.
3. **`VaultStorageException`** (extends `Exception` — checked exception):
   - Thrown by `VaultFileStore.copyStreamVerified(InputStream, File)` if an input stream is null, empty, fails during disk write, or fails byte-length verification.
   - Guarantees partial or corrupted files are deleted before propagating the error.

## 2. Structured Logging (`java.util.logging.Logger`)
- Vaultix uses `java.util.logging.Logger` (with zero `System.out.println` logging) across core security, storage, media, camera, and audio classes (`PinHasher`, `PinRepository`, `AttemptTracker`, `VaultFileStore`, `MediaRestorer`, `DeviceMediaSource`, `ThumbnailGenerator`, `ThumbnailLoader`, `IntruderCaptureManager`, `SfxManager`, `ViewerFragment`).
- **Levels Used:**
  - `Level.INFO`: Normal audit milestones (pattern hash derived, unlock attempt counter reset, verified vault copy completed).
  - `Level.WARNING`: Recoverable faults (invalid pattern rejected, brute-force lockout activated, fallback thumbnail/EXIF/MediaStore lookup, interrupted camera wait).
  - `Level.SEVERE`: Critical I/O or persistence failures (vault copy failure in `VaultFileStore`, restore failure in `MediaRestorer`, fallback intruder DB error in `IntruderCaptureManager`).
- **Zero Empty `catch` Blocks:** Every `catch` block across `app/src/main/java` either handles the condition, restores interrupt status (`Thread.currentThread().interrupt()`), logs at `WARNING`/`SEVERE`, or rethrows a typed domain exception.
