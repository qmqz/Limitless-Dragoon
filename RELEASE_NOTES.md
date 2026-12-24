# Limitless Dragoon 2.1.0

Major stability, compatibility and bug-fix release across PC and Android — resolves a battle texture crash (`Invalid TIM/PXL/CLT magic: 0x0000000c`) and over 120 bugs discovered in a full-codebase audit across the core engine, combat/scripting, saves/UI, and Android/native layers.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## Bug fixes in 2.1.0

### Battle, Combat, Scripting & Unpacker
- **Retail TMD-loaded-as-TIM crash (`0x0000000c`):** Guarded `Battle.loadCombatantTim` before `Tim` header validation so retail scripts that pass a `0x0c` TMD container (`DRGN0.BIN/0`, GH#330b) into VRAM slot `0` are safely skipped instead of crashing.
- **Async battle & DEFF loading races:** Replaced the global static `loadingMonsterModels` counter with a per-`Battle` counter; added per-load generation tokens and cancellation/null guards to async DEFF callbacks; added per-slot generation tracking to `BattleStateEf4.loadGlobalAsset` to prevent ABA slot-reuse overwrites; unified `battleFlags_800bc960` synchronization under a single lock.
- **Battle audio & teardown safety:** Fixed `loadBattlePhaseSounds` / `loadMonsterSounds` leaking audio-loading bit `0x10` or crashing on failed loads; added null guards for `turnBent` in `Battle.battleTick()` and `scriptState_800c674c` in `deallocateCombat()`; preserved `battleStartedFrom` and cleaned up resources when retrying from an active battle; fixed `removeCombatant()` passing `vramSlot == -1` to bit-shift cleanup and `loadAnimationAssetIntoModel()` incrementing the wrong animation slot's refcount.
- **Battle HUD & scripting:** Fixed `BattleHud` showing the wrong enemy name when targeting "all"; fixed float zero-divisor handling in `ScriptState.scriptDivide()` and mixed float/int comparisons in `scriptCompare()`; bounds-checked `BattleStateEf4.getGlobalAsset()` and null-checked `getAnimationGlobalAsset()`.
- **Unpacker & model parsers:** Fixed `MrgArchive` sector-aligned duplicate/virtual entry offset matching; fixed `CtmdTransformer.getVertexCount()` for flat-shaded/normal-less lit primitives and unsigned 16-bit container offsets; fixed `SubmapPxlTransformer` TIM image block sizing; bounds-checked `TmdObjLoader` vertex indices; fixed `FileData.virtual()` slice sizing and `checkBounds()` integer overflow.

### Core Engine, Renderer & Audio
- **Music overrides & audio thread:** Fixed `MusicOverrideSource` throwing `BufferUnderflowException` on `.opus`/`.ogg` decode; wrapped `AudioThread.run()` in `try/finally` and null-checked `xaPlayer` so shutdown never hangs on audio errors; resolved AB-BA lock inversion in `XaPlayer`/`MusicOverrideSource` and freed `opusFile` on destroy; fixed `OpusTags` writing UTF-16 char lengths instead of UTF-8 byte lengths.
- **OpenGL / OpenGL ES renderer:** Mapped GLES depth textures (`DEPTH_COMPONENT` + `FLOAT`/`UINT`) to legal sized formats (`GL_DEPTH_COMPONENT32F`/`GL_DEPTH_COMPONENT24`) directly upstream; fixed `FrameInterpolator` NPE when transient battle meshes scroll; refreshed all cached `Uniform` locations in-place on shader hot-reload; fixed `ScissorStack.setRescale()` double-flipping the Y axis; guarded `GlMesh`/`GlesMesh` double-delete and cleared static VAO/VBO/texture/state caches on context shutdown; fixed `QuadBuilder.rgb(Vector3f)` corner aliasing and `QueuedModel.acquire()` stale `startVertex`.
- **Input, windowing & startup:** Fixed SDL3 mouse motion passing relative deltas to menus instead of absolute cursor coordinates (`SDL_GetWindowRelativeMouseMode`); clamped `scaleDeadzone()` and gamepad rumble intensities to `[0, 1]`; cleared stuck modifier keys on focus loss and null-guarded clipboard text and `SdlWindow.vidMode`; synchronized `WindowEvents` dispatch methods; fixed `GameEngine` startup thread visibility and language-loading race with the unpacker.
- **VRAM, textures & misc:** Added VRAM and array bounds checks in `Gpu.uploadData15`/`downloadData15` and null-checked `queueVramCopy()`; fixed KTX2 bounds-check `long` overflow; guarded `FontManager.INVALID` against NPE; fixed `VramTextureStitched` bounds/validation and `UpdaterApplication` response stream leak on HTTP errors.

### Game Systems, Field/World Map, Saves & UI
- **Submap, world map & audio transitions:** Fixed `SMap.loadSaveFromMenu()` soft-locking when `mapTransition` guards fire and restarting old submap music; cleared `loadingAudioFiles` bit `0x80` on failed music loads in `Audio.java` so `SMap`/`WMap` transitions never soft-lock; fixed `SMap` `0x1000` textbox index masking, boat-rocking suppression leaking onto non-boat submaps, `(texPages >>> 7) & 0b11` precedence, indicator bounds, and null `clutAnimations_a4`; fixed `WMap.renderSmoke` array overflow and pre-check condition; fixed `AttachedSobjEffect`, `SmokeParticleEffect`, `SnowEffect`, and `ChapterTitleCard` counter/zero-divisor/overshoot bugs; disposed replaced retail textures in `RetailSubmap.reloadLayerManifest`; fixed `Credits` zero-axis `NaN` rotation, `Fmv` unbound controller skip NPE, `Dabas.shutdown()` NPE, and negative rumble intensity.
- **Saves & serialization:** Fixed `RetailSerializer` reading addition index from the root buffer instead of `charSlice` (plus bounds checks); guarded null `saveAdditionInfo` and empty `getUnlockedAdditions()` when loading saves; filtered invalid modded equipment/stat/engine-state/shop/input-action registry entries; prevented custom presets from shadowing built-in presets; hardened `SaveMigrator`, `SaveManager.splitMemcard`, `V8`–`V10` serializers, and `Main.java` crash-save generation so secondary errors cannot abort crash-log writing.
- **Menus, inventory & localization:** Fixed `Textbox` Ctrl+V crash when `maxLength == -1` and unlocked non-ASCII typed input (including German `äöüÄÖÜß`); fixed `ItemStack` multi-item durability break, `isFull()`, and partial `merge()`; fixed `Inventory.takeFromSlot` empty-stack leak; fixed `PostBattleScreen` ignoring `equipmentOverflow`; fixed `DabasScreen` button soft-lock on full inventory and `itemId == 192` crash; fixed `TooManyItemsScreen` swapped equipment/item sort lists and scroll offsets; fixed `ShopScreen` sell-list bounds and `CycleMessageBoxScreen` mouse-click returning `0`; fixed `Ttle` async menu future handling (API 26 compatible), `LoadGameScreen` `InvalidSaveCard` crash, `Text` UP/DOWN fallthrough and infinite loop guard, `CharacterCard` per-frame live-equip mutation, and navigation/bounds bugs in `BigList`, `ListBox`, `Dropdown`, `VerticalLayoutScreen`, `AdditionsScreen`, `UseItemScreen`, `EquipmentScreen`, `StatusScreen`, `MainMenuScreen`, `MessageBoxScreen`, `SaveGameScreen`, `NewCampaignScreen`, `CampaignSelectionScreen`, `Menus`, and `DebuggerController`.

### Android & Native Layer
- **OpenGL ES, ANGLE (Vulkan) & JNI:** Eliminated `GetPrimitiveArrayCritical` holds across GL calls in `gl_jni.cpp`/`gen_gl_jni.py` so synchronous GL debug callbacks never violate JNI rules; routed all `ModGl` calls through `GlNative` so bundled/HD shader mods work under Vulkan (ANGLE); added null/bounds/direct-buffer/EGL cleanup checks across `gl_jni.cpp`, `debug_gl.c`, and `opus_jni.c`; fixed `GLES30.glGetProgramBinary`/`GLES20`/`GLES32` buffer-position handling and `ShaderBinaryCache` validation.
- **Audio & FMV:** Fixed `AL10` writer thread draining/spinning while the app is paused, validated `AudioTrack` initialization, and synchronized `setBufferData()`; fixed `FFmpegFrameGrabber` EOS MediaCodec buffer use-after-release/double-release, trailing-frame drain, format changes, crop rect, and `Image.close()`; replaced synthetic `MemoryUtil.memAddress()` pointer arithmetic in `VideoPlayer.uploadFrame()` with `ByteBuffer` slices.
- **Lifecycle, input & storage:** Fixed `AndroidWindow` surface-generation race and unchecked `EGL14.eglSwapBuffers`; synchronized `AndroidInput` gamepad disconnect maps; fixed `TouchControlsView` multi-touch `ACTION_CANCEL` stuck inputs and mouse-up stealing; moved `SetupView` ISO scanning and SD probes off the UI thread; fixed `AndroidEnv.isWritableDir()` stale probe lockout and `Activity`/`ImeTargetView` strong-reference leaks; fixed `CrashReporter` `BadTokenException` and malformed-frame crash; released `HdArtService` `WakeLock` on `onTimeout()`/`onDestroy()`; fixed `JdkCompat` `ByteBuffer.put` limit bug and unbounded mmap cache; fixed `GameInspector` accept-loop exit and `AndroidPlatformManager` zero-span deadzone division; improved Android 8–10 storage permission handling (`onRequestPermissionsResult`, `requestLegacyExternalStorage`) and `AngleLibs` integrity/read-only extraction.

## Updating on PC

**From 2.0 through 2.0.6:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. If you want the German HD menus (or Spanish HD menus when updating from 2.0 or 2.0.1), copy `HDMenus-v09.jar` from the `mods` folder of the 2.1.0 download over the one you have.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.1.0 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2 through 2.0.6:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **German:** built and verified with automated checks on a computer, not yet tested across a full playthrough or with German discs on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android.

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0.6 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0.6)
