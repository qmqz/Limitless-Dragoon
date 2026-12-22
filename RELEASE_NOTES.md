# Release Notes — Limitless Dragoon 1.0

Download **one archive** for your platform and extract it fully. Place your disc images in `isos/`. On Windows, double-click **`!run.bat`**. On Linux, Steam Deck or macOS, run `bash './!run.sh'`. Only use `!build` to recompile the included source.

All five downloads include **ArenaHD v13** and **Transitions v02** in `mods/`. For macOS, choose `MacOS_M1` for Apple silicon or `MacOS_Intel` for Intel.

Limitless Dragoon is the new name of the `qmqz` fork of Severed Chains ([`qmqz/Limitless-Dragoon`](https://github.com/qmqz/Limitless-Dragoon)). The engine/mod API version stays at `3.0.0`, so existing mods still load.

**Date:** `2026-12-21`  
**Base Upstream Commit:** `f69e89944` (`Legend-of-Dragoon-Modding/Severed-Chains`)  
**License:** AGPL-3.0 (all original `LICENSE`, `credits.txt`, `CREDITS`, and third-party/BSD source notices preserved)

This release consolidates **Waves 1–8** plus follow-up integration fixes across stability, memory safety, Steam Deck/Input support, audio/FMV playback, 4K remastering pipelines, player QoL, community translations, and modding architecture.

---

## Fork Info, Splash Attribution & Auto-Updates
- Established the independent fork at [`qmqz/Limitless-Dragoon`](https://github.com/qmqz/Limitless-Dragoon) with full AGPL-3.0 fork disclosure and upstream credit in `README.md`.
- Replaced the upstream intro splash badge/image (`noslop.png` removed) with fork attribution text (`modified by qmqz and google's amazing gemini ai model`) in `unpacker.en.lang` and `unpacker.pl.lang`.
- Redirected `Updater` auto-update checks to `qmqz/Limitless-Dragoon` by default (`Updater.DEFAULT_UPDATE_REPO`), configurable via `-Dlimitlessdragoon.updateRepo` or `LIMITLESS_DRAGOON_UPDATE_REPO` (set to empty/`off`/`none` to disable). Redirected `AboutScreen` GitHub/Issues links to `qmqz/Limitless-Dragoon`. Fixed duplicate update callbacks and non-2xx HTTP parsing; hardened `UpdaterApplication` shutdown, progress throttling, and GNU tar filename bounds.
- Switched `DiscordRichPresence` to the dedicated Limitless Dragoon Discord application (configurable via `-Dlimitlessdragoon.discord.appId` / `LIMITLESS_DRAGOON_DISCORD_APP_ID`), added safe shutdown handling, and prevented native handle leaks on timeout.
- Updated `build.gradle`, launchers, and GitHub Actions CI workflows (Java 25 + JavaFX alignment, `runtimeClasspath` packaging, `clearOutput` glob fix, `launch.conf` included on Windows, Actions v4).

## Steam Deck, Linux & macOS Fixes
- Moved `-Xmx2G -ea` **before** the main class across `launch.bat`, `launch-linux.sh`, `launch-macos.sh`, and `launch-steamdeck.sh` (renamed scripts to `.sh`, upstream `#2913`).
- Removed hardcoded `jdk25.0.0_36` checks and stray label spaces in `launch.bat`.
- Added draft Flatpak manifest and documentation (`flatpak/io.github.qmqz.LimitlessDragoon.yml`, upstream `#1144`).
- Enabled `IgnoreSteamInputMode.VIRTUAL_KEYBOARD_ID` filtering (including `TEXT_INPUT`) so Steam Input virtual keyboards no longer double-fire or disrupt menus without disabling real controllers (upstream `#2513`, `#2891`).
- Guarded SDL display/window null paths, rumble/deadzone zero divisors, and `isActionPressed()` synchronization; added optional `TransitionDebug` tracing for diagnosing Linux/Steam Deck battle transitions (upstream `#2697`).

## Memory, Leaks & Stability
- Fixed `stbi_load*` native memory leaks in `Image` (~33 MB leaked per 4K PNG) and cross-allocator frees in `TextureBuilder`/`SdlWindow` (switched to `stbi_image_free`).
- Wrapped native resources in `try/finally` across `Texture.create()`, `TexturePacker`, `PngWriter`, and `ShaderManager` (`shaderc` / `spvc` contexts).
- Fixed permanent GPU/VRAM handle leaks in `Texture.clearTextureList()`, `Obj.clearObjList()`, `GlFrameBuffer`/`GlesFrameBuffer`, `GlShader`/`GlesShader`, `GlApi`/`GlesApi` debug callbacks, `Gpu.dispose()`, `AdditionOverlaysEffect44.destroy()`, `ChapterTitleCard` unload, `Battle` combatant textures, and `GameOver.destroy()`.
- Corrected `EngineStates` teardown ordering so `EngineState.destroy()` runs before global `Obj`/`Texture` cleanup (upstream `#2942`).
- Fixed `AudioSource.destroy()` double-deleting OpenAL buffers; closed `SDL_CloseGamepad` on disconnect/shutdown and freed `SDL_GetDisplays`/monitor pointers.
- Made `IsoReader` `AutoCloseable` (stops Windows ISO locks), fixed Form2 non-raw reads and short reads, hardened `FileBackedFileData` concurrency/bounds, switched `PathNode.flags` to `ConcurrentHashMap.newKeySet()`, and masked unsigned `DirectoryEntry` byte lengths (`& 0xff`).
- Added `Async.shutdown()` in `GameEngine` `finally` and null-checks in `Dabas.shutdown()`.

## Saves, Configs & UI Fixes
- Implemented atomic temp-file + move writes in `SaveManager`, `ConfigStorage`, and `Config` to prevent corrupt saves/configs on crashes.
- Fixed `SaveManager.isMemcard()`, global state restoration in `splitMemcards()`, campaign enumeration error isolation, path-traversal validation in `Campaign.deleteSave()`, and `Campaign.hasSave()` accuracy.
- Fixed UTF-8 byte-length sizing and preserved unknown/disabled mod entries in `ConfigStorage`/`ConfigCollection`.
- Fixed off-thread UI mutation and delete `Future` checks in `SaveGameScreen`, localized `"Load Game"`, and fixed `MenuStack` snapshot iteration, key-release dispatch, and `ListBox` negative-index safety.
- Fixed shop and menu bugs: stack sell price multiplication and buy-limit accounting (`#2943`, `#2931`), equipment buy character preview (`#295`), party-replace scrolling past 4 members (`#2854`), settings sub-selection highlight (`#2839`), and controller button icons (`#2916`).
- Hardened `SmapModelDebuggerController`, `ScriptDebuggerController`, and `GameStateEditorController` event unregistration and thread safety.
- Added a **Retry Battle / Title Screen** prompt on `GameOver` when `Battle.canRetryBattle()` is available, with clean resource teardown and fallback to Title.

## Combat, Scripting & Collision
- Fixed `Battle.checkHit()` using `defender` for `tempAvoidStat`, Dragoon Space magic argument order, `MonsterBattleEntity` elemental immunity enforcement, signed `byte` temp hit/avoid modifiers, idempotent `initPlayerBattleEntityStats()`, `PlayerBattleEntity.getStat()` side effects, and zero-division guards.
- Fixed `AdditionOverlaysEffect44` frame-128 `(byte)` wrap, zero-channel RGB guide colour `NaN`, timing clamping/input buffering, `AdditionCounterAmount.NONE` (`#2940`), trainer HP persistence (`#2922`), and swapped confirm/cancel prompt glyphs (`#2923`).
- Hardened `TurnOrderMod` (32×6 iteration cap, empty party guard, dynamic box height, AoE handling), `BattleStateEf4` async cancellation tokens, `BattleCamera` zero-divisor guards, `BattleHud` targeting guards, and `SBtld` dissolve performance.
- Gated `CTRL+W` instant battle win behind a dev config (off by default).
- Fixed script VM zero-modulo guards (`ScriptState`, `Param`), `DEALLOCATE82` child cleanup, float sqrt, `scriptReadGlobalFlag1` routing, O(1) `OpType` lookup table, and per-frame instruction watchdog.
- Replaced fixed 8-slot `CollisionGeometry` buffer with dynamic storage and guarded all 7 `normal.y == 0` divisions.

## Audio & FMV
- Wired `MusicOverrideSource` into `AudioThread` for seamless `.opus`/`.ogg` external BGM replacements under `mods/<mod>/music/<songId>.*` with `LOOPSTART`/`LOOPEND`/`LOOPLENGTH` tags, volume/fade forwarding, hot-swap recovery, and automatic fallback to the PSX `Sequencer` (including for unsupported formats such as `.flac`).
- Hardened `Sequencer` voice stealing, `AL_EXT_float32` fallback, zero-delta loop cap, and `fadeIn(0)`/`fadeOut(0)`.
- Expanded `Reverberizer` work buffer to `0x2_0000` (fixing configs 5–8 wraparound) and added shared `AdpcmHelper` shift remapping (`13..15 → 9`) and sample clamping.
- Hardened `XaPlayer`, `OggPage`, `OpusFile`, `XaTranscoder`, `Spu`, and `core/spu/Voice`; switched `Fmv` to a per-FMV `XaAdpcm` decoder instance cleared on stop so filter state never bleeds across FMVs.
- Rebuilt `VideoPlayer` with streaming OpenAL audio, proper format/sample-rate/stride handling, aspect scaling, and safe teardown; hooked `Fmv.playCurrentFmv()` to play `mods/<mod>/fmv/<basename>.{mp4,mkv,webm}` overrides with skip prompt and rumble sync, and reused retail FMV decode scratch arrays with strict bounds checks.

## Renderer, Shaders & HD Textures
- Switched `RenderEngine` tasks to FIFO, fixed `frameTimes[60]` overflow above 60 FPS, bounded `clutAnimationBuffer`, fixed portrait/tall-window letterboxing, reset pooled `QueuedModelStandard` lighting state, and fixed `Gpu.vramCopyQueue` direction/bounds.
- Deduplicated shared OpenGL/GLES backend code into `GlCommonBase`, fixed `GlMesh`/`GlesMesh` draw offsets and `GlFrameBuffer`/`GlesFrameBuffer` attachments, added `VramTextureSingle` sub-region upload dimensions, and enabled dirty-rect `R_16UI` VRAM uploads, ranged UBO updates, cached render state/configs, and persistent `copyTexture()` FBOs.
- Added `SubmapLayerManifest` support for registered full-res bases, tight-cropped foreground cutouts, mask-bounded alternate states, `skipRetailBackgroundUpload`, mipmaps/anisotropy, compressed `DDS`/`KTX2` loading (`CompressedTextureLoader`), and async PBO streaming (`AsyncTextureUploader`).
- Eliminated GPU→CPU stalls in `WMap` water animation and `Ttle` fire animation, and batched `FullScreenEffects` boxagon wipes.
- Hardened `Loader` caching, MRG indexing, and cycle detection.

## Player QoL & Translations (`en`, `pl`, `it`, `pt_BR`)
- Added combat turbo multiplier (`1x–4x`, auto-throttled to `1x` during additions), auto-addition presets and timing feedback (`#2888`), battle retry snapshot support, enemy info/weakness/drop card, encounter-rate multiplier, save-file rename (`#2053`), boat-rocking toggle, and split Keyboard/Controller binding views (`#2810`).
- Wired wrap-around battle list scrolling in `ListMenu` (`#2918`), battle item sorting/grouping in `ItemListMenu` (`#2646`), and `CoreMod` persisted config entries for all new QoL toggles, VSync mode, status miss text (`#2634`), and submap debug overlay with full `en`/`it`/`pt_BR` translations.
- Registered `TurnOrderMod` CRT exclusion bounds so the turn order panel renders crisp over CRT post-processing, and made `RenderBatch.shouldSnap()` null-safe.
- Added Italian (`it`) and Brazilian Portuguese (`pt_BR`) language bundles alongside English (`en`) and Polish (`pl`) (upstream `#2881`).

## Architecture & Modding
- Extracted modular combat helpers (`CombatAssetManager`, `CombatDamageResolver`, `EncounterLoader`, `Monsters`) and `ScriptSubfuncRegistry` (wired into `Scus94491BpeSegment_8004.getScriptFunction`) for collision-free modded script subfunctions.
- Migrated `Element` / `ElementSet` away from deprecated bitflags so modded elements do not collide.
- Updated `Unpacker`, `Tim`, `TmdObjLoader`, and `TmdObjTable1c` for safer parsing and bounds validation.

---

## Verification & Compliance
- Re-enabled JUnit execution (removed blanket `exclude '**/*'`, guarded manual `ExampleTest`) and added targeted headless unit tests across Waves 2–8 and follow-ups (`IsoReaderTest`, `FileBackedFileDataTest`, `Wave3HelpersTest`, `ShopScreenTest`, `ConfigStorageTest`, `SaveManagerTest`, `Wave4CombatTest`, `Wave5ScriptAndInputTest`, `CollisionGeometryTest`, `Wave6AudioTest`, `SubmapLayerManifestTest`, `Wave8QolTest`, `Wave8ArchitectureTest`, `FollowUpWiringTest`).
- Verified with `.\gradlew.bat clean check` (`97` tests: `93` passed, `0` failed, `4` skipped manual/E2E tests).
- Preserves AGPL-3.0 compliance (`LICENSE`, `credits.txt`, `CREDITS`, and third-party/BSD headers intact). Corresponding source code for distributed builds must be provided under AGPL-3.0.
