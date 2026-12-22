# Changelog

All notable changes to **Vaultix** are documented in this file following [Semantic Versioning](https://semver.org/).

## [1.0.0] - 2026-12-22

### Added
- **Tap-vs-Join 3x3 Pattern Lock:** Tapping dots opens the real vault; joining the correct dots opens an empty Decoy Vault with sanitized appearance-only Settings; joining a wrong pattern captures an intruder photo immediately on attempt 1.
- **Silent Intruder Capture:** Headless front-camera capture via CameraX/Camera2 with EXIF orientation normalization and **Unlock Captures** review gallery.
- **Offline Private Media Vault:** Room database (`vault_media` & `intruder_captures`) + isolated internal storage (`filesDir/vault`, `thumbs`, `intruders`) with `.nomedia` markers and stripped `INTERNET` permission.
- **Direct "Hide" Share Target (`HideShareActivity`):** Hide single or multiple images/videos directly from Google Photos or Gallery and delete originals via Android Scoped Storage consent APIs.
- **Liquid-Glass UI & Sensory Feedback:** Real-time frosted Gaussian backdrop blur on the floating bottom dock (dynamic `+ Add` ↔ `Home`) and Settings top bar, circular theme/unlock reveal waves, SoundPool audio effects (`Success` & `Delete`), and tactile haptics.
- **Engineering & Quality Compliance:** Custom domain exceptions (`InvalidPatternException`, `VaultLockedException`, `VaultStorageException`), explicit method specifications (`preconditions`/`postconditions`/`invariants`), `java.util.logging` instrumentation, Java Streams analytics (`VaultAnalytics`), JaCoCo coverage (`98.73%` core line coverage), and GitHub Actions CI pipeline.

### Fixed
- Resolved background crash when sharing media from Google Photos while `MainActivity` was minimized (`ProcessLifecycleOwner` replaced with Activity-scoped `onStart`/`onStop` and `FragmentManager.isStateSaved()` guards + isolated `HideShareActivity` `taskAffinity`).
- Eliminated perceptible unlock verification delay via salted SHA-256 fast verifiers (~0.03 ms).
- Unified horizontal slide transitions across Home, Settings, Change Pattern, Unlock Captures, and Media Picker.
- Restricted Settings options in Decoy Mode to Theme, Haptic Feedback, and Sound Effects only.
