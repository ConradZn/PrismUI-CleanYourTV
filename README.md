# PrismUI V2 — CleanYourTV

Unofficial, fan-made **tvOS 26-style Liquid Glass** fork & theme for [CleanYourTV](https://github.com/Gathin23/cleanyourtv) *(not affiliated with Apple or Netflix)*.

![PrismUI V2 live trailer home screen on TCL Android TV](docs/prismui/v2-home.jpg)

![PrismUI V2 slide-out Liquid Glass menu bar](docs/prismui/v2-menubar.jpg)

## What's New in PrismUI V2

- **Auto-Playing Netflix Top 10 Trailers (`NetflixTrailerView`)** — Fetches currently popular recent Netflix originals via your personal free **TMDB API** key, displays the official transparent show logo (or clean display title) in the top-left corner, caches a muted **720p H.264** trailer locally, and loops it smoothly in hardware (`MediaPlayer` + `TextureView`, `0%` dropped frames on Realtek RT2841). Automatically releases the hardware video decoder on `onPause()` so streaming apps get full decoder access, and falls back instantly to the cached 1080p TMDB backdrop when offline.
- **6-App Concentric Liquid Glass Dock (`DockDecoration`)** — True tvOS 26 concentric corner geometry (`R_dock = R_tile + padding`), uniform padding, slim dark-neutral GPU Liquid Glass capsule with subtle top specular sheen and a crisp 1dp directional rim.
- **Zero-Glow 60 fps Focus (`AppAdapter`)** — Removed the glowing focus ring (`GlassView`) and all CPU pixel loops on D-pad movement. Focused tiles smoothly scale `1.085×` on the GPU with a soft drop shadow while preserving exact rounded corners (`ViewOutlineProvider`).
- **Compact Top-Right Clock + Profile Avatar Pill & Slide-Out Menu Bar (`PrismGlassDrawable`)** — Removes the large left-side clock and date. Shows a compact Liquid Glass clock + circular avatar pill in the top-right corner (loads your `avatar.jpg` if present, or displays a clean frosted profile circle fallback). Pressing **Up** from the dock smoothly slides out the **Wi-Fi · Inputs · Settings** Liquid Glass menu bar right beside the clock; pressing **Down** or **Back** collapses it back into the dock. Clicking the clock pill cycles to the next trending Netflix show.
- **5:3 tvOS Icon Pipeline (`PrismIconPack`)** — Drop custom `5:3` (`400×240`) PNG/WebP cards into `icons/<package>.png` on your TV, or let the built-in smart auto-stylizer wrap any app icon into a unified satin gradient `5:3` card (pre-rendered once on reload for 60 fps scrolling).
- **Optional Apple SF Pro Display Font (Local-Only)** — On macOS, you can locally substitute `launcher/app/src/main/res/font/outfit.ttf` with a subset of system `SFNS.ttf` before building. Proprietary fonts, trademarked icons, and API keys are **never** included in this repository.

## Permissions & Privacy

- `android.permission.INTERNET` is declared **solely** for PrismUI V2's optional TMDB trailer mode (`api.themoviedb.org`, `image.tmdb.org`, and trailer stream caching). Leaving `tmdb_api_key` empty keeps the launcher 100% offline.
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
3. *(Optional)* Drop a circular profile photo at `/sdcard/Android/data/com.gathin.tvhome/files/avatar.jpg` and custom `5:3` app cards in `/sdcard/Android/data/com.gathin.tvhome/files/icons/<package>.png`.

## Tested On

- **TCL UnionTV** (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), **Android TV 9 (API 28)**, build `PPR2.180905.006.A1` (`OMX.realtek.video.decoder`, `1280×720` H.264, `0.00%` dropped frames).
