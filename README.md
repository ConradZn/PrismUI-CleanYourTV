# PrismUI V2 — CleanYourTV

Unofficial, fan-made **tvOS 27-style Liquid Glass** fork & theme for [CleanYourTV](https://github.com/Gathin23/cleanyourtv) *(not affiliated with Apple, Netflix, or Amazon)*.

![PrismUI V2 live Netflix trailer & optical Liquid Glass dock on TCL Android TV](docs/prismui/v2-home.jpg)

![PrismUI V2 switching live to Prime Video trailer on focus](docs/prismui/v2-prime.jpg)

![PrismUI V2 slide-out optical Liquid Glass menu bar](docs/prismui/v2-menubar.jpg)

## What's New in PrismUI V2 (tvOS 27)

- **Multi-Service Auto-Playing Trailers (`NetflixTrailerView`)** — Automatically pre-warms and plays muted **720p H.264** trailers for **every installed streaming service** on your TV via your personal free **TMDB API** key:
  - **Netflix** · **Prime Video** · **Disney+** · **Apple TV+** · **Max** · **SkyShowtime / Paramount+** · **YouTube (Trending Trailers)**
  - Displays each show's official transparent TMDB PNG logo (or clean display title) in the top-left corner, applies edge-to-edge cinema overscan (`0%` black side bars), switches smoothly in ~320 ms after a 280 ms D-pad settle debounce, and runs in hardware (`0.00%` dropped frames on Realtek RT2841). Immediately releases the hardware video decoder on `onPause()`.
- **Real Live Optical Liquid Glass (`LiquidGlassLens` + `DockDecoration` + `PrismGlassDrawable`)** — Physical Snell's law SDF curved-bezel refraction with prismatic RGB chromatic dispersion (`1.13 / 1.00 / 0.87`), frosted crystal depth, and bright diagonal Fresnel specular rims refracting the **live moving trailer video** behind both the 6-app dock and the top-right pills. All optical SDF math runs asynchronously off the UI thread so D-pad navigation stays locked at **60 fps**.
- **6-App Concentric Dock & Zero-Glow Focus (`AppAdapter`)** — True tvOS 27 concentric corner geometry (`R_dock = R_tile + padding`). Removed the glowing focus ring (`GlassView`); focused tiles scale smoothly to `1.085×` on the GPU with a soft drop shadow while preserving exact rounded corners.
- **Native Service Icons + Custom Utility Cards (`PrismIconPack`)** — Streaming services (Netflix, Prime Video, YouTube, Disney+, Apple TV+, Max, Google Play) keep their original native Android TV banners. System/utility apps (Live TV, Media Center, Settings) automatically get clean custom `5:3` cards.
- **Compact Top-Right Clock + Profile Avatar Pill & Slide-Out Menu Bar** — No large left-side clock or date. Compact top-right Liquid Glass clock + circular avatar pill (`avatar.jpg` or clean frosted profile circle fallback). Pressing **Up** from the dock smoothly slides out **Wi-Fi · Inputs · Settings** right beside the clock; pressing **Down** or **Back** collapses it back to the dock. Clicking the clock pill cycles to the next trending show for the active service.
- **Optional Apple SF Pro Display Font (Local-Only)** — On macOS, you can locally substitute `launcher/app/src/main/res/font/outfit.ttf` with a subset of system `SFNS.ttf` before building. Proprietary fonts, trademarked icons, and API keys are **never** included in this repository.

## Permissions & Privacy

- `android.permission.INTERNET` is declared **solely** for PrismUI V2's optional TMDB trailer mode (`api.themoviedb.org`, `image.tmdb.org`, and local trailer caching). Leaving `tmdb_api_key` empty keeps the launcher 100% offline.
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

- **TCL UnionTV** (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), **Android TV 9 (API 28)**, build `PPR2.180905.006.A1` (`OMX.realtek.video.decoder`, `1280×720` H.264, `0.00%` dropped frames across Netflix, Prime Video, and YouTube trailer switching).
