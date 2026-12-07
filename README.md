# PrismUI V2 — CleanYourTV

Unofficial, fan-made **tvOS 27-inspired Prism Glass** fork & theme for [CleanYourTV](https://github.com/Gathin23/cleanyourtv) *(not affiliated with Apple, Netflix, or Amazon)*.

![PrismUI V2 Full HD 1080p rotating trailer & Prism Glass dock on TCL Android TV](docs/prismui/v2-home.jpg)

![PrismUI V2 live Prime Video 1080p trailer with auto-hidden top bar](docs/prismui/v2-prime.jpg)

![PrismUI V2 slide-out Prism Glass menu bar](docs/prismui/v2-menubar.jpg)

## What's New in PrismUI V2 (tvOS 27)

- **Full HD 1080p Auto-Rotating Multi-Service Trailers (`NetflixTrailerView`)** — Automatically pre-warms and rotates through multiple trending **1920×1080 H.264** trailers for **every installed streaming service** via your personal free **TMDB API** key:
  - **Netflix** · **Prime Video** · **Disney+** · **Apple TV+** · **Max** · **SkyShowtime / Paramount+** · **YouTube (Theatrical Trailers)**
  - Pre-caches the next show in the background while the current clip plays so titles, logos, and 1080p trailers rotate continuously (never stuck looping one trailer forever).
  - Applies clean cinema overscan (`1.30×–1.42×`) so baked-in letterbox bars and corner channel watermarks are pushed 100% off-screen.
  - Plays in hardware (`1920×1080`, `0.00%` dropped frames on Realtek RT2841), releases the decoder immediately on `onPause()`, and falls back to a clean **Prism Glow** ambient gradient when offline.
- **Auto-Hiding Top-Right Pill & Slide-Out Prism Glass Menu Bar** — No large left-side clock or date. The compact top-right clock + circular avatar pill automatically fades out smoothly once a trailer is playing so the cinema canvas stays unobstructed, and smoothly reappears whenever you move across apps in the dock or press **Up** to slide out **Wi-Fi · Inputs · Settings**. Clicking the clock pill skips immediately to the next trending show.
- **Asynchronous Optical Prism Glass (`LiquidGlassLens` + `DockDecoration` + `PrismGlassDrawable`)** — Concentric 6-app dock (`R_dock = R_tile + padding`) with curved-bezel SDF refraction, subtle prismatic RGB dispersion, frosted depth, and bright Fresnel specular rims refracting the live playing video asynchronously off the UI thread for **locked 60 fps** D-pad navigation.
- **Zero-Glow Focus & Native Service Icons (`AppAdapter` + `PrismIconPack`)** — Focused tiles scale smoothly to `1.085×` on the GPU with a soft drop shadow and exact rounded corners (no glowing border). Streaming services keep their original native Android TV banners; system utilities (Live TV, Media Center, Settings) get clean custom `5:3` cards.
- **Optional Apple SF Pro Display Font (Local-Only)** — On macOS, you can locally substitute `launcher/app/src/main/res/font/outfit.ttf` with a subset of system `SFNS.ttf` before building. Proprietary fonts, trademarked icons, and API keys are **never** included in this repository.

## Permissions & Privacy

- `android.permission.INTERNET` is declared **solely** for PrismUI V2's optional TMDB trailer mode (`api.themoviedb.org`, `image.tmdb.org`, and local trailer caching). Leaving `tmdb_api_key` empty keeps the launcher 100% offline with the built-in Prism Glow background.
- No analytics, no telemetry, no third-party tracking.

## Quick Setup

1. Build & install the launcher from `launcher/`:
   ```bash
   cd launcher && ./gradlew assembleRelease
   ```
2. Push `themes/prismui/config.json` to `/sdcard/Android/data/com.gathin.tvhome/files/config.json` and add your personal free TMDB v3 API key (`themoviedb.org/settings/api`):
   ```json
   {
     "columns": 6,
     "rows_below_dock": 0,
     "dock_peek_row": true,
     "dock_glass": true,
     "dock_liquid_glass": true,
     "prism_v2": true,
     "tmdb_api_key": "YOUR_TMDB_V3_API_KEY",
     "tmdb_region": "CZ",
     "prism_avatar": "avatar.jpg",
     "app_library": false
   }
   ```
3. *(Optional)* Drop a circular profile photo at `/sdcard/Android/data/com.gathin.tvhome/files/avatar.jpg`.

## Tested On

- **TCL UnionTV** (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), **Android TV 9 (API 28)**, build `PPR2.180905.006.A1` (`OMX.realtek.video.decoder`, `1920×1080` H.264, `0.00%` dropped frames across auto-rotating Netflix, Prime Video, and YouTube trailers).
