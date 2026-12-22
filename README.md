# Limitless Dragoon

**Version 1.0**

**Limitless Dragoon** is an actively maintained, AI-assisted fork of **Severed Chains**, the *Legend of Dragoon* PC port, maintained by **qmqz** with **Google Gemini**.

## Vision

Upstream Severed Chains proved that *The Legend of Dragoon* could run natively in Java without an emulator, but left critical memory leaks, Steam Deck/Linux breakage, long-standing gameplay bugs, and modern modding/remastering requests sitting unaddressed.

This fork takes a practical, player- and modder-first approach:
- **Fix what's broken** — eliminate native/GPU memory leaks, atomic-save corruption risks, Steam Deck launcher/input bugs, and combat/UI regressions.
- **Modernize the engine** — clean OpenGL/GLES backends, 4K background layer manifests, compressed DDS/KTX2 textures, async streaming, HD `.mp4/.mkv/.webm` FMVs, and `.opus`/`.ogg` music overrides.
- **Respect players' time** — built-in combat turbo, battle retry on Game Over, auto-addition presets & timing feedback, enemy info cards, encounter-rate scaling, list wrap-around, and expanded translations.
- **Embrace modern tooling** — built openly with AI assistance, backed by automated JUnit tests, and licensed under AGPL-3.0.

---

## Key Updates & Fixes

See [RELEASE_NOTES.md](RELEASE_NOTES.md) for the full changelog.

- **Steam Deck, Linux & macOS:** Fixed `-Xmx2G -ea` JVM launcher ordering (`#2913`), added a draft Flatpak manifest (`#1144`), enabled Steam Input virtual keyboard filtering (`#2513`, `#2891`), and added transition diagnostics (`#2697`).
- **Memory & Stability:** Fixed `stbi_load` native leaks (~33 MB per 4K PNG), GPU/VRAM/OpenAL/SDL handle leaks, `EngineStates` teardown order (`#2942`), `IsoReader` file locking, and thread-safe unpacker structures.
- **Saves, Configs & UI:** Atomic writes for saves and configs, shop/party-swap/menu/controller-icon fixes (`#2943`, `#2931`, `#295`, `#2854`, `#2839`, `#2916`), wrap-around battle lists (`#2918`), battle item sorting (`#2646`), and **Retry Battle** on Game Over.
- **Combat & Scripting:** Fixed hit/avoid/elemental/Dragoon Space formulas, addition timing & trainer bugs (`#2940`, `#2922`, `#2923`), `TurnOrderMod` safety + CRT exclusion, dynamic collision geometry, and `ScriptSubfuncRegistry` for collision-free modded script functions.
- **Audio & FMV:** External `.opus`/`.ogg` BGM overrides (`mods/<mod>/music/<songId>.*`) with automatic PSX `Sequencer` fallback, expanded reverb buffer, per-FMV `XaAdpcm` decoding, and streaming HD FMV overrides (`mods/<mod>/fmv/<name>.{mp4,mkv,webm}`).
- **Renderer & 4K Remastering:** Deduplicated GL/GLES backend (`GlCommonBase`), dirty-rect VRAM uploads, ranged UBOs, `SubmapLayerManifest` for registered 4K bases/cutouts/alternate states, DDS/KTX2 textures, and async PBO streaming.
- **Player QoL & Languages:** Persisted settings for combat turbo (`1x–4x`), auto-addition presets, timing feedback (`#2888`), enemy info card, encounter-rate multiplier, boat-rocking toggle, VSync mode, and status miss text (`#2634`), plus **Italian (`it`)** and **Brazilian Portuguese (`pt_BR`)** translations (`#2881`) alongside English (`en`) and Polish (`pl`).

---

## Auto-Updates

Built-in update checks point to [`qmqz/Severed-Chains/releases`](https://github.com/qmqz/Severed-Chains/releases) by default. When a new release is available, an **Update Available** prompt appears on the title screen while preserving your saves, mods, ISOs, and configs.

- Disable update checks: pass `-Dseveredchains.updateRepo=off` (or set `SEVERED_CHAINS_UPDATE_REPO=off`).
- Point to another fork: pass `-Dseveredchains.updateRepo=owner/repo`.

---

## Building from Source

**Requirements:** Java 25 and your own legal *The Legend of Dragoon* PS1 disc images (`.bin`/`.cue` or `.iso`).

```bash
git clone https://github.com/qmqz/Severed-Chains.git
cd Severed-Chains
```

1. Place your disc images in `isos/` (and any mods in `mods/`).
2. Build and run from the root folder (`!build` and `!run` sit at the top of the file list):
   ```bash
   # Windows (double-click !build.bat, then !run.bat — !run.bat also auto-builds if needed)
   !build.bat
   !run.bat

   # Linux / macOS / Steam Deck (pass --test to !build.sh to run unit tests too)
   bash !build.sh
   bash !run.sh
   ```

*(You can also run Gradle directly with `.\gradlew.bat clean check` on Windows or `./gradlew clean check` on Linux/macOS.)*

---

## License, Attribution & Legal

- **License:** GNU Affero General Public License v3.0 ([LICENSE](LICENSE)). Corresponding source code for any distributed build must be made available under AGPL-3.0.
- **Fork Notice (AGPL-3.0):** Modified fork of [`Legend-of-Dragoon-Modding/Severed-Chains`](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) (base commit `f69e89944`, modified `2026-12-21`). Original author credits and third-party notices are preserved in [CREDITS](CREDITS), [credits.txt](credits.txt), and source file headers.
- **Assets:** This repository contains no official *Legend of Dragoon* code or copyrighted assets; game data is extracted at runtime from user-supplied disc images.
