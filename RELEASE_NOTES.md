# Limitless Dragoon 2.1.3

Major Android GPU shader & battle performance release, upgraded in-game FMV visuals, automatic bundled mod management on PC, and clearer disc-unpacking diagnostics.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## What's new in 2.1.3

### Android GPU & shader performance
- **Geometry-shader-free 3D pipeline on Android:** Android now defaults to the fast 2-stage ES 3.1 vertex+fragment pipeline (`GlesCompat.geometryShaders = false`), eliminating emulated mobile geometry shaders and 2× adjacency index buffers across 3D battles and fields.
- **Full HD-pack support on the 2-stage pipeline:** Updated `ArenaShader`, `FieldFlow`, `LavaFX`, `FireShader`, `OceanShader`, and `OceanReflection` (plus the build-time shader transpiler) to run natively without a geometry shader — keeping all HD arenas, water, lava, fire, and ocean visuals intact on both modern phones and Compatibility Mode devices (`SpellLight` gracefully falls back to stock battle spell rendering).
- **Arena vertex shader specialization:** Folded per-arena `forestStage` and stage tags into compile-time constants in `terrain.glsl`, eliminating 7 `texelFetch` calls per vertex, dead stage branches, and stage 026's `mat4 inverse()` on every other arena.
- **Zero-query HD shader uniform binding:** Served `glGetInteger(GL_CURRENT_PROGRAM)` and `glGetUniform*` directly from Java's existing program and uniform caches, eliminating per-draw GL driver state readbacks across `ArenaShader`, `FieldFlow`, `LavaFX`, and `FireShader`.
- **Faster HD menu fire shader:** Deduplicated packed 4-bit VRAM word fetches per row in `fire.glsl` (at most 2 VRAM loads instead of 4) and skipped duplicate CLUT lookups for identical adjacent texels.
- **Faster FMV upscaler:** Replaced 16 `sqrt()` and 32 `sin()` calls per edge pixel in `reconstruct.glsl` with a branchless minimax polynomial Lanczos-2 approximation.

### In-game FMV visual improvements
- **Cleaner, sharper cutscenes:** Added a gentle edge-preserving bilateral luma denoise in `restore.glsl` to clean up PS1 MDEC mosquito noise and DCT ringing before upscaling.
- **Sharper detail & richer tone:** Added zero-fetch contrast-adaptive sharpening (clamped to prevent halos), a subtle CRT-to-OLED tonal/vibrance lift, and interleaved gradient dithering in `reconstruct.glsl` to eliminate 8-bit banding in dark scenes.

### PC automatic mod cleanup & unpacker diagnostics
- **Automatic outdated mod cleanup:** Limitless Dragoon now automatically removes older duplicate `-vN.jar` bundled mods (and legacy `OriginalDart`/`PartyField` JARs superseded by `HDParty`) on startup, and ships HD Menus as `HDMenus-v10.jar` — so extracting the 4K texture pack or extracting a new release over an existing folder no longer requires manually skipping or deleting old JARs.
- **Auto-updater bundled mod sync:** Starting with `updater.jar` from 2.1.3 onward, the in-app PC updater automatically updates bundled mods (`ArenaHD`, `HDMenus`, `HDParty`, `Transitions`, `WaterFX`, `WorldFX`) and cleans up older versions while leaving custom user mods untouched.
- **Clearer disc unpacker `EOFException` errors:** If unpacking hits an unexpected end of file, the error now names the exact disc file, its byte size, and whether it looks like a 2048-byte `.iso` instead of a 2352-byte raw PS1 `.bin`/`.cue` rip or a truncated/corrupted copy.

## Updating on PC

**From 2.0 through 2.1.2:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay. *(Starting from 2.1.3 onward, future auto-updates will also update your bundled mods automatically.)*

**From 1.0.8 or older:** if you update using an older updater (before 2.1.3), copy the `mods` folder from the 2.1.3 download into your game folder — Limitless Dragoon will automatically remove the older duplicate JARs on next launch.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2 through 2.1.2:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **German:** built and verified with automated checks on a computer, not yet tested across a full playthrough or with German discs on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android (turn on **Options → Debug logging** first, it's off by default).
