# Vid Load

A production-quality native Android video downloader and media manager built with Kotlin and Jetpack Compose.

- **Branding:** Powered by Waves IT
- **Developer:** Chameera Dinesh
- **Application ID:** `com.aistudio.vidload.wvltdp`
- **Minimum / Target SDK:** Android 7.0 (API 24) / API 36

---

## Core Features

- **Smart URL & Share-Sheet Analyzer**
  - Paste or share links directly from any app via Android Share Sheet (`ACTION_SEND`, `text/plain`).
  - Probes direct progressive media URLs (`HEAD` / `Range: bytes=0-0`), unencrypted HLS playlists (`.m3u8`), MPEG-DASH manifests (`.mpd`), and public HTML5/OpenGraph media pages.
  - Displays detected resolution, frame rate (when advertised by stream/metadata), bitrate, file size, and byte-range resume support.
- **Configurable Quality, Format & Audio Options**
  - Selectable stream variants and resolutions.
  - Output modes: **Video + Audio**, **Audio Only** (`M4A`/`AAC` extraction via Media3 `Transformer`, plus native `.mp3`/`.aac` stream downloads), and **Muted Video** (`MP4` audio removal via Media3 `Transformer`).
  - Compatible formats: `MP4`, `MOV`, `MKV`, `WEBM`, `3GP`, `M4A`, `AAC`, `MP3`.
- **Download Queue & Dual Engine Support**
  - **Vid Load Engine (WorkManager):** Foreground service progress notifications, HTTP `Range` byte-resume, live download speed (`MB/s`), ETA, pause/resume/retry/cancel, and configurable simultaneous downloads (`1–4`) with optional Wi-Fi-only constraint.
  - **System DownloadManager:** Optional delegation for direct progressive files using Android's native `DownloadManager` with live Room database sync.
- **Built-In Media3 ExoPlayer**
  - Pre-download remote stream preview and offline playback of saved media.
  - Playback speed controls (`0.5x`–`2.0x`), aspect ratio toggle (`Fit`, `Fill`, `Zoom`), and network/offline error recovery.
- **In-App Browser & Passive Media Detection**
  - Hardened `WebView` with bookmark management (Internet Archive, Wikimedia Commons, Blender Open Movies, NASA) and passive media URL detection.
- **Scoped Storage, History & File Management**
  - Zero-permission `MediaStore` export (`Movies/VidLoad`, `Music/VidLoad`, `Download/VidLoad`), app-private storage, or user-selected custom folder via Storage Access Framework (`OpenDocumentTree`).
  - Thumbnail generation via `MediaMetadataRetriever`, search/filter history, external `Open With` & `Share` via `FileProvider`, and cache management.
- **Theming & Adaptive UI**
  - Dark-first obsidian & electric-blue Material 3 theme with Light and System mode switching.
  - Responsive `NavigationBar` (phones) and `NavigationRail` (tablets/foldables).

---

## Architecture & Project Structure

Built using **MVVM** with **Coroutines/Flow**, **Room**, **DataStore**, **WorkManager**, **Jetpack Media3**, **OkHttp**, and **Coil**:

```text
app/src/main/java/com/example/
├── VidLoadApp.kt                      # Application container (Room, DataStore, WorkManager, Media3)
├── MainActivity.kt                    # Edge-to-edge host, theme state, Share Sheet intent handling
├── domain/model/
│   └── MediaModels.kt                 # Domain models, inspection results, formats, settings
├── data/
│   ├── local/                         # Room entities/DAOs/DB & DataStore SettingsRepository
│   ├── network/                       # MediaInspector, UrlSecurityValidator, PlatformPolicyDetector
│   ├── media/                         # MediaProcessingService (Media3 Transformer), StorageExporter
│   └── download/                      # DownloadCoordinator, DownloadWorker, SystemDownloadManagerBridge, Notifications
├── ui/
│   ├── theme/                         # Color, Typography (Space Grotesk, Plus Jakarta Sans, JetBrains Mono), Theme
│   ├── components/                    # WavesFooter, MediaThumbnail, QualitySelectionSheet
│   ├── viewmodel/                     # Home, Downloads, Browser, and Settings ViewModels
│   ├── screens/                       # HomeScreen, DownloadsScreen, BrowserScreen, PlayerScreen, SettingsScreen
│   └── navigation/                    # Type-safe Navigation Compose shell
└── util/
    ├── FormatUtils.kt                 # Byte, speed, ETA, FPS, URL & filename utilities
    └── NetworkUtils.kt                # ConnectivityManager & DNS pre-checks
```

---

## Security, Privacy & Platform Compliance

- **No DRM or Access-Control Bypass:** Vid Load never bypasses Widevine/PlayReady/FairPlay DRM, paywalls, authentication, or restricted platform terms (such as YouTube or subscription streaming services); unsupported/restricted sites are explained transparently.
- **URL & Path Hardening:** External media inspection enforces `HTTPS`, blocks loopback/private/link-local addresses, confines temporary files inside dedicated directories, and isolates `WebView` from local file/content URIs (`allowFileAccess = false`, `allowContentAccess = false`).
- **Least-Privilege Permissions:** Uses `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, and runtime `POST_NOTIFICATIONS` (Android 13+). Avoids broad external storage permissions via `MediaStore` and Storage Access Framework.
- **External API Keys:** None required for core functionality.

---

## Build & Testing Instructions

### Requirements
- Android Studio (AGP 9.1+, Kotlin 2.4+, JDK 17/21, `compileSdk` 36)

### Build Debug APK
```bash
./gradlew :app:assembleDebug
```

### Run Unit & Robolectric Tests
```bash
# Run core JVM unit tests
./gradlew :app:testDebugUnitTest --tests "com.example.VidLoadCoreTests" --tests "com.example.ExampleUnitTest"

# Run full unit + Robolectric suite (requires Maven Central access for Robolectric SDK runtime if not cached)
./gradlew :app:testDebugUnitTest
```

---

*Powered by Waves IT • Developer: Chameera Dinesh*
