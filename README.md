# Limitless Dragoon

**Version 2.0**

**Limitless Dragoon** is a native port of *The Legend of Dragoon* for PC and Android, maintained by **qmqz**. It runs without an emulator.

## Play on your Android phone

You can start with nothing on your phone. There is no need for a second app or an emulator.

**What you need**

- A phone with Android 8 or newer and a 64-bit processor. Version 2.0 has only been tested on one phone, a Pixel 11 Pro XL, so other phones may have problems.
- Disc files made from your own US copy of *The Legend of Dragoon*, one for each of the four discs. **The game isn't included**, and the app can't start without all four.
- Free space: about 10 GB without the HD art, or about 18 GB with it. You get about 5 GB of that back when you delete the disc files after setup.

**Put your disc files on the phone**

1. Connect your phone to your computer with a USB cable.
2. On the phone, choose file transfer if it asks what the cable is for.
3. Copy your four disc files into the phone's **Download** folder.

Files that end in `.bin` are the right kind. An `.iso` or `.img` file only works if it is a full raw copy of the disc, and many `.iso` files aren't. The app can't use `.cue`, `.chd`, `.zip` or `.7z` files. If your discs are zipped, unzip them first.

**Install the game**

1. On your phone, open the [Limitless Dragoon releases page](https://github.com/qmqz/Limitless-Dragoon/releases/latest).
2. Under **Assets**, tap `Limitless_Dragoon_Android.apk`.
3. If your browser warns about this type of file, choose to download it anyway.
4. When the download finishes, tap the file to open it.
5. If your phone says your browser can't install apps, tap **Settings**, turn on the permission for your browser, and go back.
6. Tap **Install**.

Google Play Protect may warn that it doesn't know this app. That's because the app comes from this page and not from the Play Store. The warning may offer to scan the app, and you can let it. Only continue if you downloaded the file from the releases page above.

**Set up the game**

1. Open **Limitless Dragoon**.
2. The app asks to enable shared storage. Tap **Enable access**, turn on the switch, and go back to the app. This keeps your saves if you ever uninstall the game.
3. Tap **Select disc images**.
4. Choose all four disc files. You can hold your finger on the first one to select several, or add them one at a time.
5. Wait until all four discs show a file name. The app makes its own copy of each file.
6. If you want the HD art, connect to Wi-Fi and tap **Download HD art**. It's 6.9 GB, and it downloads and unpacks by itself. You can pause it and continue later. You can also skip this and play with the original art.
7. Tap **Start**. If a note about graphics appears, tap **Start** again.
8. Wait while the game prepares its files. This only takes long the first time. Keep the app open until the title screen appears.

When the game works, you can delete the disc files from your **Download** folder and from `Documents/Limitless Dragoon/ISOs`. The game doesn't need them again unless you reinstall it. Keep your own copies on your computer.

**Open setup again**

Hold your finger on the Limitless Dragoon icon, then tap **Setup and HD art**.

**Bring a save over from your PC**

1. On your PC, open the `saves` folder in your Limitless Dragoon folder. Each campaign has its own folder there.
2. Connect your phone with a USB cable.
3. Copy the campaign's whole folder into `Documents/Limitless Dragoon/Saves` on your phone. You need shared storage turned on for this.
4. Start the game on your phone and load the campaign. If a save says it needs a mod, such as Dragoon Modifier, it can't be opened on your phone. Keep the original save on your PC.

**If something goes wrong**

- **A disc says "wrong region".** The app only works with the US version of the game.
- **A file is listed as unrecognized.** It isn't a raw copy of a Legend of Dragoon disc. Use the `.bin` file, not the `.cue` file.
- **The button says "Continue anyway".** At least one disc is still missing. The game waits until it has all four.
- **It says there isn't enough free space.** Delete something else from your phone and open the game again.
- **The game closes while starting.** Open it again. It tries a safer graphics mode by itself.
- **The picture looks broken.** Open setup again, turn on **Compatibility renderer**, and restart the game.
- **It still doesn't work.** [Report the problem](https://github.com/qmqz/Limitless-Dragoon/issues) with the name of your phone. If you can, add the files from `Documents/Limitless Dragoon/logs`.

---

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

This section is about the PC version. The Android version doesn't check for updates. To update it, download the new `Limitless_Dragoon_Android.apk` and install it over the old one.

Built-in update checks point to [`qmqz/Limitless-Dragoon/releases`](https://github.com/qmqz/Limitless-Dragoon/releases) by default. When a new release is available, an **Update Available** prompt appears on the title screen while preserving your saves, mods, ISOs, and configs. Because it leaves the `mods` folder alone, you need to copy updated mods from the new ZIP yourself. The release notes say when that's needed.

- Disable update checks: pass `-Dlimitlessdragoon.updateRepo=off` (or set `LIMITLESS_DRAGOON_UPDATE_REPO=off`).
- Point to another fork: pass `-Dlimitlessdragoon.updateRepo=owner/repo`.

---

## Playing a downloaded release on PC

Pick the download for your computer, extract the whole archive, and place your disc images in `isos/`. The first launch downloads Java 25 (about 220 MB), so let it finish.

| Computer | Download | Start the game |
| --- | --- | --- |
| Windows | `Limitless_Dragoon_Windows.zip` | Double-click `!run.bat` |
| Linux (x64) | `Limitless_Dragoon_Linux.tar.gz` | Run `./launch.sh` in a terminal |
| Steam Deck | `Limitless_Dragoon_Steam_Deck.tar.gz` | Add `launch.sh` to Steam as a non-Steam game |
| Mac with an Apple chip | `Limitless_Dragoon_MacOS_M1.tar.gz` | See below |
| Mac with an Intel chip | `Limitless_Dragoon_MacOS_Intel.tar.gz` | See below |

**On a Mac**, move the extracted folder out of Downloads. Open Terminal, type `bash` and a space, drag `launch.sh` into the window and press Return. If macOS blocks something, open System Settings, Privacy & Security, click **Open Anyway** and start the game again. The Mac version has not been tested on a real Mac yet.

The game is already built. Use `!build` only if you want to recompile the included source. After a successful build, `!run` uses your local build.

### 4K texture pack (optional)

The 4K texture upscale for the PC version is a separate 17.4 GB download. All three links have the same ZIP, so you only need one. If Google Drive says the download quota is exceeded, try another link.

- [Gofile](https://gofile.io/d/crpdJMma)
- [Google Drive, mirror 1](https://drive.google.com/file/d/155Kqd_8Zz4Wp4F78euRrTeIS7TuZz8JN)
- [Google Drive, mirror 2](https://drive.google.com/file/d/1rzS8Kf7EfO6FklUL64g046wryIdS2gvq)

The pack is made for the US version of the game. To add it to Limitless Dragoon 2.0:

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

## Credits

- **Severed Chains** is the engine this project is built on, made by the [Legend of Dragoon Modding community](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains).
- **dracinn** made [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android), which the Android version is built on. It's licensed under AGPL-3.0, the same license as this project. We changed it to run Limitless Dragoon and added the HD art, HD arenas and new touch controls. Thank you, dracinn.

More credits are in [CREDITS](CREDITS) and [credits.txt](credits.txt).

---

## License, Attribution & Legal

- **License:** GNU Affero General Public License v3.0 ([LICENSE](LICENSE)). Corresponding source code for any distributed build must be made available under AGPL-3.0.
- **Fork Notice (AGPL-3.0):** Limitless Dragoon is a modified fork of the [original project](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) (base commit `f69e89944`, modified `2026-12-21`). Original author credits and third-party notices are preserved in [CREDITS](CREDITS), [credits.txt](credits.txt), and source file headers.
- **Assets:** This repository contains no official *Legend of Dragoon* code or copyrighted assets; game data is extracted at runtime from user-supplied disc images.
