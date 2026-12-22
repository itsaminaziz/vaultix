# Design Patterns Documentation (`Phase A`)

Vaultix applies real, problem-driven design patterns across all three Gang of Four categories (Creational, Structural, Behavioral) plus an Observer-based MVVM/MVC UI separation.

## Pattern Documentation Table

| Pattern | Category | Classes Involved | Problem It Solves in Vaultix |
| :--- | :--- | :--- | :--- |
| **Singleton** | Creational | `VaultDatabase`, `SfxManager`, `AppContainer` | Guarantees a single Room SQLite connection pool, single RAM-preloaded `SoundPool` instance, and shared lazy application dependencies across Activities and background executors. |
| **Factory Method** | Creational | `ViewerFragment.newInstance(...)`, `VaultStorageStats.empty()`, `ImportState.idle()` | Encapsulates valid object construction and safe `Fragment` argument bundling without exposing bundle keys or invalid intermediate states. |
| **Adapter** | Structural | `VaultGridAdapter`, `DeviceMediaAdapter`, `ViewerPagerAdapter`, `IntruderCaptureAdapter`, `DeviceMediaSource` | Translates domain media/capture models and heterogeneous Android `ContentResolver` / Google Photos URIs into uniform `RecyclerView` / `ViewPager2` and `DeviceMediaItem` interfaces. |
| **Facade** | Structural | `VaultRepository`, `GlassDialogHelper`, `GlassBounceHelper` | Provides a single cohesive API over Room DAOs, `VaultFileStore`, `ThumbnailGenerator`, `MediaRestorer`, and decoy-mode stream switching so UI classes stay thin and decoupled. |
| **Observer** | Behavioral | `VaultRepository` (`LiveData`), `SettingsRepository` (`LiveData`), `VaultViewModel`, `VaultFragment`, `SettingsFragment`, `MainActivity` | Automatically updates the Vault grid, storage stats, unseen intruder badges, `FLAG_SECURE`, and Decoy Settings visibility whenever underlying data or decoy state changes (MVC/MVVM reactive UI). |
| **Strategy / Callback** | Behavioral | `AttemptTracker.Storage` (`PrefsStorage` vs `InMemoryStorage`), `PatternLockView.OnPatternListener`, `VaultNavigator` | Decouples persistence storage from brute-force lockout rules (enabling pure JVM unit testing without Android `SharedPreferences`) and separates Fragment UI gestures from host navigation. |
