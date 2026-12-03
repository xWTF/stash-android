# Stash for Android

English | **[简体中文](README_zh.md)**

![Platform](https://img.shields.io/badge/Android-14%2B%20(API%2034)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![API](https://img.shields.io/badge/Stash-GraphQL%20%2B%20WS-202B33)

A native Android client for the self-hosted [Stash](https://github.com/stashapp/stash) media organizer, built from scratch with Kotlin and Jetpack Compose.

*99.99% vibe coded by Gemini 4 Carbon.*

---

Stash's built-in web UI works great on desktop, but browsing long galleries, scrolling masonry image grids, rating media one-handed, or switching between multiple instances inside a mobile browser quickly runs into friction: pinch-to-zoom gestures fight browser chrome, high-resolution images lack mobile-aware prefetching and decode prioritization, and expired session cookies break media streams on redirect.

This project is a pure native client: no WebView wrappers, no companion server plugins, and no middleware. Every query, filter, metadata mutation, and background job subscription speaks directly to Stash's native GraphQL HTTP and WebSocket endpoints.

## Screenshots

| Scenes | Video Player & Markers | Masonry Images |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en_01_scenes.jpg" width="260" alt="Scenes" /> | <img src="docs/screenshots/en_02_player.jpg" width="260" alt="Video Player" /> | <img src="docs/screenshots/en_03_images.jpg" width="260" alt="Masonry Images" /> |
| **Image Viewer & Filmstrip** | **Performer Detail** | **Filters & Saved Presets** |
| <img src="docs/screenshots/en_04_viewer.jpg" width="260" alt="Image Viewer" /> | <img src="docs/screenshots/en_05_performer.jpg" width="260" alt="Performer Detail" /> | <img src="docs/screenshots/en_06_filter.jpg" width="260" alt="Filters & Saved Presets" /> |

## Features

### Multi-Instance & Authentication
- **Multi-Server Profiles & Quick Switching**: Configure any number of Stash instances (LAN IP, Tailscale, or reverse-proxied domain) and switch between them from the top app bar with isolated session state.
- **Flexible Authentication**: Supports **Username + Password** (automatic `session` cookie management and thread-safe re-login on `401` or `302 -> /login` media redirects), **API Key** (`ApiKey` header plus signed external player URLs), and unauthenticated LAN instances.
- **Reverse-Proxy & Self-Signed TLS Friendly**: Per-instance custom HTTP headers (e.g. Cloudflare Access or Basic Auth) alongside built-in support for user-installed root CAs and optional self-signed certificate trust.

### Browsing, Filtering & Live Sync
- **Customizable Navigation**: Covers **Scenes** (with timeline markers), **Images**, **Galleries**, **Performers**, and **Categories** (Tags, Studios, Groups). Hide unused sections or reorder bottom navigation tabs in Settings.
- **Full Filter & Saved Preset Parity**: Multi-field sorting, seeded random shuffle (`random_<seed>`), one-tap random jump, rich criteria (organized state, star rating, resolution, duration, orientation, performer/studio/tag inclusion or exclusion, missing metadata checks), and direct read/write support for server-side saved filter presets (`findSavedFilters` / `saveFilter` / `destroySavedFilter`).
- **Linked Entity Details**: Performer, Studio, and Tag detail screens feature collapsible headers and swipeable `Scenes / Galleries / Images` tabs, each with independent search, filter, and random controls.
- **Silent Diff Sync**: Subscribes to server scan and job events over `graphql-transport-ws`. When you toggle organized status, update ratings, or trigger server-side plugin hooks, lists update silently in the background via Paging `DiffUtil` without disruptive pull-to-refresh spinners.

### Image & Gallery Reader
- **Priority-Queue Hardware Decoding**: Reserves a dedicated fast-lane slot for the currently visible page so active swipes jump ahead of background tasks without aborting in-flight native decodes; once the visible page renders, preloads the next `1~5` full-resolution images in reading order (with optional Wi-Fi-only gating) and reuses in-flight HTTP streams when swiping forward.
- **Gestures & Reading Modes**: Left-to-right, right-to-left (manga), and vertical continuous webtoon modes; content-bounds-aware pinch zoom and double-tap zoom, seamless edge paging while zoomed, optional edge tap zones, hardware volume key paging, and swipe-down to dismiss.
- **Infinite Filmstrip & Quick Actions**: Auto-paginating bottom thumbnail filmstrip, top-bar one-tap Organized toggle, tri-state half-star rating bar (full star -> half star -> clear), long-press-protected counter, gallery chapter jump sheet, Ultra HDR wide-gamut display (Android 14+), and one-tap original download to system gallery.

### Video Playback
- **Native Media3 ExoPlayer**: Seamless switching between Direct source streams and adaptive HLS streams; true decoded frame aspect ratios with centered vertical/ultrawide framing over a Gaussian-blurred backdrop, optional crop-to-fill toggle, and orientation-aware fullscreen.
- **Playback Controls & Activity Sync**: Double-tap seek, long-press `2.0x` speed boost, playback speed menu, clickable timeline scene markers, automatic resume (`resume_time`), play duration/count sync back to Stash, and one-tap handoff to external players (MPV, VLC, etc.).

### Privacy & Server Maintenance
- **On-Device Privacy**: System biometric / device-credential app lock, `FLAG_SECURE` recents screen masking and screenshot protection, global thumbnail blur (SFW mode), and local JSON settings import/export.
- **Server Console**: View library stats, server version, and logs; remotely trigger Scan, Generate, Auto-Tag, and Clean/Optimize routines; monitor or cancel active background jobs in real time.
- **Bilingual UI**: Native Android string resources (`strings.xml`) integrated with Android 14+ per-app language preferences (`LocaleManager` / `locales_config`) for English, Simplified Chinese, or system default.

## Architecture Notes

- **Why Android 14 (`minSdk 34`)**: Built directly on Android's modern graphics stack: native `ImageDecoder` (providing EXIF-corrected dimensions in the header callback and zero-copy `ALLOCATOR_HARDWARE` bitmaps without Java heap churn), Ultra HDR gainmap rendering, and native `RenderEffect` blur without legacy RenderScript fallbacks.
- **Sparse GraphQL Mutations**: Stash's backend (`changeset_translator.go`) distinguishes between omitted fields (keep existing value) and explicit `null` fields (clear value). All client update mutations construct minimal JSON changesets so partial edits never overwrite unrelated metadata.
- **Project Structure**:

```text
app/src/main/
├── res/
│   ├── drawable/       # Local vector drawables & official Stash adaptive launcher icon
│   ├── values/         # Default English strings & themes
│   ├── values-zh/      # Simplified Chinese strings
│   └── xml/            # Network security, backup rules & per-app locales_config
└── java/wtf/x/android/stash/
    ├── core/
    │   ├── media/      # Priority image decoder, single-flight stream reuse, preloader, MediaStore saver
    │   └── util/       # Per-app locale manager, coroutine safety helpers, duration/size formatters
    ├── data/
    │   ├── local/      # DataStore multi-server profiles, preferences & JSON backup/restore
    │   ├── model/      # Domain models, filter specs & server config DTOs
    │   ├── network/    # Dynamic Cookie/ApiKey HTTP client, GraphQL client, filter translator, WS subscriber
    │   ├── paging/     # Generic GraphQL PagingSource
    │   └── repository/ # Repository layer, viewer session state & mutation version bus
    ├── di/             # Hilt dependency injection modules
    └── ui/
        ├── components/ # Top bars, media cards, bottom sheets, filter sheet, collapsible detail scaffold
        ├── navigation/ # Type-safe Navigation Compose routes & adaptive bottom navigation
        ├── screens/    # Scenes/Player, Images/Viewer, Galleries, Performers, Categories, Setup, Settings
        └── theme/      # Material 3 dynamic color & pure black OLED dark theme
```

## Installation & Building from Source

Prebuilt APKs are available on [GitHub Releases](https://github.com/xWTF/stash-android/releases). Every APK built by GitHub Actions carries a cryptographic SLSA build provenance attestation verifiable via the GitHub CLI:

```bash
gh attestation verify stash-android-<tag>.apk --repo xWTF/stash-android
# Or verify offline using the attached Sigstore bundle:
gh attestation verify stash-android-<tag>.apk --repo xWTF/stash-android --bundle stash-android-<tag>.apk.sigstore.json
```

### Prerequisites
- **JDK**: 21
- **Android SDK**: `compileSdk = 37` (`minSdk = 34` / Android 14+)
- Uses the bundled Gradle Wrapper (`9.7.1`); no separate Gradle installation is required.

### Build Commands

```bash
# Build local development Debug APK
./gradlew assembleDebug

# Build R8-optimized & resource-shrunk Release APK (same as CI releases)
./gradlew assembleRelease
```

On Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`. Output APKs are written to `app/build/outputs/apk/`.

> Note: The repository includes the public AOSP generic signing key (`app/signing/aosp-testkey.p12`) so local builds and GitHub Actions releases share a consistent signature for seamless in-place updates across versions. Private keystores (`*.jks`, `*.keystore`, `*.p12`) are ignored by Git if you prefer signing with your own key.

## Privacy & Disclaimer

- This app contains zero analytics, telemetry, crash reporting, or third-party cloud services. All network traffic stays strictly between your device and the Stash server(s) you configure.
- This is an independent open-source client and is not affiliated with the official [stashapp/stash](https://github.com/stashapp/stash) team.
