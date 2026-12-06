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

### 1. True tvOS 26 Liquid Glass Dock (`dock_liquid_glass`)
Implemented in [`DockDecoration.java`](launcher/app/src/main/java/com/gathin/tvhome/DockDecoration.java):
- **Live optical refraction:** Uses a hardware-accelerated `BitmapShader` mapped from the active backdrop with subtle lens magnification (`1.045×` / `1.14×`) centered on the dock capsule.
- **Clear dark crystal glass:** Transparent dark optical tint (never milky/cloudy white) so artwork behind the dock stays rich and dimensional.
- **Specular edge craft:** Whisper-thin top/bottom curved specular highlights, concentric corners (`dock_even_padding`), soft outer contact shadow, and a crisp `1.15dp` glass rim.

### 2. 5-App Dock + Peeking Grid Row (`columns: 5`, `dock_peek_row`)
Implemented in [`MainActivity.java`](launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java) and [`Config.java`](launcher/app/src/main/java/com/gathin/tvhome/Config.java):
- **5-slot Liquid Glass dock** with the top edge of the second row of apps peeking out cleanly underneath — matching the tvOS 26 home screen geometry.
- Pressing **Down** smoothly reveals the rest of your installed apps without shrinking dock tiles.

### 3. Dynamic Per-App Cinema Backdrops & Animated Prism Aurora (`prism_backdrop`)
Implemented in [`PrismBackdropView.java`](launcher/app/src/main/java/com/gathin/tvhome/PrismBackdropView.java):
- **Per-app backdrops:** Automatically loads `themes/prismui/wallpapers/<package>.jpg` whenever you focus an app, crossfading smoothly (`380 ms`) with subtle Ken Burns drift and updating the Liquid Glass refraction live.
- **Included backdrops (CC0, original AI-generated scenes, no copyrighted IP):**
  - `com.amazon.amazonvideo.livingroom.jpg` — Prime Video
  - `com.netflix.ninja.jpg` — Netflix
  - `com.google.android.youtube.tv.jpg` — YouTube
- **Animated Prism aurora fallback:** Any app without a dedicated backdrop fades into a low-RAM (~58 KB, `160×90` upscaled with bilinear filtering) drifting cyan / violet / magenta / sapphire ambient canvas. Pauses automatically off-screen and freezes cleanly under `reduced_motion`.
- **Easy to customize:** Drop any 16:9 dark JPEG named `<package.name>.jpg` into `themes/prismui/wallpapers/` and push the theme.

### 4. Original Top-Bar Pills Kept Intact
- Preserves the full frosted top-bar pills (**Inputs**, **Wi-Fi**, **Settings**) with their labels (`icon_only_buttons: false`, `icon_only_inputs: false`).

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
| `dock_liquid_glass` | `false` | `true` | Clear dark tvOS 26 Liquid Glass dock with live optical backdrop refraction |
| `dock_peek_row` | `false` | `true` | Lifts the dock slightly so the top edge of row 2 peeks underneath |
| `prism_backdrop` | `false` | `true` | Per-app cinema backdrops (`wallpapers/<package>.jpg`) + animated Prism aurora fallback |
| `columns` | `4` | `5` | 5-app dock row and 5-column app grid |
| `dock_even_padding` | `false` | `true` | Concentric rounded corners around the dock tiles |
| `icon_only_buttons` | `false` | `false` | Keeps full frosted top-bar pills (**Inputs**, **Wi-Fi**, **Settings**) |
| `app_library` | `false` | `true` | Enables browsing and adding any installed app to Home |

---

## Tested On & Credits

- **Tested on:** TCL UnionTV (`TCL-EU-RT2841-S1`, Realtek RT2841, `low_ram=true`), Android TV 9 (API 28).
- **Upstream project:** Built on [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv) — all debloat tools, safety guards, and TV device lists stay intact and synced via `upstream`.
- **Licence:** MIT (code); artwork credits & CC0 notice in [`themes/prismui/CREDITS.md`](themes/prismui/CREDITS.md).
