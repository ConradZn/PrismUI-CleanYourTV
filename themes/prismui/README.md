# PrismUI Theme for CleanYourTV

An authentic **tvOS 26 Liquid Glass** theme and launcher extension for [CleanYourTV](https://github.com/Gathin23/cleanyourtv).

![PrismUI Theme on TCL Android TV](screenshot.jpg)

## What's included

- **True tvOS 26 Liquid Glass Dock (`dock_liquid_glass: true`):** Clear dark optical crystal capsule with **real-time backdrop refraction & lens magnification** (`BitmapShader` mapped to screen coordinates from the live backdrop), subtle dark crystal tint (no milky cloudiness), whisper-thin top/bottom edge specular reflections, concentric corners (`dock_even_padding`), and a razor-sharp glass rim.
- **5-App Dock + Peeking Grid Row (`columns: 5`, `dock_peek_row: true`):** Five tiles in the Liquid Glass dock with the top edge of the next row of apps peeking out cleanly underneath — press Down to reveal the rest of your apps.
- **Dynamic Per-App Cinema Backdrops (`prism_backdrop: true`):** Focusing **Prime Video**, **Netflix**, or **YouTube** smoothly crossfades into a dedicated atmospheric cinema backdrop (`wallpapers/<package>.jpg`) with gentle Ken Burns drift, refracting live through the Liquid Glass dock. Any other app falls back to a low-RAM animated drifting Prism aurora (160×90, ~58 KB RAM), automatically paused off-screen and frozen under `reduced_motion`. Drop your own `<package>.jpg` into `wallpapers/` to customize any app!
- **Full Top-Bar Pills:** Keeps the standard frosted pills (**Inputs**, **Wi-Fi**, **Settings**) with their labels intact (`icon_only_buttons: false`, `icon_only_inputs: false`).
- **Vanilla CleanYourTV Fallback:** Ships `wallpaper.jpg` (procedural dark prism, `make_wallpaper.py`) and sets `dock_glass: true` so pushing `themes/prismui` to an unmodified CleanYourTV launcher still looks clean.

## Install

### Full PrismUI experience (Liquid Glass refraction + peeking row + animated cinema backdrops)

1. Build and install the launcher from this repository:
   ```bash
   TV_HOST=<tv ip> launcher/build-and-install.sh
   ```
2. Push the PrismUI theme:
   ```bash
   TV_HOST=<tv ip> tools/theme.sh themes/prismui
   ```

### Theme-only on stock CleanYourTV

```bash
TV_HOST=<tv ip> tools/theme.sh themes/prismui
```

### Reset back to default

```bash
TV_HOST=<tv ip> tools/theme.sh --reset
```

## Credits & Licence

Built on top of [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv). Launcher code is MIT; artwork credits and CC0 licence are in [CREDITS.md](CREDITS.md). Zero network permissions, zero telemetry.
