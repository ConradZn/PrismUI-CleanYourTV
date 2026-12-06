<p align="center">
  <img src="themes/prismui/screenshot.jpg" alt="PrismUI Theme for CleanYourTV — 1:1 native-resolution tvOS 26 Liquid Glass dock and top buttons" width="840">
</p>

<h1 align="center">PrismUI Theme for CleanYourTV</h1>

<p align="center">
  A razor-sharp <strong>tvOS 26 Liquid Glass</strong> theme and lightweight offline launcher extension built on top of <a href="https://github.com/Gathin23/cleanyourtv">CleanYourTV</a>.<br>
  1:1 native-resolution SDF optical refraction · Slim dark crystal dock &amp; top buttons · Clean textless per-app cinema backdrops · Zero network permissions
</p>

<p align="center">
  <a href="themes/prismui/config.json">Theme Config</a> ·
  <a href="#what-was-added">What Was Added</a> ·
  <a href="#optional-apple-tv-font-sf-pro-display">Apple TV Font</a> ·
  <a href="#installation">Installation</a> ·
  <a href="https://github.com/Gathin23/cleanyourtv">Upstream CleanYourTV</a>
</p>

---

## Live Previews (Real TCL Android TV)

| Prime Video | YouTube | Netflix |
|---|---|---|
| ![Prime Video Liquid Glass](themes/prismui/screenshot.jpg) | ![YouTube Liquid Glass](docs/prismui/preview-youtube.jpg) | ![Netflix Liquid Glass](docs/prismui/preview-netflix.jpg) |

Each app switches cleanly on a single synchronized frame into its own textless 16:9 cinema backdrop, refracted at **1:1 native screen resolution** through the slim dark Liquid Glass dock and top-bar pills.

---

## What Was Added

Built as clean, opt-in switches on top of `Gathin23/cleanyourtv` — **zero `INTERNET` permission, zero telemetry, zero idle CPU usage**:

### 1. 1:1 Native-Resolution Physical Liquid Glass — Dock & Top Buttons (`dock_liquid_glass`)
Implemented in [`LiquidGlassLens.java`](launcher/app/src/main/java/com/gathin/tvhome/LiquidGlassLens.java), [`DockDecoration.java`](launcher/app/src/main/java/com/gathin/tvhome/DockDecoration.java), and [`LiquidGlassPillDrawable.java`](launcher/app/src/main/java/com/gathin/tvhome/LiquidGlassPillDrawable.java):
- **Zero pixelation:** Renders at exact 1:1 native screen pixel resolution directly from the full-resolution `ARGB_8888` backdrop, cached per backdrop change (0 ms per redraw).
- **Slim dark crystal capsule:** Compact `7.5dp / 9.5dp` dock padding with concentric corners, crystal-clear dark optical interior (no milky white haze), and a `0.95dp` diagonal Fresnel specular rim.
- **Snell's law SDF bezel refraction + subtle RGB dispersion:** Smooth convex optical bending along the curved glass rim (`12dp` on dock, `8dp` on top-bar pills) with refined chromatic dispersion (`1.07× / 1.00× / 0.93×`).
- **Liquid Glass top-bar pills:** Applies the same 1:1 optical lens directly to **Inputs**, **Wi-Fi**, and **Settings** while keeping full labels intact.

### 2. 5-App Dock + Peeking Grid Row (`columns: 5`, `dock_peek_row`)
Implemented in [`MainActivity.java`](launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java) and [`Config.java`](launcher/app/src/main/java/com/gathin/tvhome/Config.java):
- **5-slot Liquid Glass dock** lifted slightly so the top edge of the next row of apps (or App Library) peeks out cleanly underneath.

### 3. Clean Textless Per-App Cinema Backdrops (`prism_backdrop`)
Implemented in [`PrismBackdropView.java`](launcher/app/src/main/java/com/gathin/tvhome/PrismBackdropView.java):
- **Static, crisp, synchronized:** Loads `themes/prismui/wallpapers/<package>.jpg` at full screen resolution (`ARGB_8888`) and updates the backdrop, dock, and top buttons on the exact same frame — zero motion overhead and zero lag.
- **Included CC0 backdrops (100% textless, original art):**
  - `com.amazon.amazonvideo.livingroom.jpg` — Prime Video
  - `com.netflix.ninja.jpg` — Netflix
  - `com.google.android.youtube.tv.jpg` — YouTube
- **Prism aurora fallback:** Any other app displays a clean static obsidian-cyan-violet-magenta Prism gradient. Drop any 16:9 dark JPEG named `<package.name>.jpg` into `themes/prismui/wallpapers/` to customize any app.

---

## Optional: Apple TV Font (SF Pro Display)

This repository ships the open-source **Outfit** typeface for licensing compliance and **does not redistribute Apple's proprietary San Francisco font**.

If you build on **macOS** for your own personal TV, you can swap in your local system **Apple SF Pro Display** (`/System/Library/Fonts/SFNS.ttf`) — pinned to optical size `28` (Display) with variable weights `100–700` and full Latin / Czech / Central European diacritics (~131 KB subset) — before building:

```bash
tools/venv/bin/pip install fonttools
tools/venv/bin/python -c "
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.subset import Subsetter, Options

f = TTFont('/System/Library/Fonts/SFNS.ttf')
opts = Options()
opts.layout_features = ['kern', 'liga', 'tnum', 'ccmp', 'mark', 'mkmk']
opts.drop_tables += ['DSIG', 'meta', 'trak', 'MERG']
s = Subsetter(options=opts)
s.populate(unicodes=list(range(0x0020, 0x007F)) + list(range(0x00A0, 0x0180)) + list(range(0x2000, 0x2070)) + [0x20AC, 0x2190, 0x2191, 0x2192, 0x2193, 0x2212, 0x25CF, 0x2713])
s.subset(f)
instantiateVariableFont(f, {'wdth': 100.0, 'opsz': 28.0, 'GRAD': 400.0, 'wght': (100.0, 700.0)}, inplace=True)
f.save('launcher/app/src/main/res/font/outfit.ttf')
"
```

Then run `launcher/build-and-install.sh` (revert afterwards with `git checkout -- launcher/app/src/main/res/font/outfit.ttf` so the font is never committed).

---

## Installation

### Full PrismUI Experience (1:1 Liquid Glass Dock & Buttons + Per-App Cinema Backdrops)

```bash
git clone https://github.com/ConradZn/PrismUI-CleanYourTV.git
cd PrismUI-CleanYourTV
python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt

export TV_HOST=192.168.1.50              # your TV's IP address
launcher/build-and-install.sh            # build & install launcher
tools/theme.sh themes/prismui            # push PrismUI theme & backdrops
```

### Theme-Only on Stock CleanYourTV
`themes/prismui` ships `wallpaper.jpg` (`make_wallpaper.py`) and sets `"dock_glass": true`, so you can push it directly to an unmodified CleanYourTV build:

```bash
TV_HOST=192.168.1.50 tools/theme.sh themes/prismui
```

### Reset Theme
```bash
TV_HOST=192.168.1.50 tools/theme.sh --reset
```

---

## PrismUI Configuration Keys (`themes/prismui/config.json`)

| Key | Default | PrismUI Value | Description |
|---|---|---|---|
| `dock_liquid_glass` | `false` | `true` | 1:1 native-resolution slim dark Liquid Glass dock & top-bar pills |
| `dock_peek_row` | `false` | `true` | Lifts the dock slightly so the next row peeks underneath |
| `prism_backdrop` | `false` | `true` | Static 1:1 per-app cinema backdrops (`wallpapers/<package>.jpg`) + Prism gradient fallback |
| `columns` | `4` | `5` | 5-app dock row and 5-column app grid |
| `icon_only_buttons` | `false` | `false` | Keeps full Liquid Glass top-bar pills (**Inputs**, **Wi-Fi**, **Settings**) |
| `app_library` | `false` | `true` | Enables browsing and adding any installed app to Home |

---

## Tested On & Credits

- **Tested on:** TCL UnionTV (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), Android TV 9 (API 28).
- **Upstream project:** Built on [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv) — zero network permissions, all debloat tools and safety guards intact.
- **Licence:** MIT (code); artwork credits & CC0 notice in [`themes/prismui/CREDITS.md`](themes/prismui/CREDITS.md).
