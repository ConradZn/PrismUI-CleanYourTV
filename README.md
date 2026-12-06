<p align="center">
  <img src="themes/prismui/screenshot.jpg" alt="PrismUI Theme for CleanYourTV — tvOS 26 Liquid Glass dock and dynamic cinema backdrop" width="840">
</p>

<h1 align="center">PrismUI Theme for CleanYourTV</h1>

<p align="center">
  A clean <strong>tvOS 26 Liquid Glass</strong> theme and lightweight launcher extension built on top of <a href="https://github.com/Gathin23/cleanyourtv">CleanYourTV</a>.<br>
  Real-time optical glass refraction · 5-app dock with peeking grid row · Dynamic per-app cinema backdrops · Low-RAM friendly (tested on 1 GB Android TV 9)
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

Each streaming app crossfades smoothly into its own animated cinema backdrop that **refracts and magnifies live through the clear dark Liquid Glass dock**, while other apps fall back to a soft drifting Prism aurora.

---

## What Was Added

Built as clean, opt-in switches on top of `Gathin23/cleanyourtv` — zero network permissions, zero telemetry, zero blur-library overhead:

### 1. Physical Liquid Glass Engine — Dock & Top-Bar Buttons (`dock_liquid_glass`)
Implemented in [`LiquidGlassLens.java`](launcher/app/src/main/java/com/gathin/tvhome/LiquidGlassLens.java), [`DockDecoration.java`](launcher/app/src/main/java/com/gathin/tvhome/DockDecoration.java), and [`LiquidGlassPillDrawable.java`](launcher/app/src/main/java/com/gathin/tvhome/LiquidGlassPillDrawable.java):
- **True Snell's Law SDF bezel refraction:** Precomputes per-pixel rounded-rectangle Signed Distance Field normals and non-linear convex edge bending (`u^2.35`) with fast fixed-point bilinear sub-pixel interpolation — crystal-clear unblurred center with molten curved glass bending along every edge and corner.
- **RGB chromatic dispersion:** Separates Red (`1.12×`), Green (`1.00×`), and Blue (`0.88×`) refraction channels along the curved bezel for authentic optical glass prism dispersion.
- **Directional Fresnel speculars:** Sharp diagonal corner glints and a `1.1dp` specular rim on both the **5-app Dock** and all **Top-Bar Pill Buttons** (**Inputs**, **Wi-Fi**, **Settings**).

### 2. 5-App Dock + Peeking Grid Row (`columns: 5`, `dock_peek_row`)
Implemented in [`MainActivity.java`](launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java) and [`Config.java`](launcher/app/src/main/java/com/gathin/tvhome/Config.java):
- **5-slot Liquid Glass dock** with the top edge of the next row of apps peeking out cleanly underneath — matching the tvOS 26 home screen geometry.
- Pressing **Down** smoothly reveals the rest of your installed apps without shrinking dock tiles.

### 3. Live Auto-Updating Streaming Backdrops & Animated Prism Aurora (`prism_backdrop`, `live_backdrops`)
Implemented in [`PrismBackdropView.java`](launcher/app/src/main/java/com/gathin/tvhome/PrismBackdropView.java) and [`LiveBackdropFetcher.java`](launcher/app/src/main/java/com/gathin/tvhome/LiveBackdropFetcher.java):
- **Opt-in live release updates (`live_backdrops: true`):** Automatically refreshes 16:9 HD backdrops once every 12 hours directly from official public YouTube Atom RSS feeds (**Netflix**, **Prime Video**, **YouTube / National Geographic 4K**, **Apple TV**, **Disney+**, **Max**) with **zero API keys, zero accounts, and zero telemetry**. *(Note: uses `android.permission.INTERNET` only when `live_backdrops` is enabled; set `"live_backdrops": false` for 100% offline operation.)*
- **Bundled offline cinema backdrops (CC0):** Ships original 16:9 backdrops in `themes/prismui/wallpapers/` for Prime Video, Netflix, and YouTube as instant offline fallbacks, plus a low-RAM (~58 KB) animated drifting Prism aurora for other apps.
- **Safe Ken Burns motion:** Smoothly crossfades (`380 ms`) with clamped zoom/pan drift (`1.07×–1.12×`) so edges never slide into view, paused automatically off-screen and frozen under `reduced_motion`.

### 4. Liquid Glass Top-Bar Pills (Labels Preserved)
- Applies live SDF optical refraction directly to **Inputs**, **Wi-Fi**, and **Settings** via `LiquidGlassPillDrawable`, keeping full labels intact (`icon_only_buttons: false`, `icon_only_inputs: false`).

---

## Optional: Apple TV Font (SF Pro Display)

This repository ships the open-source **Outfit** typeface for licensing compliance and **does not redistribute Apple's proprietary San Francisco font**.

If you build on **macOS** for your own personal TV, you can swap in your local system **Apple SF Pro Display** (`/System/Library/Fonts/SFNS.ttf`) — pinned to optical size `28` (Display) with variable weights `100–700` and full Latin / Czech / Central European diacritics (~131 KB subset) — in one command before building:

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

### Prerequisites
- Android TV or Google TV (Android 8.0 / API 26+) on the same Wi-Fi with **USB debugging** enabled.
- Python 3, JDK 17–22, and Android SDK platform 34 + build-tools 34 (or Docker via `tools/docker-build.sh`).

### Full PrismUI Experience (Liquid Glass Dock + Peeking Row + Dynamic Backdrops)

```bash
git clone https://github.com/ConradZn/PrismUI-CleanYourTV.git
cd PrismUI-CleanYourTV
python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt

export TV_HOST=192.168.1.50              # your TV's IP address
launcher/build-and-install.sh            # build & install launcher
tools/theme.sh themes/prismui            # push PrismUI theme & backdrops
```

### Theme-Only on Vanilla CleanYourTV
`themes/prismui` also ships a procedural `wallpaper.jpg` (`make_wallpaper.py`) and sets `"dock_glass": true`, so you can push it directly to an unmodified CleanYourTV build:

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
| `dock_liquid_glass` | `false` | `true` | Physical SDF Liquid Glass optical refraction + RGB dispersion on dock & top-bar pills |
| `dock_peek_row` | `false` | `true` | Lifts the dock slightly so the top edge of row 2 peeks underneath |
| `prism_backdrop` | `false` | `true` | Per-app cinema backdrops (`wallpapers/<package>.jpg`) + animated Prism aurora fallback |
| `live_backdrops` | `false` | `true` | Auto-refreshes Netflix/Prime/YouTube/Apple TV/Disney+/Max stills every 12h (zero API keys) |
| `columns` | `4` | `5` | 5-app dock row and 5-column app grid |
| `dock_even_padding` | `false` | `true` | Concentric rounded corners around the dock tiles |
| `icon_only_buttons` | `false` | `false` | Keeps full frosted top-bar pills (**Inputs**, **Wi-Fi**, **Settings**) |
| `app_library` | `false` | `true` | Enables browsing and adding any installed app to Home |

---

## Tested On & Credits

- **Tested on:** TCL UnionTV (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), Android TV 9 (API 28).
- **Upstream project:** Built on [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv) — all debloat tools, safety guards, and TV device lists stay intact and synced via `upstream`.
- **Licence:** MIT (code); artwork credits & CC0 notice in [`themes/prismui/CREDITS.md`](themes/prismui/CREDITS.md).
