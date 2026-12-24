# Limitless Dragoon 2.0.3

The Android app now includes the HD visual effects, HD dialogue, world map place names and icons, smoother world map ground, and better automatic resolution handling on 1080p screens.

![The world map before and after, with the HD art](https://raw.githubusercontent.com/qmqz/Limitless-Dragoon/main/docs/images/world-map-before-after.jpg)

*The world map with the original look (left) and with the 2K HD art (right). Taken on a computer.*

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## New on Android

- **Visual effects and HD dialogue.** 27 effect mods from the PC version are now built into the Android app:
  - **Fields and world:** field shadows, save point sparkles, HD field markers, fire and fire pits, animated volcanic lava, flowing field water and smoke, atmosphere (dust, plumes, clouds), snow, footprints and water wake, minecart textures, and smoother scene transitions and screen effects.
  - **Dialogue, text and menus:** HD dialogue boxes, letters and button prompts (including Spanish text and accents), HD battle text and damage numbers, HD addition squares and HUD art, title screen fire and menu details, and restored FMV movies.
  - **Battles and magic:** hit impacts and combat shadows, lightning arcs, soft particles, light rays, weapon trails, magic and spell lighting, Dragoon transformation effects, boss light fields, and smoothed battle sprites.
  - If a shader effect can't run on a phone or in the Compatibility renderer, it falls back to the original look cleanly.
  - HD enemies, bosses and Dragoon forms are still left out for now; they need separate art.
- **HD world map place names and icons.** The world map now shows HD place names (English only), the map height icon, route dots, map arrows, and the Coolon and Queen Fury icons.
- **Smoother HD ground on the world map.** The HD world map ground is smoothed without seams.
- **1080p battle resolution fallback.** When **Resolution** is set to **Native** on a 1080p screen, slow fights now step down to 720p, and to 480p if still far too slow.
- **Dynamic resolution on 1080p screens.** **Dynamic** resolution now works on 1080p screens as well.

## Updating on PC

**From 2.0, 2.0.1 or 2.0.2:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

The updater leaves your `mods` folder alone. If you're updating from 2.0 or 2.0.1 and want to play in Spanish with the HD menus, also copy `HDMenus-v09.jar` from the `mods` folder of the 2.0.3 download over the one you have.

**From 1.0.8 or older:** the updater leaves your `mods` folder alone, so swap the bundled mods yourself after updating:

1. In your `mods` folder, delete the older `ArenaHD`, `HDParty`, `HDMenus`, `WaterFX`, `Transitions` and `WorldFX` files.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar`, `WaterFX-v05.jar`, `Transitions-v02.jar` and `WorldFX-v06.jar` there from the `mods` folder of the 2.0.3 download.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **Android:** the new effects, world map updates and 1080p resolution changes were verified with automated checks on a computer and not yet confirmed across a full playthrough on a real phone. The heaviest new effects on weaker phones are the FMV restoration shader, volcanic lava, flowing field water/smoke, and the one-time HD dialogue atlas build.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game.

## Included mods

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 2.0.2 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-2.0.2)
