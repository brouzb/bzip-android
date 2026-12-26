# bzip for Android

Minimalist, fast, **100% offline** archive manager for Android 10+ (`arm64-v8a`), built with Kotlin, Jetpack Compose (Material 3), and a native **7-Zip 26.06** C++ NDK engine (`16 KB` page-aligned). Companion to [bzip for Windows](https://github.com/brouzb/bzip).

No ads. No telemetry. No `INTERNET` permission.

## Download

Get the latest signed release APK (`arm64-v8a`, Android 10+, ~4.2 MB) and `SHA256SUMS.txt` from **[GitHub Releases](https://github.com/brouzb/bzip-android/releases/latest)**.

## Features

- **Native 7-Zip 26.06 Engine (JNI / NDK r28):**
  - Read and extract `.zip`, `.7z` (including Solid & encrypted headers), `.rar` (including RAR5 & multi-volume `.part*.rar` / `.r00`), `.tar`, `.gz`, `.bz2`, `.xz`, `.zst`, and split `.001` archives.
  - Create `.zip` (WinZip AES-256 + UTF-8 filenames) and `.7z` (AES-256 + encrypted headers).
  - Open nested archives (such as `.tar` inside `.tar.gz`/`.tar.xz` or archives inside `.zip`) directly in place.
- **Smart Password Vault v2 (Android Keystore AES-256-GCM):**
  - Frequency-ranked local vault (`UseCount`, `LastUsedUtc`) with manual password preservation even at `UseCount = 0`.
  - Automatic two-tier password solver (user vault first, followed by 30 built-in common passwords with zero duplicates and configurable timeout).
  - Frictionless password entry (Show Password ON by default, inline retry without dismissing the dialog) and one-tap **Active Password Bar** copy.
- **3-Option Smart Export:**
  - Extract to sibling `<ArchiveName>/` folder (auto-cleans `.part1.rar`, `.tar.gz`, and `.7z.001`).
  - Extract next to the original archive.
  - Choose folder in storage — opens directly at your last saved path with full folder navigation, new folder creation, and instant **Open** jump after extraction.
- **Zero-Cache Direct Video & File Playback:**
  - Tap any file or video inside an archive to open directly in VLC, MX Player, or system apps (`Open` / `Open With…`) using seekable isolated preview extraction and exact MIME + magic-byte detection.
  - 3-layer automatic cleanup (`ON_RESUME` instant purge, native Android `JobScheduler` orphan sweep, and cold-start purge) guarantees zero leftover cache on device storage.
- **File Browser & System Integration:**
  - Fast local file browser with folder search, sorting (`Newest`, `Name`, `Size`), instant Light/Dark toggle, and wake-lock during active archive I/O.
  - Full Android `Open With` / Default Opener and Share support, including multi-dot archive names (`.part1.rar`, `.tar.gz`) and opaque `content://` providers.
  - Multi-volume permanent delete: detects all sibling parts (`.part*.rar`, `.001`, `.r00`) and permanently deletes the archive set along with its temporary preview cache after explicit confirmation.

## Privacy & Permissions

| Permission | Purpose |
|---|---|
| `MANAGE_EXTERNAL_STORAGE` (Android 11+) / Storage (Android 10) | Required to read multi-volume sibling parts (`.part1.rar`, `.001`), extract beside original archives, and permanently delete archive sets. |
| `INTERNET` | **Not requested.** The app cannot make network connections. |

## Architecture

- `:core-native` — 7-Zip 26.06 C/C++ engine compiled with NDK r28 (`arm64-v8a`, `16 KB` ELF `LOAD` alignment) behind a thin JNI bridge (`libbzip_core.so`).
- `:core-vault` — Android Keystore AES-256-GCM encrypted Password Vault v2, Smart Password Solver, and local preferences.
- `:app` — Minimalist Google Material 3 UI (Jetpack Compose), `JobScheduler` cache cleanup service, and `ACTION_VIEW` / `ACTION_SEND` integration.

## Build Requirements

- Android SDK 36 & Android NDK `28.2.13676358`
- Gradle 9.3.1 / AGP 9.1.0 / JDK 17–25

```bash
./gradlew :core-vault:testDebugUnitTest :core-native:testDebugUnitTest :app:testDebugUnitTest :app:assembleRelease
```

## Licenses

- **bzip for Android:** MIT License
- **7-Zip Core:** GNU LGPL v2.1+ & BSD 3-Clause (Igor Pavlov)
- **unRAR decoder (decompression only):** unRAR License