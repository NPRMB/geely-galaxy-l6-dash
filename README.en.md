# Galaxy L6 Dash

[简体中文](README.md) | **English** | [Third-Party Notices](THIRD_PARTY_NOTICES.md)

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

> **Developed and built with assistance from Gemini4neon & DeepSeek V4.1**
>
> A **100% offline, strictly read-only** custom digital instrument cluster and hybrid energy center built for the **2024 Geely Galaxy L6 (125km 1.5T 3DHT, SA8155P G733, Flyme Auto `2026.24.1`, Android 11 / SDK 30)**.
>
> Companion open-source signal reference (2,108 real-vehicle calibrated VHAL / AdaptAPI signals): [**NPRMB/geely-galaxy-l6-vhal-signals**](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals)

---

## Safety & Disclaimer

1. **100% Read-Only Telemetry**:
   - Zero calls to VHAL `set()` or `ICarFunction.setFunctionValue()`.
   - The 24 body/comfort entries in `BodyControlCatalog.java` remain hard-locked behind `CONTROL_ENABLED = false` with no UI controls and no write endpoints.
2. **RAM-Only QNX Safety Boundary**:
   - Never mounts, modifies, or writes to `/apps`, and never kills or alters OEM `CMW_Cluster`, `EarlyTT`, `FUSA-ONEOS`, or `signature-unit-controller`.
   - The QNX overlay daemon runs exclusively in RAM (`/tmp`) with a built-in **4-second watchdog (`--watchdog-ms 4000`)** and clean `BYE` teardown: if the Android app crashes or stops streaming for 4 seconds, the overlay closes automatically and restores the OEM cluster immediately.
   - Strictly preserves pure-black (`#000000`) FUSA MISR CRC safe zones (top bar, bottom bar, and right-hand `(P)` region) to avoid OEM cluster integrity warnings.
3. **Disclaimer**:
   - Intended strictly for personal research and offline experimentation. **Never operate or interact with this app while driving.**
   - All risks arising from building, installing, or using this software rest solely with the user.

---

## Key Features

- **Dual-Channel Read-Only Telemetry (Root-Free)** (see the companion open-source signal library [**`NPRMB/geely-galaxy-l6-vhal-signals`**](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals) · [Full 2,108-Signal `CATALOG.md`](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals/blob/main/CATALOG.md) · [Machine-Readable `signals_verified.json`](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals/blob/main/signals_verified.json) for exact property IDs, scaling formulas, and AdaptAPI constants):
  - **Android HIDL VHAL**: Real-time 1.5T engine RPM, true `3DHT` physical gear (`D1/D2/D3`), hybrid power flow, total drive power, throttle/brake pedals, 4-wheel TPMS pressure & temperature, steering angle, turn signals, 6 parking radar zones, DOW blind-spot alerts, and 245 `CLUSTER_ADAS_*` signals.
  - **ECarX AdaptAPI (Read-Only Reflection)**: Factory-calibrated fuel percentage, EV/fuel/combined range, IPK vehicle speed, true odometer (ODO), and 4 drive modes (Smart / EV / Range-Extender / Performance).
- **Native `1920×532` QNX Cluster Projection (~2.17s Cold Start)**:
  - Renders via `ClusterPresentation` on hidden `displayId=1` and streams RLE32 frames over TCP `gcp/1` to QNX `dpy-2 (z=5)`, leaving OEM `dpy-1` `EarlyTT` hardware telltales unobstructed on top.
- **Two Independent Native Cluster Themes**:
  1. **GEELY Carbon 3-Dial Hybrid** (`assets/ui-cluster.html`): Symmetrical `x=960px` layout (non-linear power gauge, center speedometer, 6,000 RPM redline tachometer) with Morning White L6 top-down live lights & 3DHT power flow on the left and 4 drive modes & dual range on the right.
  2. **Galaxy L6 ADAS Rear SR** (`assets/ui-cluster-l6rear.html`): Real-time 60fps Canvas 2D curved 3-lane surroundings rendering powered by `CLUSTER_ADAS_*` signals (road curvature, lane types/colors, up to 11 surrounding moving objects, ACC/ICC set speed & headway, TSR speed limits, and blind-spot radar).
- **Head-Unit Energy Center (`assets/ui-main.html`)**:
  - 2x automotive DPI viewport with 17-frame offline-baked 3D Morning White L6 turntable (studio 3/4 view in P, top-down live driving view in D/R), cluster theme manager, and VHAL steering-wheel button blind-switch binding.
- **Platform Compatibility Note**: The sister **Geely Galaxy L7 (SA8155P / Flyme Auto)** shares the underlying signal architecture (note that the L7 passenger screen occupies `displayId=1` and requires adaptation).

---

## Current Status (`v1.0.0`) & Roadmap

`v1.0.0` has been verified on a real vehicle with road-calibrated telemetry and 2.17s cold-start projection. Remaining work in progress:
- [ ] **Media Widget**: Fix `android:exported` for `MediaMonitorService` and `SteeringKeyService` in `AndroidManifest.xml` and expand Flyme Auto music package detection.
- [ ] **Navigation Widget**: Adapt head-unit Amap (`com.autonavi.minimap` + `ecarx.naviservice`) notification and live broadcast parsing.

---

## Installation & Build

### Prebuilt APK (Recommended)
Download the vehicle-tested `g733-dash-v1.apk` directly from [**Releases**](https://github.com/NPRMB/geely-galaxy-l6-dash/releases).

### Build from Source (Windows PowerShell)
Built with a lightweight, Gradle-free script [`build.ps1`](build.ps1) (requires JDK 8+). Place locally obtained Android SDK 30 tools in `tools/`:

```text
tools/
├── android-30.jar               # Android SDK Platform 30 android.jar
├── r8.jar                       # R8 / D8 compiler jar
└── build-tools/
    ├── aapt2.exe
    ├── zipalign.exe
    └── lib/apksigner.jar
```

Run from the repository root:

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

On first run, a local debug keystore is auto-generated at `tools/g733_debug.jks` and the signed APK is output to `dist/g733-dash-v1.apk`.

### Desktop Offline Preview
```bash
python dev/preview.py 8765
```
Open `http://127.0.0.1:8765` to preview the UI locally with the real-vehicle snapshot in `dev/mock.json`.

---

## Acknowledgments

- **AI-Assisted Development & Build**: Developed, calibrated, and built with assistance from **Gemini4neon** and **DeepSeek V4.1**.
- **Open-Source Projects & References**:
  - [**mmwtl/AtlasDim**](https://github.com/mmwtl/AtlasDim) (MIT) for the QNX Screen overlay daemon design and base `ghudbridgelited-dim`.
  - [**Salat39/GInputBridge**](https://github.com/Salat39/GInputBridge), [**mmwtl/AtlasDim**](https://github.com/mmwtl/AtlasDim), and [**GarfiledXu/dendron**](https://github.com/GarfiledXu/dendron) for public QNX debug interface references.
  - [**DomeenoH/galaxy-l6-3d**](https://github.com/DomeenoH/galaxy-l6-3d) for the Galaxy L6 3D showcase model used to offline-bake the transparent vehicle sprites.
- See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for full license texts and notices.

---

## License

- Original source code, UI, and documentation in this repository are released under the [**MIT + NO CLAUDE License (`MITNC-1.0`)**](LICENSE) ([`the-shop/mitnc`](https://github.com/the-shop/mitnc), `SPDX: LicenseRef-MITNC-1.0`) — a **source-available** license granting MIT-style permissions to everyone except **Anthropic, PBC** (and its affiliates, crawlers, and training/evaluation systems).
- Bundled third-party components (such as `assets/g733_dash_dim_dpy2.bin` derived from `mmwtl/AtlasDim`) remain governed by their respective original licenses as documented in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
