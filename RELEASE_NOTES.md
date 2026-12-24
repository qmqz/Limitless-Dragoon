# Limitless Dragoon 2.1.1

Performance release, mostly for Android. Fixes the lag some Android players had in 2.1.0, and fixes the **Dynamic resolution** option. PC runs lighter too.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## What's new in 2.1.1

### Android
- **Dynamic resolution fixed:** Turning the option on or off now takes effect right away. Before, it could stay stuck at a lower resolution after you turned it off. It also checks the setting once instead of 60 times a second, and keeps working with an unlimited frame rate. To see what it's doing, set **Options → Performance Overlay** to **Full**. It shows the render size next to the screen size.
- **Removed disk writes from every frame:** A "graphics started OK" flag was being saved to disk 60 times a second, and a test-automation helper was checking a file and making system calls on every tick. The flag is now saved once, and the helper only runs in debug builds.
- **Debug logging off by default:** Release builds were writing a detailed log of every call, including a stack trace for each line, straight to storage. It's now off unless you turn on **Options → Debug logging**. When it's on, it writes in the background instead of stopping the game for every line.
- **Touch controls:** The on-screen controls no longer redraw everything every time your finger moves, and they reuse their glow effects instead of recreating up to 10 of them on every redraw.
- **Faster graphics, audio and video calls:** Uploading meshes and textures reuses its memory instead of allocating and freeing it on every call. Common GL, OpenAL and buffer helpers no longer create a temporary object on every call, and Opus audio decoding skips 3–4 extra Java calls per packet. The video colour conversion now uses ARM's NEON (SIMD) instructions, and native code is built with `-O3`.
- **Less background work:** The accessibility text tracker only runs when an accessibility service is actually on. The performance overlay reads the battery temperature every 3 seconds instead of on every redraw.

### Rendering (PC and Android)
- **Less redundant GPU work:** Shader settings are only sent to the GPU when they change, and meshes are only bound when they change. Before, every draw call re-sent 9–13 values. The CRT screen settings are uploaded once instead of every frame, and lighting data is skipped for groups of models that don't use lighting.
- **Dialogue boxes:** Each letter no longer gets its own clipping rectangle, which forced two buffer re-uploads per letter. Empty cells no longer create text objects every frame.
- **Shaders:** In battle models, the texture-scroll loop runs once per pixel instead of twice. The world glow effect does 16 texture reads per pixel instead of 36. The CRT filter drops a wasted read and a repeated calculation, and the vertex shaders no longer call `pow()` for a simple bit mask.
- **Fewer pauses from memory cleanup:** Frame interpolation reuses its objects between ticks instead of creating more than 100,000 objects a second in busy scenes. Battle particles, weapon trails, lightning and addition starbursts reuse their GPU buffers instead of rebuilding them every frame.
- **VRAM updates:** Separate changed areas are uploaded separately instead of as one big box that could cover most of VRAM. The debug-only 24-bit VRAM copy is only built when the VRAM viewer is open. VRAM-to-VRAM copies go row by row instead of pixel by pixel.

### Audio and game logic
- **Smoother audio:** The music thread no longer blocks the game while it mixes audio, and it checks whether the audio device is connected every 200 ms instead of every 2 ms. Reverb is skipped when it's off or silent, each voice's volume is worked out once instead of twice, and panning no longer creates an object on every note.
- **Smaller per-frame cleanups:** Per-frame allocations are gone from element icons in battle, world-map sorting, submap depth sorting, script rendering and the FPS counter.

## Updating on PC

**From 2.0 through 2.1.0:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. If you want the German HD menus (or Spanish HD menus when updating from 2.0 or 2.0.1), copy `HDMenus-v09.jar` from the `mods` folder of the 2.1.1 download over the one you have.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.1.1 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2 through 2.1.0:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **German:** built and verified with automated checks on a computer, not yet tested across a full playthrough or with German discs on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android (turn on **Options → Debug logging** first, it's now off by default).

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0.6 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0.6)
