# Vaultix — Offline Android Privacy Media Vault

![Android CI Build & Test](https://github.com/itsaminaziz/vaultix/actions/workflows/build.yml/badge.svg)

**Vaultix** (`com.vaultix.locker`) is a 100% offline Android privacy locker written in **Java 17** that hides personal photos and videos inside isolated app-private storage, protected by a **Tap-vs-Join Pattern Lock**, **Plausible Deniability (Decoy Mode)**, **Silent Intruder Capture**, and a **Frosted Liquid-Glass UI**.

---

## Core Features
- **Tap-vs-Join Pattern Security:**
  - **Tap dots** in sequence → opens the real private vault with green tick morph, unlock chime, and emerald reveal ripple.
  - **Join (drag) dots** in the correct sequence → opens an **Empty Decoy Vault** (hiding all media and sensitive Settings, leaving only Theme, Haptics, and Sound).
  - **Join dots** in a wrong sequence → silently captures a front-camera intruder photo on the **1st attempt**.
- **100% Offline Storage:** `android.permission.INTERNET` is explicitly stripped (`tools:node="remove"`) from `AndroidManifest.xml`.
- **One-Tap "Hide" Share Target:** Share photos/videos directly from Google Photos or Gallery to Vaultix's **"Hide"** target to copy them privately and delete originals.
- **Real-Time Frosted Glass & Themes:** Hardware Gaussian backdrop blur behind the dynamic `+ Add / Home` bottom dock and Settings header, plus circular wave transitions across Light, Pure-Black Dark, and System themes.

---

## Persistence & File Format
- **SQLite via Room (`VaultDatabase`):**
  - `vault_media`: Stores `id` (UUID), `original_name`, `mime_type`, `media_type` (`PHOTO`/`VIDEO`), `file_path`, `thumbnail_path`, `size_bytes`, `duration_ms`, and `added_at_epoch_ms`.
  - `intruder_captures`: Stores `id`, `photo_path`, `thumbnail_path`, `captured_at_epoch_ms`, `attempt_number`, and `seen`.
- **Private Internal Storage (`filesDir`):**
  - `filesDir/vault/<uuid>.<ext>` — original hidden media bytes (verified byte-for-byte via `VaultFileStore.copyStreamVerified`).
  - `filesDir/thumbs/<prefix>_<uuid>.webp` — compact ~400 px WebP thumbnails.
  - `filesDir/intruders/<uuid>.jpg` — rotated front-camera intruder captures.
  - Every directory includes a `.nomedia` file and `android:allowBackup="false"`.

---

## How to Build, Test & Run
1. Open the project in **Android Studio** (Java 17 source compatibility, Android SDK 26–36).
2. Run unit tests & generate the JaCoCo coverage report:
   ```bash
   ./gradlew :app:testDebugUnitTest \
     --tests com.example.PinHasherTest \
     --tests com.example.AttemptTrackerTest \
     --tests com.example.VaultAnalyticsTest \
     --tests com.example.FormattersTest \
     --tests com.example.VaultFileStoreStreamTest \
     :app:jacocoCoreLogicReport
   ```
3. Build the installable Debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Team Members (SE 321 — Software Construction & Development)
- **Muhammad Amin Aziz** ([@itsaminaziz](https://github.com/itsaminaziz)) — Silent Intruder Capture, Camera Subsystem & Unlock Captures Gallery.
- **Muhammad Saqib** ([@its-muhammad-saqib](https://github.com/its-muhammad-saqib)) — Pin Hasher, Tap-vs-Join Pattern Lock, Decoy Mode, Change Pattern & Lockout Security.
- **Muhammad Ahsan Khan** ([@Muhammad-Ahsan-Khan](https://github.com/Muhammad-Ahsan-Khan)) — Media Handling, Private File Store, Room Database, Gallery **"Hide"** Share Target & Vault UI.
- **Awais Khan** ([@Awaiskhanbabuzai](https://github.com/Awaiskhanbabuzai)) — JUnit 4 Testing, JaCoCo Coverage, Refactoring, GitHub Actions CI & Documentation.

---

## Project Documentation (`docs/` & Reports)
- [Design Patterns](docs/patterns.md) | [Code Specifications](docs/specifications.md) | [Error Handling & Logging](docs/error-handling.md) | [Concurrency & Thread Safety](docs/concurrency.md)
- [Test Plan](docs/test-plan.md) | [Coverage Report (JaCoCo — 98.73% Line)](docs/coverage/index.html) | [Defect Log](docs/defects.md) | [Refactoring Report](docs/refactoring-report.md) | [Static Analysis Summary](docs/quality/static-analysis-summary.md) | [User Guide](docs/user-guide.md)
- [Changelog (v1.0.0)](CHANGELOG.md) | [Complete SCD Final Report (Word)](Vaultix_SCD_Complete_Project_Report.docx)
