# TubeVault

**TubeVault** is a modern, full-featured Android video downloader and offline media player built with **Kotlin**, **Jetpack Compose (Material 3)**, **AndroidX Media3 ExoPlayer**, **Room**, **DataStore**, and **youtubedl-android (yt-dlp + FFmpeg + Aria2c)**.

> **Compliance & Responsible Use**
> Only download media you own or have permission to save (such as Creative Commons, public-domain, or your own uploads). TubeVault does **not** bypass DRM, paywalls, or private authentication restrictions.

---

## Features

### 1. Smart Fetch & Format Selection
- Paste any YouTube URL (`watch?v=`, `youtu.be/`, `shorts/`, `music.youtube.com`, `embed/`, `live/`) or generic supported HTTP/HTTPS link.
- **Share Sheet integration** (`ACTION_SEND` `text/plain`): share directly from YouTube or a browser to open and auto-fetch inside TubeVault.
- Rich preview card with thumbnail, duration badge, creator, view count, and upload date.
- **Play Now (Stream Online)** button to watch immediately in the built-in ExoPlayer without waiting to download.
- **Format Picker Bottom Sheet**:
  - Video presets (`Best`, `2160p 4K`, `1440p 2K`, `1080p`, `720p`, `480p`, `360p`) filtered to available resolutions.
  - Container selection (`MP4`, `MKV`, `WEBM`).
  - Audio-only extraction (`MP3`, `M4A`, `OPUS`).
  - Expandable exact stream list showing codecs, format IDs, and sizes.
  - Toggles for embedding thumbnail, metadata tags, and subtitles.
- Recent link history persisted with Room.

### 2. Background Download Queue
- Android 14/15 compliant **Foreground Service** (`foregroundServiceType="dataSync"`).
- Configurable concurrency (`1`–`3` simultaneous downloads) and optional **Wi-Fi only** mode.
- Optional **Aria2c** multi-connection acceleration.
- Live throttled progress bar, download speed, ETA, and notification cancel button.
- Atomic **Scoped Storage** publishing to `Downloads/TubeVault` (`MediaStore.Downloads` with `IS_PENDING` on Android 10+, legacy `DIRECTORY_DOWNLOADS` + `MediaScannerConnection` on Android 7–9).
- Retry failed downloads, cancel active transfers, and clear inactive entries.

### 3. Offline Media Library
- Backed by **Room** with instant search, filter chips (`All`, `Videos`, `Audio`, `Favorites`), and sort modes (`Newest`, `Title`, `Size`, `Duration`).
- Watch/resume progress bars synced to playback position.
- Favorite, rename, share via `FileProvider`, or delete (with optional file removal from device storage).
- **Import Local Media** FAB (Storage Access Framework) so TubeVault doubles as a full offline video & audio player.

### 4. Built-in Media3 ExoPlayer
- Backed by **`MediaSessionService`** (`foregroundServiceType="mediaPlayback"`) for background audio, lock-screen controls, and Bluetooth headset buttons.
- **Picture-in-Picture (PiP)** support on Android 8+.
- Landscape fullscreen toggle with immersive system bars.
- **Touch gestures**: double-tap left/right to seek ±10s, vertical swipe left for brightness, vertical swipe right for volume.
- Controls for playback speed (`0.5x`–`2.0x`), repeat mode (`Off` / `One` / `All`), aspect ratio (`Fit` / `Zoom` / `Stretch`), control lock, and sleep timer (`15` / `30` / `45` / `60` min).

### 5. Browser Access (Wi-Fi Web Dashboard)
- Toggle **Web Access (Wi-Fi)** from the globe button in the **Fetch** header or inside **Settings** to open TubeVault from any PC, Mac, tablet, or phone browser on the same Wi-Fi/hotspot (`http://<phone-ip>:8080`).
- Zero-CDN self-contained dark dashboard served from `app/src/main/assets/web/index.html`.
- **Fetch & Download**: Paste links, pick video quality/container or audio format, and enqueue downloads directly onto the phone.
- **Live Queue**: Auto-refreshing progress bars, speed/ETA, cancel, retry, and remove.
- **Library Streaming & Save to PC**: Stream saved videos/audio right in the browser with full **HTTP Range (`206 Partial Content`)** seeking, or save files directly to your computer.
- **Security**: Optional 6-digit PIN protection (enabled by default, auto-generated, regeneratable) using `HttpOnly; SameSite=Lax` session cookies, with all media referenced solely by UUID.
- Configurable port (`8080`, `8888`, `9090`) and Android 14/15 foreground service (`WebServerService`) with a persistent **Stop** notification action.

### 6. Settings & Maintenance
- Default quality, video container, audio format, embedding toggles, Wi-Fi only, Aria2c, and concurrency slider.
- Default playback speed, remember position, and auto-play next toggles.
- Theme mode (`System` / `Dark` / `Light`) and optional Material You dynamic color (Android 12+).
- In-app **yt-dlp updater** (`Stable` / `Nightly`), silent startup staleness refresh, and staging cache cleaner.

---

## Architecture

```text
app/src/main/assets/web/index.html  # Offline responsive browser dashboard
app/src/main/java/com/chantha/tubevault/
├── TubeVaultApp.kt                 # Application + DI bootstrap + notification channels
├── MainActivity.kt                 # Edge-to-edge host, runtime permissions, Share Intent, PiP
├── di/AppContainer.kt              # Manual singleton DI container
├── domain/
│   ├── model/                      # VideoMetadata, FormatOption, DownloadItem, AppSettings, PlaybackItem
│   └── util/                       # UrlParser, FormatUtils, FormatSelector (unit tested)
├── data/
│   ├── local/                      # Room DB (downloads, search_history) + SettingsDataStore
│   ├── engine/YtDlpEngine.kt       # Thread-safe youtubedl-android wrapper (yt-dlp + FFmpeg + Aria2c)
│   ├── storage/MediaStorePublisher.kt # Atomic MediaStore & legacy Downloads publishing
│   └── repository/                 # DownloadRepository, MediaRepository
├── server/
│   ├── LocalWebServer.kt           # Embedded HTTP/1.1 server (REST API + 206 Range streaming)
│   ├── HttpRangeParser.kt          # Byte-range header parser (unit tested)
│   └── NetworkAddressUtils.kt      # LAN IPv4 discovery helper
├── service/
│   ├── DownloadForegroundService.kt # Queued background downloads (dataSync)
│   ├── DownloadNotificationHelper.kt
│   ├── WebServerService.kt         # Hosts LocalWebServer in foreground (dataSync)
│   └── PlaybackService.kt          # Media3 MediaSessionService (mediaPlayback)
└── ui/
    ├── theme/                      # Material 3 obsidian dark & crisp light themes
    ├── navigation/TubeVaultNav.kt  # Bottom nav + live queue badge + Player overlay
    ├── home/                       # Fetch URL, preview card, FormatPickerSheet
    ├── downloads/                  # Live queue & progress management
    ├── library/                    # Searchable offline library + local SAF import
    ├── player/                     # Full-featured ExoPlayer with gestures & PiP
    ├── settings/                   # DataStore prefs, Web Access, yt-dlp updater, cache cleanup
    └── components/                 # MediaThumbnail, EmptyStateView, StatusBadge, WebAccessSheet
```

---

## Tech Stack

| Layer | Library |
| --- | --- |
| UI & Navigation | Jetpack Compose (BOM `2024.12.01`), Material 3, Navigation Compose |
| Media Playback | AndroidX Media3 `1.5.1` (`exoplayer`, `dash`, `hls`, `ui`, `session`, `datasource-okhttp`) |
| Extraction & Muxing | `io.github.junkfood02.youtubedl-android` `0.17.4` (`library`, `ffmpeg`, `aria2c`) |
| Persistence | Room `2.6.1` (KSP) + Jetpack DataStore Preferences `1.1.1` |
| Networking & Images | OkHttp `4.12.0`, Coil Compose `2.7.0` |
| Async | Kotlin Coroutines & StateFlow `1.9.0` |
| Testing | JUnit 4, `kotlinx-coroutines-test` |

> **Note on `youtubedl-android` version:** This project intentionally pins `0.17.4` instead of `0.18.1` to avoid the missing `libc++_shared.so` regression in the upstream `ffmpeg:0.18.1` artifact (see `yausername/youtubedl-android#369`).

---

## Build & Run

### Prerequisites
- Android Studio Ladybug / newer (or JDK 17+)
- Android SDK `35` (Build Tools `35.0.0`)
- Gradle `8.8` (or use Android Studio sync)

### Commands

```bash
# Run unit tests
gradle testDebugUnitTest

# Assemble universal debug APK
gradle assembleDebug

# Assemble smaller per-ABI APKs (recommended for distribution)
gradle assembleRelease -PenableAbiSplits=true
```

Generated APK location:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Deploy on Vercel (TubeVault Web)

This repository also includes a zero-dependency web companion app ready for **Vercel** (`vercel.json`, `public/`, `api/`):

- **Play & Preview:** Loads public YouTube metadata via `/api/oembed` and plays videos inside the privacy-enhanced `youtube-nocookie.com` player; plays & downloads direct media URLs (`.mp4`, `.webm`, `.mp3`, `.m4a`).
- **Local Player:** Drag & drop local video/audio files to play 100% locally in your browser with speed controls (`0.5x`–`2x`), loop, PiP, and keyboard shortcuts.
- **Android & Wi-Fi Companion:** Download links for the Android APK and setup instructions for the phone's Wi-Fi Web Access dashboard.

> **Note on Vercel limits:** Vercel serverless functions cannot bundle Python `yt-dlp` / FFmpeg binaries or store background downloads on disk, so full offline YouTube downloading runs in the **TubeVault Android app** (and its built-in Wi-Fi Web Access server).

### Deploy Steps
1. Go to [vercel.com/new](https://vercel.com/new) and import `Chantha007/YouTube-downloader-`.
2. Keep the Root Directory as `./` — `vercel.json` automatically configures `outputDirectory: "public"` and exposes `/api/health` and `/api/oembed`.
3. Click **Deploy** (no environment variables or build command required).

### Local Web Test
```bash
npm test
npm run dev
```

---

## Permissions

| Permission | Purpose |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Fetching video metadata, streaming, downloading, and Wi-Fi-only checks |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Reliable background downloads |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | Background audio/video playback with screen off |
| `POST_NOTIFICATIONS` | Download progress, completion alerts, and media controls (Android 13+) |
| `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) | Saving to public `Downloads/TubeVault` on Android 7–9 only |

---

## Open-Source Credits & Licensing
- [yt-dlp](https://github.com/yt-dlp/yt-dlp)
- [youtubedl-android](https://github.com/yausername/youtubedl-android) / [junkfood02 fork](https://github.com/junkfood02/youtubedl-android) (GPL-3.0)
- [FFmpeg](https://ffmpeg.org/) & [aria2](https://aria2.github.io/)
- [AndroidX Media3](https://developer.android.com/media/media3) & [Jetpack Compose](https://developer.android.com/compose)
- [Coil](https://coil-kt.github.io/coil/) & [OkHttp](https://square.github.io/okhttp/)
