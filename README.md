# Phantom Tube (PhantomTube APK) — Official Repository

**Phantom Tube** (also known as **PhantomTube**) is an official open-source, lightweight, privacy-focused alternative YouTube video and background music streaming client for Android (`com.phantom.tube`), built with 100% pure Kotlin and Jetpack Compose.

- **Official GitHub Repository:** [https://github.com/Fiki-io/PhantomTube](https://github.com/Fiki-io/PhantomTube)
- **Download Latest Phantom Tube APK:** [GitHub Releases](https://github.com/Fiki-io/PhantomTube/releases)
- **Official Telegram Community:** [t.me/phantomtubeofficial](https://t.me/phantomtubeofficial)
- **Android Package ID:** `com.phantom.tube`
- **Binary Footprint:** 1.55 MB Release APK | Background RAM: 86.2 MB PSS (360p, 0 WebViews)
- **License:** MIT

---

## Overview — What is Phantom Tube?

**Phantom Tube** (`PhantomTube APK`) is a resource-efficient YouTube frontend client engineered for Android smartphones and tablets. Unlike standard streaming applications that consume hundreds of megabytes of RAM and storage, **Phantom Tube** delivers a complete ad-free video and background music streaming experience in an APK size of approximately 1.5 MB.

Phantom Tube does not depend on proprietary Google Play Services or MicroG frameworks. It provides background audio playback, AMOLED audio-only mode, offline MP3/MP4 media downloading, frame-accurate storyboard thumbnail scrubbing, integrated SponsorBlock segment skipping, and local SQLite persistence (`SQLiteOpenHelper`).

---

## Preview

<p align="center">
  <img src="screenshots/Screenshot_20261024-164918.jpg" width="31%" alt="Home Feed">
  <img src="screenshots/Screenshot_20261024-164921.jpg" width="31%" alt="Video Player">
  <img src="screenshots/Screenshot_20261024-164928.jpg" width="31%" alt="Player Controls">
</p>

<p align="center">
  <img src="screenshots/Screenshot_20261024-164936.jpg" width="31%" alt="Storyboard Scrubber">
  <img src="screenshots/Screenshot_20261024-164941.jpg" width="31%" alt="Comments Sheet">
  <img src="screenshots/Screenshot_20261024-164948.jpg" width="31%" alt="Mix Queue">
</p>

<p align="center">
  <img src="screenshots/Screenshot_20261024-164950.jpg" width="31%" alt="Offline Audio Player">
  <img src="screenshots/Screenshot_20261024-165118.jpg" width="31%" alt="Downloads List">
  <img src="screenshots/Screenshot_20261024-165133.jpg" width="31%" alt="Search Interface">
</p>


---

## Features

### 1. Video Playback & Player Controls
- 100% Native Android `MediaPlayer` + `SurfaceView` playback with zero persistent `WebView` in the main process.
- Ephemeral `:oracle` stream resolver (`StreamOracleService` / `OracleStreamResolver`) running in an isolated process that resolves direct progressive MP4 (`360p` VOD) or HLS (`index.m3u8` livestreams) and terminates itself immediately so Chromium memory is reclaimed completely.
- Deterministic aspect-ratio framing (`VideoAspectContainer`) centered in `onMeasure`/`onLayout` across portrait, fullscreen landscape, PiP, floating mini-player, and Audio-Only transitions.
- Native Zoom-to-Fill in fullscreen via `MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING`.
- Native `360p` quality for VOD and `HLS` for livestreams (no reverse-engineered extractor cat-and-mouse).
- Playback speed adjustment with granular speed presets (0.25x to 2.0x).
- Background audio playback powered by an Android foreground media service (`PhantomMediaService`) with system audio focus and lockscreen controls.
- Automatic Picture-in-Picture (PiP) transition when navigating home or switching applications.
- Smooth audio fade-in / fade-out transitions and sleep timer support.
- Interactive endscreen card parsing (`PlayerEndscreenOverlay`) for direct navigation to related content and recommendations.
- Interactive description sheet with view counts, publication dates, and full text descriptions.
- Comment sheet with support for top comments, nested replies, author avatars, and timestamps.
- Related video recommendations, mix radio queues, and up-next video playlists.
- Collapsible bottom mini-player bar (`PhantomMiniPlayer`) for uninterrupted browsing while media is playing.

### 2. Built-in SponsorBlock Integration
- Direct integration with the SponsorBlock API (`SponsorBlockClient`) for community-driven segment skipping.
- Configurable segment categories: Sponsor, Self-Promotion, Interaction Reminder, Intro, and Outro.
- Automatic skip mode or non-intrusive manual skip pill notification with undo support.

### 3. Media Downloader & Offline Storage
- Integrated multi-format media download engine (`PhantomDownloadEngine` and `PhantomDownloader`).
- High-quality MP3 audio downloading (320 kbps, 256 kbps, 128 kbps).
- MP4 video downloading across multiple quality presets (up to 1080p).
- Real-time download progress tracking with percentage, downloaded byte counts, and cancellation options.
- Media files are indexed in a local SQLite database (`PhantomDatabase` / `DownloadEntity`) with file size calculation and direct storage management.

### 4. Dedicated Offline Audio & Video Player
- Standalone offline audio player manager (`OfflineAudioPlayerManager`) and foreground playback service (`PhantomOfflineAudioService`).
- Background offline music playback with system notification controls and media metadata.
- Queue management with one-tap "Play All", shuffle mode, and repeat modes (Off, Repeat All, Repeat One).
- Dedicated offline video player dialog for playing downloaded MP4 files directly within the application.
- Floating offline mini-player controls across app screens.

### 5. Content Discovery & Search
- Categorized feeds parsed via InnerTube API (All, Trending, Music, Gaming, News, Podcasts, Technology, Animation).
- Geographic content region selector (Global, ID, US, JP, KR, and more) to customize trending topics and feeds without proxy requirements.
- Live search suggestions with autocomplete query endpoints.
- Channel exploration screen with channel banner, subscriber count, avatar caching, video listings, Shorts tab, and channel description.
- Search history tracking with instant removal and one-tap clear functionality.

### 6. Local Library & Privacy First
- 100% offline-first architecture; does not require Google account authentication or API keys.
- Local watch history with resume playback position tracking.
- Local channel subscriptions and bookmarked/favorite videos stored locally in SQLite (`PhantomDatabase`).
- Privacy mode to pause watch history collection at any time.
- Built-in cache cleaner with real-time directory calculation for internal and external cache directories.

### 7. Multi-Language Localization
- Full UI localization support:
  - English (`en`)
  - Indonesian (`id`)
  - Spanish (`es`)
  - Japanese (`ja`)
  - Russian (`ru`)

---

## Technical Architecture

```
com.phantom.tube/
├── core/
│   ├── config/        # Endpoint configuration, URL classifier, and version policy (PhantomConfig)
│   ├── crash/         # Uncaught exception boundary and crash reporting activity
│   ├── database/      # SQLiteOpenHelper database (History, Favorites, Subscriptions, Downloads)
│   ├── image/         # Custom async image loader & caches (PhantomImageLoader, PhantomAsyncImage)
│   ├── network/       # Custom HttpURLConnection client (PhantomHttpClient) & connectivity observer
│   ├── theme/         # Material 3 design system, typography, and color tokens
│   ├── update/        # In-app release checker and APK installer (UpdateManager)
│   └── util/          # Localization, region resolution, memory optimizer, and context helpers
├── data/
│   ├── download/      # PhantomDownloadEngine, Downloader, and format models
│   ├── innertube/     # InnerTube client, network request dispatchers, and parsers
│   ├── model/         # Data contracts for videos, channels, and feeds
│   ├── repository/    # PhantomRepository single source of truth
│   ├── settings/      # Reactive preferences (PhantomPreferences) via StateFlow
│   └── sponsorblock/  # SponsorBlock API client and segment data
├── player/
│   ├── offline/       # OfflineAudioPlayerManager and PhantomOfflineAudioService
│   ├── oracle/        # Ephemeral :oracle stream resolver (StreamOracleService, OracleStreamResolver)
│   ├── service/       # PhantomMediaService foreground player service
│   ├── PhantomPlayerBridge.kt  # Player state and callback bridge
│   ├── PhantomPlayerView.kt    # Native MediaPlayer + SurfaceView & VideoAspectContainer
│   └── StoryboardHelper.kt     # Storyboard thumbnail mosaic calculator
└── ui/
    ├── components/    # Reusable M3 widgets (Scrubber, MiniPlayer, VideoCard, Shimmer)
    └── screens/       # Jetpack Compose screens (Home, Player, Channel, Search, Downloads, Settings)
```

### Technology Stack

| Layer | Component |
|---|---|
| Programming Language | 100% Pure Kotlin (JVM 17) |
| UI Framework | Jetpack Compose (Material Design 3) |
| Architecture | MVVM with Reactive StateFlow & Coroutines |
| Local Persistence | Android SQLite (`SQLiteOpenHelper` / `PhantomDatabase`) |
| Networking | Custom `HttpURLConnection` client (`PhantomHttpClient`) |
| Image Loading | Custom Async Memory/Disk Image Loader (`PhantomImageLoader` / `PhantomAsyncImage`) |
| Audio & Media | Native Android `MediaPlayer`, `SurfaceView`, `MediaSession`, Foreground Service & ephemeral `:oracle` resolver |

---

## Performance Benchmarks (ADB Measured)

Measured on real Android hardware (`dumpsys meminfo`, release build with R8 enabled, same track `n07v4DuF2D0`):

| Engine / Mode | Test Resolution | Total PSS | Swap | RSS | Graphics | App CPU | Active WebViews |
|---|---|---:|---:|---:|---:|---:|---:|
| Previous Engine (Foreground) | 144p | 365.0 – 376.4 MB | 20.1 MB | 658 – 665 MB | — | 80% – 178% | Active |
| Previous Engine (Background) | 144p | **332.8 MB** | 20.0 MB | 621.9 MB | 35.5 MB | 46.3% – 56.0% | Active |
| **Current Native Release (Foreground)** | **360p** | **104.9 MB** | 0.2 MB | 244.6 MB | 36.2 MB | **13.7%** | **0** |
| **Current Native Release (Background)** | **360p** | **86.2 MB** | 0.1 MB | 226.7 MB | 11.5 MB (`EGL: 0 KB`) | **< 7%** (not in top 10) | **0** |

- **Background RAM reduction:** **-246.6 MB (-74.1%)** — dropping from **332.8 MB** (at **144p**) down to **86.2 MB** (at **360p**).
- **Foreground RAM reduction:** **-260.1 MB (-71.3%)** — dropping from **365.0 MB** (at **144p**) down to **104.9 MB** (at **360p**).
- **Zero persistent WebView:** `:oracle` self-terminates immediately after resolving the stream URL, keeping `WebViews: 0` in the main process during both foreground and background playback.

---

## Specifications

- **Package Name:** `com.phantom.tube`
- **Minimum Android Version:** Android 8.0 (API Level 26)
- **Target Android Version:** Android 14 (API Level 34)
- **Compile SDK:** Android 16 (API Level 36)
- **Application Binary Size:** 1.55 MB (`app-release.apk`, R8 + resource shrinking)
- **Dependencies:** Standalone; no Google Play Services, MicroG, or external accounts required.

---

## Building from Source

### Prerequisites
- JDK 17 (Eclipse Temurin recommended)
- Android SDK (API 36)

### Build via Command Line
Clone the repository and build the release APK using Gradle:

```bash
git clone https://github.com/Fiki-io/PhantomTube.git
cd PhantomTube
chmod +x gradlew
./gradlew assembleRelease
```

The compiled release artifact will be generated at:
```
app/build/outputs/apk/release/app-release.apk
```

### Continuous Integration (GitHub Actions)
This repository includes an automated build pipeline configured in `.github/workflows/build.yml`. Pushes or workflow dispatches automatically execute on Ubuntu runners using preinstalled Android SDK and upload signed release APK artifacts.

---

## Acknowledgements

PhantomTube stands on the shoulders of the open-source community and privacy-focused developers worldwide. Sincere gratitude and respect go to:

- **[SponsorBlock](https://sponsor.ajay.app)**: Created by Ajay Ramachandran and maintained by its global community. Thank you for providing the crowdsourced database and public API that makes seamless segment skipping possible.
- **InnerTube & Open-Source Media Researchers**: Deep appreciation to the contributors of open-source projects such as NewPipe, yt-dlp, and Invidious for their foundational research, documentation, and parsing insights into YouTube InnerTube endpoints.
- **Open-Source Ecosystem**: Special thanks to the AndroidX and Jetpack Compose teams for providing the UI and lifecycle tooling that enables an ultra-compact binary footprint.

---

## Disclaimer

This software is developed for educational and research purposes as a lightweight Android client. All product names, logos, and brands are property of their respective owners. YouTube is a trademark of Google LLC. PhantomTube is not affiliated with, endorsed by, or associated with Google LLC or YouTube.

---

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.

---

## Community & Support

Have questions, feature requests, or bug reports? Join our official community channel to get updates and connect with other users:

- **Telegram Group:** [https://t.me/phantomtubeofficial](https://t.me/phantomtubeofficial)
- **GitHub Issues:** [Report a Bug or Request a Feature](https://github.com/Fiki-io/PhantomTube/issues)
