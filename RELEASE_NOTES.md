# Limitless Dragoon 2.1.5

![Overworld 3D Skybox & Horizon Camera](https://raw.githubusercontent.com/qmqz/Limitless-Dragoon/main/docs/images/overworld-skybox-2.1.5.jpg)

## Highlights

### 3D Procedural Overworld Skybox (PC & Android)
- Replaced the black void above the overworld horizon with a true 3D procedural skybox rendered at the far plane (`z = 1.0`) with hardware Early-Z culling (zero texture fetches, minimal GPU cost on mobile).
- Features animated 3D-projected cumulus clouds with directional sun-lit golden rims and cool shaded undersides, warm golden crepuscular sun shafts, interleaved dithering (zero OLED banding), and per-continent atmospheric palettes (including dusk/stars on Gloriano and cosmic starlight on Endiness).
- Smoothly crossfades into the 2D world map when zooming out or using Coolon warp, without any 4:3 parchment rectangle artifact.

### Optional World Map Camera Modes (`Classic` / `Horizon` / `First-Person`)
- Added **Options → Graphics → World Map Camera** (`Classic`, `Horizon`, `First-Person`), defaulting to `Classic`.
- **Horizon** provides a low over-the-shoulder view showcasing the 3D skybox, distant landmarks, and trails; **First-Person** places the camera at Dart's eye level (hiding Dart's model and shadow).
- Smoothly aligns behind Dart as you walk, supports continuous 360° free-look panning with **R / T (L1 / R1)** while standing still (auto-recentering when you walk again), and lets **Zoom In / Out (R2 / L2)** cycle live between views.
- Bypassed PS1's whole-triangle near-cull during Horizon/First-Person modes (on both PC and Android, including `WorldFX` ocean) so foreground ground and water clip smoothly right to the screen edge.

### In-App Android Auto-Updater
- Tapping **Update** on the Android title screen now downloads `Limitless_Dragoon_Android.apk` directly into an Android `PackageInstaller` session with live progress and installs in place while preserving saves and HD art (opening Android's "Install unknown apps" permission screen first if needed).
- Hardened against backgrounded downloads, OEM-dismissed confirmation sheets, title-screen re-entry, and HTTP gzip length mismatches.

### Bug Fixes
- **Dynamic Resolution preset switching (2.1.4 regression):** Fixed changing the Dynamic Resolution dropdown in Options locking out resize triggers until restart, and added legacy 1-byte boolean config migration when upgrading from 2.1.3 or earlier.
- **Android `ModGl` program cache:** Invalidated cached `activeProgramId` on `glDeleteProgram()`.
- **Android 8/9+ compatibility:** Verified clean against `minSdk 26` (`ApiSurfaceCheck` and `checkLinks` clean).
