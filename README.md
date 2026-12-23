# Limitless Dragoon

**Version 1.0.8**

**Limitless Dragoon** is a native PC port of *The Legend of Dragoon* maintained by **qmqz**. It runs in Java without an emulator.

## Vision

Limitless Dragoon focuses on four priorities for players and modders.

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

Built-in update checks point to [`qmqz/Limitless-Dragoon/releases`](https://github.com/qmqz/Limitless-Dragoon/releases) by default. When a new release is available, an **Update Available** prompt appears on the title screen while preserving your saves, mods, ISOs, and configs.

- Disable update checks: pass `-Dlimitlessdragoon.updateRepo=off` (or set `LIMITLESS_DRAGOON_UPDATE_REPO=off`).
- Point to another fork: pass `-Dlimitlessdragoon.updateRepo=owner/repo`.

---

## Playing a downloaded release

New release archives target Windows x64. Extract the whole archive, place your disc images in `isos/`, and double-click `!run.bat`. Allow the first launch to finish setting up Java 25.

The game is already built. Use `!build` only if you want to recompile the included source. After a successful build, `!run` uses your local build.

### 4K texture pack (optional)

The 4K texture upscale for the PC version is a separate 17.4 GB download. All three links have the same ZIP, so you only need one. If Google Drive says the download quota is exceeded, try another link.

- [Gofile](https://gofile.io/d/crpdJMma)
- [Google Drive, mirror 1](https://drive.google.com/file/d/155Kqd_8Zz4Wp4F78euRrTeIS7TuZz8JN)
- [Google Drive, mirror 2](https://drive.google.com/file/d/1rzS8Kf7EfO6FklUL64g046wryIdS2gvq)

The pack is made for the US version of the game. To add it to Limitless Dragoon 1.0.8:

1. Close the game and extract the whole pack into the folder that contains `!run.bat`. Let the folders merge. If you're asked to replace `HDMenus-v09.jar`, choose **Skip**, because Limitless Dragoon includes a newer version.
2. In the `mods` folder, delete these older files from the pack. Limitless Dragoon already includes their replacements: `ArenaHD-v11.jar`, `OriginalDart-v05.jar`, `PartyField-v01.jar`, `Transitions-v01.jar`, `WaterFX-v03.jar` and `WorldFX-v01.jar`.
3. Check that `Disc1-4K`, `Discs2-4-4K` and `ArenaHD` are next to `!run.bat`. Leave the ZIP files inside the first two folders closed.
4. Start the game with `!run.bat`.

### Opening the options

Press **Esc** in towns, on the world map or during your turn in battle to open the options. Gameplay extras are on the **Optional Extras** page. Press **Esc** again to go back.

On a controller, press Select (also called Back, View, Share, Create or -) in towns and on the world map, or Start during your turn in battle. Press B (Circle) to go back. You can change these buttons under Options, Controls.

## Running Limitless Dragoon from Source

**Start with `!run`.** It builds the game automatically if there’s no game JAR in `build/libs/`. On later launches it reuses the existing build. Run `!build` after changing the source or pulling updates.

### First launch

```bash
git clone https://github.com/qmqz/Limitless-Dragoon.git
cd Limitless-Dragoon
```

In the `Limitless-Dragoon` folder, create `isos/` and put your own PS1 disc images (`.bin`/`.cue` or `.iso`) there. Put optional mods in `mods/`. The launcher reads both folders from the project root, even if you see folders with the same names under `build/libs/`.

- **Windows** — Double-click `!run.bat`. The build script can download Amazon Corretto JDK 25 into `jdk25/` if Java is missing.
- **Linux, macOS or Steam Deck** — Install JDK 25 and run `bash './!run.sh'` from the project folder.

### Rebuilding and testing

Run these commands from the project folder. A normal build skips tests and leaves the game closed. Use `!run` to play afterward.

| Task | Windows (PowerShell) | Linux, macOS or Steam Deck (Bash) |
| --- | --- | --- |
| Launch the game | `.\!run.bat` | `bash './!run.sh'` |
| Rebuild | `.\!build.bat` | `bash './!build.sh'` |
| Rebuild and run tests | `.\!build.bat --test` | `bash './!build.sh' --test` |

---

## License, Attribution & Legal

- **License:** GNU Affero General Public License v3.0 ([LICENSE](LICENSE)). Corresponding source code for any distributed build must be made available under AGPL-3.0.
- **Fork Notice (AGPL-3.0):** Limitless Dragoon is a modified fork of the [original project](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) (base commit `f69e89944`, modified `2026-12-21`). Original author credits and third-party notices are preserved in [CREDITS](CREDITS), [credits.txt](credits.txt), and source file headers.
- **Assets:** This repository contains no official *Legend of Dragoon* code or copyrighted assets; game data is extracted at runtime from user-supplied disc images.
