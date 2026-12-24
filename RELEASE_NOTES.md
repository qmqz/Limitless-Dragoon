# Limitless Dragoon 2.1.2

Android and menu responsiveness release. Fixes HD arena shader stalls, makes overworld menus much snappier to open and close, adds 120 Hz menu and Dynamic Resolution support, and cleans up the FPS and performance overlays.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## What's new in 2.1.2

### Battles & Android performance
- **HD arena shader stalls removed:** The HD arena shader no longer calls `glGetError()` twice on every draw call after verifying the driver once, and skips uploading hundreds of ints per draw into uniform slots already compiled as constants.
- **120 Hz menus:** Menus now run at up to 120 Hz when your frame rate is set to 120 FPS or higher, preventing Android from dropping the display back to 60 Hz every time you open a menu.
- **Smarter 120 FPS Dynamic Resolution:** Both Dynamic Resolution and automatic fight scaling now target up to **120 FPS** (capped to your display's refresh rate) with tiered quality floors — aiming for 120 FPS down to 720p, relaxing to **90 FPS** before dropping to 480p, and never dropping to 240p unless FPS falls below 60.
- **Mobile GPU tile-memory discard:** Offscreen depth attachments are now invalidated with `glInvalidateFramebuffer` on OpenGL ES before switching framebuffers, saving GPU memory bandwidth on phones.

### Overworld menu responsiveness & loading
- **Faster menu open:** Cut the dead black-screen wait when opening the menu on the world map from 45 ticks (0.75s) down to 18 ticks (0.30s, right as the fade finishes).
- **No save-file storm on menu open:** Opening the main menu now checks whether any `.dsav` file exists instead of reading and parsing every save file in the campaign just to enable or disable the Load button.
- **Cached overworld reloads:** Directory asset loads now use the in-memory file cache, so closing the menu back to the world map reads music and character/map assets from RAM instead of re-reading them from Android storage.
- **Lighter asset loading:** Skipped redundant `Files.isRegularFile` syscalls in MRG directories and gated caller-frame stack walks behind debug logging.

### Overlays & UI
- **Readable FPS counter:** Enlarged the built-in FPS counter and inset it from the top-right corner so it stays legible and clear of curved phone screens.
- **Compact Android performance overlay:** Redesigned the Android performance HUD into a slim horizontal pill (25dp in FPS mode, 42dp in Full mode) with an inline frame-time sparkline, dynamic width, and display-cutout safe top inset.

## Updating on PC

**From 2.0 through 2.1.1:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. If you want the German HD menus (or Spanish HD menus when updating from 2.0 or 2.0.1), copy `HDMenus-v09.jar` from the `mods` folder of the 2.1.2 download over the one you have.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.1.2 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2 through 2.1.1:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **German:** built and verified with automated checks on a computer, not yet tested across a full playthrough or with German discs on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android (turn on **Options → Debug logging** first, it's off by default).

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.1.1 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.1.1)
