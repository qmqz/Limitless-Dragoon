# Limitless Dragoon 2.0.5

A hotfix for Android 12 and older phones: the game froze on the title screen with loud static and then closed.

## Fixed on Android

- **Freeze and static on the title screen on Android 12 and older.** The HD dialogue letters called a collection helper (`toArray(IntFunction)` through fastutil's `ObjectCollection`) that only exists on Android 13 and newer, so older phones (such as the Galaxy Note 8 on Android 9) crashed on the title screen. The minecart HD texture also switched from `getFirst()` to `get(0)` for compatibility on older Android versions, and the build's API surface check now catches inherited JDK default methods called through library/app types so this class of bug can't slip through again.
- **2-minute hang on shutdown/crash during audio dropouts.** When the audio thread underruns every tick, it ran at `MAX_PRIORITY` without sleeping and starved `AudioThread.destroy()` on the game thread while buzzing for minutes after a crash (as seen in the Note 8 log). `destroy()` now signals shutdown before acquiring the lock so it exits cleanly right away.

## Also in this update (from 2.0.4)

Android bug fixes for Compatibility renderer freezes, audio static on underrun, setup screen toggles, default debug logging, and saving controller/touch settings.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

### 2.0.4 fixes

- **Controller layout & button settings now save reliably.** Changing global or campaign settings (such as preferred controller button labels, touch movement control, touch shoulder layout, touch layout, and controller keybinds) now saves immediately instead of waiting until you back all the way out of Options.
- **Setup screen toggle buttons.** Replaced the tiny unstyled switch on the **Compatibility renderer** card with a full-card toggle button and a clear **ON / OFF** pill.
- **Debug logging enabled by default & available on the setup screen.** Verbose logs (`Documents/Limitless Dragoon/logs/debug-*.log`) now record by default and can be toggled directly from the setup screen, so freezes before reaching the in-game Options menu still produce logs for bug reports.
- **Stronger Compatibility renderer & shader warmup fix.** Enabling **Compatibility renderer** now also disables GL program binary caching (`GL_OES_get_program_binary`) and shader warmup draws, and shader warmup zero-initializes its uniform buffer to avoid GPU hangs on older Mali/Exynos drivers.
- **Audio static / underrun fix.** Hardened Android audio streaming so partial `AudioTrack` writes aren't dropped and underruns no longer rapidly pause and resume the audio track.

## Updating on PC

**From 2.0, 2.0.1, 2.0.2, 2.0.3 or 2.0.4:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. If you're updating from 2.0 or 2.0.1 and want to play in Spanish with the HD menus, also copy `HDMenus-v09.jar` from the `mods` folder of the 2.0.5 download over the one you have.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.0.5 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2, 2.0.3 or 2.0.4:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **Android:** the 2.0.3 visual effects and the 2.0.4/2.0.5 fixes were verified with automated checks on a computer and not yet confirmed across a full playthrough on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android.

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0.3 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0.3)
