# Concurrency & Thread-Safety Description (`Phase A`)

Vaultix executes cryptographic derivation, file I/O, thumbnail decoding, and headless camera captures off the Android main UI thread so scrolling and unlock animations stay smooth at 60–120 FPS without ANRs.

## Concurrent Features Implemented
1. **Dedicated Executor Pools (`AppContainer`, `IntruderCaptureManager`, `ThumbnailLoader`, `SfxManager`):**
   - `ioExecutor` (fixed thread pool): Handles verified 64 KB buffered vault copies, Room DB inserts/deletes, and gallery restores.
   - `cryptoExecutor` (single-thread executor): Serializes PBKDF2 pattern hashing and SharedPreferences writes off the main thread.
   - `captureOrchestrator` (single-thread) + `cameraCallbackExecutor` (separate pool) in `IntruderCaptureManager`: Strictly separates capture request queuing from CameraX callback execution, preventing single-thread latch deadlocks.
   - `decodeExecutor` in `ThumbnailLoader`: Asynchronously decodes downsampled bitmaps into an `LruCache`.

## How Race Conditions Are Prevented
- **Double-Checked Locking Singletons:** `VaultDatabase`, `SfxManager`, and lazy providers in `AppContainer` guard initialization with `volatile` fields and `synchronized` blocks so concurrent threads never construct duplicate DB or `SoundPool` instances.
- **Atomic State Flags & Latches:** `IntruderCaptureManager` uses `AtomicBoolean`, `AtomicReference`, and bounded `CountDownLatch.await(...)` (with `Thread.currentThread().interrupt()` restoration on `InterruptedException`) to coordinate asynchronous CameraX capture completion and immediate `unbindAll()` cleanup safely.
- **Synchronized Accumulators in `HideShareActivity`:** Shared deletion-failure lists mutated across IO worker threads and main-thread Activity Result callbacks are guarded by `synchronized (activeDeleteFailedAccumulator)` blocks.
- **Immutable Domain Snapshots & Main-Thread UI Dispatch:** Models (`VaultMediaItem`, `VaultStorageStats`, `ImportState`, `HashedPattern`) are `final` immutable value objects; worker threads publish updates exclusively via `Handler(Looper.getMainLooper())` or `MutableLiveData.postValue(...)`.
