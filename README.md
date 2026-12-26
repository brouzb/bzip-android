# bzip for Android

Minimalist, fast, **100% offline** archive manager for Android 10+ (arm64-v8a), built with Kotlin, Jetpack Compose (Material 3), and a native **7-Zip 26.06** C++ NDK engine (16 KB page-aligned). Companion to [bzip for Windows](https://github.com/brouzb/bzip).

No ads. No analytics. No INTERNET permission.

## Features

- **Native 7-Zip 26.06 Engine (JNI / NDK r28):**
  - Read and extract .zip, .7z (including Solid & encrypted headers), .rar (including RAR5 & multi-volume .part*.rar / .r00), .tar, .gz, .bz2, .xz, .zst, and split .001 archives.
  - Create .zip (WinZip AES-256 + UTF-8 filenames) and .7z (AES-256 + encrypted headers).
- **Smart Password Vault v2 (Android Keystore AES-256-GCM):**
  - Frequency-ranked local vault (UseCount, LastUsedUtc) with manual password preservation even at UseCount = 0.
  - Automatic two-tier password solver (user vault first, followed by 30 built-in common passwords with zero duplicates and configurable timeout).
  - Frictionless password entry (Show Password ON by default, inline retry without dismissing dialog) and one-tap **Active Password Bar** copy.
- **3-Option Smart Export:**
  - Extract to sibling ArchiveName/ folder (auto-cleans .part1.rar / .tar.gz / .7z.001).
  - Extract next to the original archive.
  - Choose folder in storage — opens directly at your last saved path with full folder navigation and new folder creation.
- **Zero-Cache Direct Video & File Playback:**
  - Tap any file or video inside an archive to open directly with VLC, MX Player, or system apps (Open / Open With) using seekable isolated preview extraction and exact MIME + magic-byte detection.
  - 3-layer automatic cleanup (ON_RESUME, WorkManager orphan sweep, cold-start purge) guarantees zero leftover cache on device storage.
- **Multi-Volume Permanent Delete:**
  - Detects all sibling parts (.part*.rar, .001, .r00) and permanently deletes the archive set along with its preview cache after explicit confirmation.

## Architecture

- core-native — 7-Zip 26.06 C/C++ engine compiled with NDK r28 (arm64-v8a, 16 KB ELF LOAD alignment) behind a thin JNI layer (libbzip_core.so).
- core-vault — Android Keystore AES-256-GCM encrypted Password Vault v2, Smart Password Solver, and preferences.
- app — Minimalist Google Material 3 UI (Jetpack Compose, instant Light/Dark toggle, ACTION_VIEW external open support).

## Build Requirements

- Android SDK 36 & Android NDK 28.2.13676358
- Gradle 9.3.1 / AGP 9.1.0 / JDK 17-25

```bash
./gradlew :core-vault:testDebugUnitTest :core-native:testDebugUnitTest :app:testDebugUnitTest :app:assembleRelease
```

## Licenses

- **bzip for Android:** MIT License
- **7-Zip Core:** GNU LGPL v2.1+ & BSD 3-Clause (Igor Pavlov)
- **unRAR decoder (decompression only):** unRAR License