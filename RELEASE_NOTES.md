# Limitless Dragoon 2.0.2

Sound effects are fixed on Android, and you can play in Spanish with your own Spanish discs.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## Fixed

- **Android: missing sound effects.** The app could play without any sound effects, including the ones in battle and the voices that call out additions. Music kept playing. The PC version didn't have this problem.
- **Android: high refresh rates.** Newer Android versions hold games at 60 Hz unless they ask for more, and the app never asked. Now it does, so fields, the world map and the title screen can run at 120 FPS on a 120 Hz screen. Battles run at 60 FPS unless you raise **Battle Frame Rate** in the Graphics options.
- **Android: battle menu and portraits.** The HD battle icons, portraits and lettering from the 4K texture pack were missing from the app. They're built in now.

## New: update notice on Android

The Android app now tells you on the title screen when there is a newer version. Tap the notice to open the download page in your browser. You'll see it from the next version on, because 2.0.1 and older don't have it.

## New: play in Spanish

If you also own the Spanish release, you can play with its official text, voices and movies. You need the four US discs **and** the four Spanish discs. None of the Spanish text, voices or movies come with Limitless Dragoon, the game reads them from your own discs.

**On PC**

1. Put the four Spanish disc files in the `isos` folder, next to your US ones. The file names don't matter.
2. Start the game. It reads the Spanish discs once, which takes less than a minute on most computers.
3. If the game isn't in Spanish yet, open Options, **User Interface**, and set **Language** to **Español**.

**On Android**

1. Hold your finger on the Limitless Dragoon icon, then tap **Setup and HD art**.
2. Add the four Spanish disc files under **Spanish discs (optional)**. If setup asks for your US discs too, add them again.
3. Press Start, then set **Language** to **Español** in the options.

To hear the English voices with Spanish text, turn off **Language Disc Voices** on the **Audio** page. Without the Spanish discs, only the menus and settings are in Spanish.

One line by a guard in Hellena Prison is still in English.

## Updating on PC

**From 2.0 or 2.0.1:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. To play in Spanish with the HD menus, also copy `HDMenus-v09.jar` from the `mods` folder of the 2.0.2 download over the one you have. It has the same name, but the new one knows the Spanish words.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.0.2 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

2.0.1 and older don't show a notice for this version. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have. Don't uninstall the old one first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **Android:** the sound fix was tested on one phone, a Pixel. The update notice and the Spanish discs were only tested on a computer. If you still don't hear sound effects, please tell us.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game.

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0)
