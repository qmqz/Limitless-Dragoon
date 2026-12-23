# Limitless Dragoon 2.0.1

A small update that fixes the updater and five other bugs.

## Fixed

- **The update notice** no longer offers the version you already have. Version 2.0 kept offering 2.0 again. The game now compares version numbers, so an older release can't be offered either.
- **Renaming a save** now changes the name you see in the list. Before, only the file was renamed.
- **Replacement music from mods** now gets quieter and louder when a scene asks for it, like the original music does.
- **Settings:** if one setting can't be read, only that one goes back to its default. Before, it could cost you all of them.
- **Android:** if the app closes while it moves the game data between phone storage and SD card, the finished copy is kept. Before, you could have to prepare the game from the discs again.
- **For mod makers:** script command 82 ends its script again, as in the original game. The game's own scripts don't use it.

## Updating on PC

**From 2.0:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Version 2.0.1 has the same mods as 2.0, so you don't need to copy anything into your `mods` folder. Your saves, settings and discs stay.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.0.1 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

The Android app doesn't show a notice when there is a new version. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have. Don't uninstall the old one first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- This Android version hasn't been run on a phone. Earlier test versions ran on one phone, a Pixel 11 Pro XL.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game.

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0)
