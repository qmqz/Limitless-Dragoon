# Limitless Dragoon 2.0

## Play on your Android phone

Limitless Dragoon now runs on Android phones. It uses the disc files you make from your own US copy of the game, and the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-your-android-phone) explains every step from an empty phone to the title screen.

- **HD art** made for phones, at 2K, with remade backgrounds and HD battle arenas. It's an optional 6.9 GB download inside the app.
- **HD menus, HD party models and HD reflective water**, as on PC.
- **Battles fill the whole screen**, without bars at the sides.
- **Touch controls that adapt.** You get a stick for walking, and arrows in fights and menus. You can move and resize the controls under **Touch Control Layout** in the options.
- **Smoother fights.** Fights are drawn at a lower resolution than the rest of the game on sharp screens, and lower again when an arena is still too slow.
- **Mods you added yourself on PC don't work on phones.** A save that needs one, such as Dragoon Modifier, says so in the save list and can't be opened there.

**The Android version has only been tested on one phone, a Pixel 11 Pro XL.** We don't know yet how well it runs on other phones. Not every part of the game has been checked on that phone either. If something goes wrong, please report it with the name of your phone and where you were in the game.

## Now for Linux, Steam Deck and Mac too

There is a download for each. The [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains how to start them.

- **Linux** has been tested in a Linux system running on a Windows PC, not on a separate Linux computer.
- **Steam Deck** has not been tested on a real Deck. Please treat it as experimental.
- **Mac** has never been started on a real Mac. Please treat it as experimental.

If you try one of these, please tell us how it went, even if everything worked.

## Fixed since 1.0.8

- The game's old water no longer shows on top of the HD water in towns, dungeons and story scenes.
- The HD water now has white foam and waves in almost every water scene.
- Characters and objects no longer appear doubled in some scenes, such as the forest.
- HD Menus now has the same lettering on computers that lack the Windows fonts, such as Linux and Mac.
- With a widescreen picture, scrolling scenes now stop at the edge of the background.
- The game no longer crashes when you open a campaign that has HD Menus turned off.
- A save that needs a missing mod now names the mod. It used to say only "Invalid save".
- Arena HD and HD Party no longer contain any of the original textures or model data they were based on. They read them from your own game files.

## Updating on PC

The built-in updater doesn't change your `mods` folder. After updating:

1. In your `mods` folder, delete `ArenaHD-v13.jar`, `HDParty-v01.jar`, `HDMenus-v09.jar` and `WaterFX-v04.jar`.
2. Copy `ArenaHD-v14.jar`, `HDParty-v02.jar`, `HDMenus-v09.jar` and `WaterFX-v05.jar` there from the `mods` folder of the 2.0 ZIP. HD Menus is fixed too, but kept its file name.

The PC downloads include ArenaHD v14, Transitions v02, HD World Map Water v06, HD Menus v09, HD Party v02 and HD Water v05. Don't use HD Party together with `PartyField` or `OriginalDart`. The engine/mod API version remains 3.0.0.

For a new install on Windows, extract `Limitless_Dragoon_Windows.zip`, place your disc images in `isos/`, and launch with `!run.bat`.

## Credits

The Android version is built on [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android) by **dracinn**. Thank you, dracinn, for making it and sharing it. It's licensed under AGPL-3.0, the same license as Limitless Dragoon, and we have made changes to it.

Limitless Dragoon is built on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) by the Legend of Dragoon Modding community.

[Limitless Dragoon 1.0.8 release notes](https://github.com/qmqz/Limitless-Dragoon/releases/tag/release-1.0.8)
