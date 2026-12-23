# Test Plan — Partitions, Boundaries & Coverage (`Phase B`)

## 1. Test Framework & Execution
- **Framework:** JUnit 4 (`src/test/java/com/example/`) + JaCoCo `0.8.12` (`:app:jacocoCoreLogicReport`).
- **Naming Convention:** `method_condition_expectedResult`.
- **Total Passing Core Unit Tests:** **24 passed, 0 failed, 0 skipped**.
- **Measured JaCoCo Core Logic Coverage (`docs/coverage/index.html`):**
  - **Line Coverage:** **98.73%** (`310 / 314` lines — target: >= 70%)
  - **Instruction Coverage:** **95.26%** (`1467 / 1540`)
  - **Branch Coverage:** **80.59%** (`137 / 170`)
  - **Method Coverage:** **100.0%** (`60 / 60`)

## 2. Equivalence Partitions & Boundary Values

| Component / Method | Valid Partition | Invalid Partition | Boundary Values Tested |
| :--- | :--- | :--- | :--- |
| `PinHasher.validatePattern` | 4–9 unique nodes `'1'..'9'` | `null`, length `< 4`, length `> 9`, `'0'`/non-digit, duplicates | Lengths `0, 3, 4, 9, 10`; `'0'`, `'1'`, `'9'`, `'a'` |
| `PinHasher.expandCollinearPattern` | 2–9 valid grid nodes | `null`, 1-node string, invalid `'0'` node | `"1397" -> "1236987"`, `"19" -> "159"`, `null`, `"1"` |
| `AttemptTracker.recordFailedAttempt` | `nowEpochMs >= 0`, `attempts >= 0` | `nowEpochMs < 0` (`IllegalArgumentException`) | Attempt `1` (no capture), `2..4` (capture), `5` (Tier 1 30s), `6` (Tier 2 60s), `7+` (Tier 3 300s), joined attempt `1` (immediate capture) |
| `AttemptTracker.ensureNotLockedOut` | Remaining lockout `== 0` | Remaining lockout `> 0` (`VaultLockedException`) | `now + 5s` (locked), `now + 30s` (exact expiry boundary) |
| `Formatters.formatFileSize` | `bytes >= 0` | `bytes < 0` (`IllegalArgumentException`) | `-1`, `0 B`, `1023 B`, `1024 B (1.0 KB)`, `1 MB`, `1.50 GB` |
| `Formatters.formatDuration` / `formatCountdown` | `ms >= 0` | Negative ms (clamped to `0:00`) | `-5000`, `0`, `1 ms -> 0:01`, `9000`, `60001 -> 1:01`, `3661000 -> 1:01:01` |
| `VaultFileStore.copyStreamVerified` | Non-empty `InputStream` + writable `File` | `null` stream, `null` target, 0-byte stream (`VaultStorageException`) | `0` bytes (throws & deletes file), `27` bytes (exact match) |
| `VaultAnalytics.computeStorageStats` & `filterAndSearch` | Mixed photo/video lists, `ALL`/`PHOTOS`/`VIDEOS` | `null` list, empty list, `null` elements, negative item size | `0` items, mixed list with `null` element & `-50` byte item |

## 3. Black-Box & White-Box Test Suites
- **`PinHasherTest` (6 tests):** Black-box requirement validation + white-box branches for PBKDF2, fast SHA-256, malformed Base64 decode, collinear midpoints, and constant-time equality.
- **`AttemptTrackerTest` (6 tests):** Restart persistence via `InMemoryStorage`, immediate intruder capture on wrong joined swipe, tier escalation, `VaultLockedException`, and negative timestamp precondition.
- **`VaultAnalyticsTest` (4 tests):** Java Streams aggregation, filtering, case-insensitive search, newest-first sorting, and domain model invariants.
- **`FormattersTest` (5 tests):** All unit thresholds (`B`, `KB`, `MB`, `GB`), countdown ceiling rounding, and negative precondition exception.
- **`VaultFileStoreStreamTest` (3 tests):** JUnit `TemporaryFolder` verified file copy and cleanup on `VaultStorageException`.

## 4. Test-First Workflow Examples (for Git Commit History)
1. **Immediate Intruder Capture on First Joined Wrong Attempt:** Write `recordFailedAttempt_joinedWrongPattern_capturesImmediatelyOnFirstAttempt` (`test:`) → add `immediateIntruderCapture` flag in `AttemptTracker` (`feat:`) → refactor lockout tier checks (`refactor:`).
2. **Custom Pattern Validation Exception:** Write `requireValidPattern_invalidPattern_throwsInvalidPatternException` (`test:`) → add `InvalidPatternException` & `requireValidPattern` (`feat:`).
3. **Byte-Verified Vault Stream Copy:** Write `copyStreamVerified_emptyStream_deletesTargetAndThrowsVaultStorageException` (`test:`) → extract `VaultFileStore.copyStreamVerified` (`feat:`).




*verified by:* Awais khan (@Awaiskhanbabuzai) - 24 JUnit 4 unit tests, boundary values & 98.73% jaCoCo coverage reviewed.
