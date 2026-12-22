# Code Smell & Refactoring Report (`Phase C`)

All refactorings were performed **after** core tests were green, in small safe steps, verifying all 24 JUnit tests remained passing after every change.

---

## 1. Before vs. After Quality Metrics

| Metric | Before Refactoring | After Refactoring | Improvement |
| :--- | :---: | :---: | :---: |
| **Empty `catch` blocks in `app/src/main/java`** | `28` | `0` | `-100%` (all logged via `java.util.logging`) |
| **Magic numbers in `Formatters.java`** | `7` unexplained literals | `0` (5 named constants) | `-100%` |
| **Duplicated media-stat loop / imperative mapping in `VaultRepository.java`** | `22` lines inline loop | `5` lines delegating to `VaultAnalytics` Stream | `-77%` lines, reusable & unit-tested |
| **`VaultFileStore.copyFromUriVerified` method length** | `47` lines (mixed Android URI + raw stream I/O) | `24` lines (extracted `copyStreamVerified`) | `-49%` length, pure-JVM testable |
| **Unit test count (core logic)** | `3` tests (`AttemptTrackerTest` only) | `24` tests across 5 test classes | `+700%` |
| **Core logic line coverage (JaCoCo)** | `~14%` (only `AttemptTracker`) | **`98.73%`** (`310 / 314` lines) | `+84.7%` |

---

## 2. Identified Code Smells & Refactorings

### Smell 1 — Magic Numbers (`Formatters.java`)
- **Location:** `app/src/main/java/com/example/util/Formatters.java` (`formatDuration`, `formatFileSize`, `formatCountdown`)
- **Problem:** Hardcoded numeric literals (`1000L`, `3600L`, `60L`, `1024L`, `1024.0`, `999L`) were repeated across formatting methods without clear semantic names, and negative byte inputs silently produced invalid output (`"-1 B"`).
- **Technique Used:** *Replace Magic Number with Symbolic Constant* + *Guard Clause Precondition*.
- **Before:**
  ```java
  public static String formatFileSize(long bytes) {
      if (bytes < 1024L) return bytes + " B";
      double kb = bytes / 1024.0;
      if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb);
      ...
  }
  ```
- **After:**
  ```java
  private static final long BYTES_PER_UNIT = 1_024L;
  private static final double BYTES_PER_UNIT_DOUBLE = 1_024.0;

  public static String formatFileSize(long bytes) {
      if (bytes < 0L) throw new IllegalArgumentException("Byte size must be non-negative: " + bytes);
      if (bytes < BYTES_PER_UNIT) formatted = bytes + " B";
      else { double kb = bytes / BYTES_PER_UNIT_DOUBLE; ... }
  }
  ```

### Smell 2 — Long Method & Mixed Responsibilities (`VaultFileStore.copyFromUriVerified`)
- **Location:** `app/src/main/java/com/example/data/storage/VaultFileStore.java#copyFromUriVerified`
- **Problem:** A 47-line method coupled Android `ContentResolver` lookup directly with 64 KB buffered stream writing, descriptor syncing, byte verification, and cleanup—making the core byte-verification logic untestable on a pure JVM and silently returning `null` on I/O failure.
- **Technique Used:** *Extract Method* (`copyStreamVerified`) + *Introduce Custom Checked Exception* (`VaultStorageException`).
- **Before:**
  ```java
  try (InputStream inStream = contentResolver.openInputStream(sourceUri)) {
      // 35 lines of inline buffer loop, flush, sync, length verification, delete...
  } catch (Exception e) {
      targetFile.delete();
      return null;
  }
  ```
- **After:**
  ```java
  public static long copyStreamVerified(InputStream inStream, File targetFile) throws VaultStorageException {
      if (inStream == null || targetFile == null)
          throw new VaultStorageException("Source stream and target file must not be null");
      // Verified buffered write, sync, and exact-length invariant check
  }
  ```

### Smell 3 — Swallowed Exceptions / Empty `catch` Blocks (Cross-Cutting)
- **Location:** `VaultFileStore.java`, `MediaRestorer.java`, `PinRepository.java`, `DeviceMediaSource.java`, `ThumbnailGenerator.java`, `ThumbnailLoader.java`, `IntruderCaptureManager.java`, `SfxManager.java`, `ViewerFragment.java`
- **Problem:** 28 empty `catch (Exception ignored) {}` blocks hid runtime errors and discarded thread interrupt flags (`InterruptedException`).
- **Technique Used:** *Replace Empty Catch with Structured `java.util.logging.Logger`* + *Restore Interrupt Status*.
- **Before:**
  ```java
  } catch (InterruptedException ignored) {
  }
  ```
- **After:**
  ```java
  } catch (InterruptedException ie) {
      Thread.currentThread().interrupt();
      Logger.getLogger(TAG).log(Level.WARNING, "Interrupted during file image capture", ie);
  }
  ```

### Smell 4 — Imperative Aggregation Logic Coupled to Android `LiveData` (`VaultRepository.observeStorageStats`)
- **Location:** `app/src/main/java/com/example/data/repository/VaultRepository.java#observeStorageStats`
- **Problem:** Storage count and byte summation loops were embedded inside Room/Android `Transformations.map(...)` callbacks, preventing pure-Java reuse and unit testing.
- **Technique Used:** *Extract Class* (`VaultAnalytics`) + *Replace Imperative Loop with Java Streams Pipeline*.
- **After:** `VaultRepository.observeStorageStats()` maps entities via `.stream().map(MediaItemEntity::toDomain)` and delegates to `VaultAnalytics.computeStorageStats(domainItems)` (100% line-covered in `VaultAnalyticsTest`).
