# Limitless Dragoon

**Version 2.1.9** · [Download latest release](https://github.com/qmqz/Limitless-Dragoon/releases/latest) · [What's new](RELEASE_NOTES.md)

**Limitless Dragoon** runs *The Legend of Dragoon* natively on Windows, Linux, Steam Deck, Mac and Android, without an emulator. It plays like the original, with HD visuals on top. Extras that change how the game plays are there if you want them, and they start turned off. It's made by **qmqz** and based on [Severed Chains](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains).

**The game itself isn't included.** You need disc files made from your own US copy.

- [What it looks like now](#what-it-looks-like-now)
- [What you can turn on](#what-you-can-turn-on)
- [Play on a computer](#play-on-a-computer)
- [Play on your Android phone](#play-on-your-android-phone)
- [Building from source](#building-from-source)
- [For modders](#for-modders)

---

## What it looks like now

These are part of every download and on from the start. Each one has its own switch in the options.

- **HD reflective water** that moves, foams and mirrors what stands around it in towns, dungeons and story scenes, plus an HD sea on the world map.
- **HD menus and portraits**, redrawn sharply in the style of the original.
- **HD party models**: your party keeps its detailed battle models in towns, story scenes and on the world map.

**The biggest change is the optional HD art**, a separate download: a [4K pack for computers](#4k-texture-pack-optional) and a 2K pack that the phone app gets by itself. It has remade backgrounds, sharper characters, and **HD battle arenas** with detailed ground, scenery and skies. Without it you see the original art.

![The world map before and after, with the HD art](docs/images/world-map-before-after.jpg)

*The world map with the original look (left) and with the 2K HD art (right). Taken on a computer.*

You can go further in the options:

- **3D at up to 8K**, widescreen in battles and on the world map, and smoother motion: battles at up to 240 FPS, and towns and the world map at up to 240 FPS. Game speed and addition timing stay the same.
- **Screen effects** that leave menus and text alone: Glow, Richer Colours, Smooth Edges, Sharpen, Film Look and PlayStation Look. There is also a full CRT television look with its own settings. All of them start off.

## What you can turn on

Everything here starts off or at the original value. You choose for each campaign, and presets such as **Extras On** set many at once.

**In battle**

- Change additions or party members in the middle of a fight
- Guard, use items, run away or turn back while in Dragoon form
- Turn order, enemy HP bars, an enemy info card and icons for elements
- Feedback on addition timing, button prompts, a longer timing window, or automatic additions
- Battles at up to 4x speed, with additions at normal speed
- Retry a battle after a Game Over

**Everywhere else**

- Save anywhere, and save by itself after battles
- Change how often random battles start, or turn them off
- Play without Dart, or with only one or two characters
- Bigger inventory, item stacks, and higher level limits
- Faster or automatic text, and holding a button where the game wants you to mash it
- Less motion and flashing, and no rocking on boats

Saves have no slot limit, and the game can bring over a PS1 memory card. Menus are also partly translated into Italian, Brazilian Portuguese and Polish.

---

## Play on a computer

### What you need

- A 64-bit computer. **Windows** is the most tested version. **Linux** has only been tested inside Windows so far. **Steam Deck and Mac are experimental**: nobody has tried this version on a real Deck or Mac yet.
- Disc files made from your own US copy of *The Legend of Dragoon*, one for each of the four discs. Files that end in `.bin` are the right kind. An `.iso` only works if it is a full raw copy of the disc. Unzip your files first. `.chd` files don't work.
- An internet connection for the first start, which downloads Java (about 220 MB).

### Install

1. Download the file for your computer from the [releases page](https://github.com/qmqz/Limitless-Dragoon/releases/latest).
2. Extract all of it into a new folder.
3. Put your four disc files in the `isos` folder.
4. Start the game as shown here. The first start takes a while, because it prepares the game's files.

| Computer | Download | Start the game |
| --- | --- | --- |
| Windows | `Limitless_Dragoon_Windows.zip` | Double-click `!run.bat` |
| Linux | `Limitless_Dragoon_Linux.tar.gz` | Run `./launch.sh` in a terminal |
| Steam Deck (experimental) | `Limitless_Dragoon_Steam_Deck.tar.gz` | In Desktop Mode, add `launch.sh` to Steam as a non-Steam game |
| Mac with an Apple chip (experimental) | `Limitless_Dragoon_MacOS_M1.tar.gz` | See below |
| Mac with an Intel chip (experimental) | `Limitless_Dragoon_MacOS_Intel.tar.gz` | See below |

**On a Mac**, move the extracted folder out of Downloads. Open Terminal, type `bash` and a space, drag `launch.sh` into the window and press Return. If macOS blocks something, open System Settings, Privacy & Security, click **Open Anyway** and start the game again.

If something doesn't work, or if it works on a Deck or Mac, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues).

### Controls and options

You can play with a keyboard or a controller, and change every button under Options, Controls.

Press **Esc** in towns, on the world map or during your turn in battle to open the options. Gameplay extras are on the **Optional Extras** page. Press **Esc** again to go back.

On a controller, press Select (also called Back, View, Share, Create or -) in towns and on the world map, or Start during your turn in battle. Press B (Circle) to go back.

### Play in German, Spanish, French, Italian or Japanese (optional)

The game reads dialogue, names, voices and movies from your own language discs. You still need the US discs. Unmatched lines use the English original.

1. Put the four data discs for your preferred language in the `isos` folder, next to your US ones. For Japanese discs 1–3, use the Track 1 BIN files. Disc 4 has a single BIN.
2. Start the game. It reads the language discs once, which takes less than a minute on most computers.
3. If the game isn't in your language yet, open Options, **User Interface**, and set **Language** to **Deutsch**, **Español**, **Français**, **Italiano** or **日本語**.

To hear the English voices with translated text, turn off **Language Disc Voices** on the **Audio** page. Without the language discs, only the menus and settings are translated.

### 4K texture pack (optional)

The 4K art for the computer version is a separate 17.4 GB download. It adds remade 4K backgrounds, HD battle arenas, sharper characters and more effects. All three links have the same ZIP, so you only need one. If Google Drive says the download quota is exceeded, try another link.

- [Gofile](https://gofile.io/d/crpdJMma)
- [Google Drive, mirror 1](https://drive.google.com/file/d/155Kqd_8Zz4Wp4F78euRrTeIS7TuZz8JN)
- [Google Drive, mirror 2](https://drive.google.com/file/d/1rzS8Kf7EfO6FklUL64g046wryIdS2gvq)

To add it to Limitless Dragoon:

1. Close the game and extract the whole pack into your Limitless Dragoon folder, the one that contains `mods` and `isos`. Let the folders merge.
2. Check that the `Disc1-4K`, `Discs2-4-4K` and `ArenaHD` folders are next to the `mods` folder. Leave the ZIP files inside the first two folders closed.
3. Start the game. Limitless Dragoon automatically cleans up any older duplicate mods from the pack (`ArenaHD-v11.jar`, `HDMenus-v09.jar`, `OriginalDart-v05.jar`, `PartyField-v01.jar`, `Transitions-v01.jar`, `WaterFX-v03.jar`, `WorldFX-v01.jar`) so you don't need to delete or skip anything manually.
4. Start the game.

### Updates

The game tells you on the title screen when a new version is out, and can install it for you. Your saves, settings, discs and mods stay. Because it leaves the `mods` folder alone, you need to copy updated mods from the new download yourself. The [release notes](RELEASE_NOTES.md) say when that's needed.

---

## Play on your Android phone

You can start with nothing on your phone. There is no need for a second app or an emulator.

**What you need**

- A phone with Android 8 or newer and a 64-bit processor. The app has only been tested on one phone, a Pixel 11 Pro XL, so other phones may have problems.
- Disc files made from your own US copy of *The Legend of Dragoon*, one for each of the four discs. **The game isn't included**, and the app can't start without all four.
- Free space: about 10 GB without the HD art, or about 18 GB with it. You get about 5 GB of that back when you delete the disc files after setup.

**Put your disc files on the phone**

1. Connect your phone to your computer with a USB cable.
2. On the phone, choose file transfer if it asks what the cable is for.
3. Copy your four disc files into the phone's **Download** folder.

Files that end in `.bin` are the right kind. An `.iso` or `.img` file only works if it is a full raw copy of the disc, and many `.iso` files aren't. The app can't use `.cue`, `.chd`, `.zip` or `.7z` files. If your discs are zipped, unzip them first.

**Install the game**

1. On your phone, open the [Limitless Dragoon releases page](https://github.com/qmqz/Limitless-Dragoon/releases/latest).
2. Under **Assets**, tap `Limitless_Dragoon_Android.apk`.
3. If your browser warns about this type of file, choose to download it anyway.
4. When the download finishes, tap the file to open it.
5. If your phone says your browser can't install apps, tap **Settings**, turn on the permission for your browser, and go back.
6. Tap **Install**.

Google Play Protect may warn that it doesn't know this app. That's because the app comes from this page and not from the Play Store. The warning may offer to scan the app, and you can let it. Only continue if you downloaded the file from the releases page above.

**Set up the game**

1. Open **Limitless Dragoon**.
2. The app asks to enable shared storage. Tap **Enable access**, turn on the switch, and go back to the app. This keeps your saves if you ever uninstall the game.
3. Tap **Select disc images**.
4. Choose all four disc files. You can hold your finger on the first one to select several, or add them one at a time.
5. Wait until all four discs show a file name. The app makes its own copy of each file.
6. If you want the HD art, connect to Wi-Fi and tap **Download HD art**. It's 6.9 GB, and it downloads and unpacks by itself. You can pause it and continue later. You can also skip this and play with the original art.
7. Tap **Start**. If a note about graphics appears, tap **Start** again.
8. Wait while the game prepares its files. This only takes long the first time. Keep the app open until the title screen appears.

When the game works, you can delete the disc files from your **Download** folder and from `Documents/Limitless Dragoon/ISOs`. The game doesn't need them again unless you reinstall it. Keep your own copies on your computer.

**Play in German, Spanish, French, Italian or Japanese (optional)**

Add all four data discs under the matching language on the setup screen alongside the four US discs. For Japan, select Track 1 for discs 1–3 and the single BIN for disc 4. Choose **Options → User Interface → Language** after setup. Turn off **Language Disc Voices** under **Audio** to keep English voices.

**Open setup again**

Hold your finger on the Limitless Dragoon icon, then tap **Setup and HD art**.

**Bring a save over from your PC**

1. On your PC, open the `saves` folder in your Limitless Dragoon folder. Each campaign has its own folder there.
2. Connect your phone with a USB cable.
3. Copy the campaign's whole folder into `Documents/Limitless Dragoon/Saves` on your phone. You need shared storage turned on for this.
4. Start the game on your phone and load the campaign. If a save says it needs a mod, such as Dragoon Modifier, it can't be opened on your phone. Keep the original save on your PC.

**If something goes wrong**

- **A disc says "wrong region".** The app only works with the US version of the game.
- **A file is listed as unrecognized.** It isn't a raw copy of a Legend of Dragoon disc. Use the `.bin` file, not the `.cue` file.
- **The button says "Continue anyway".** At least one disc is still missing. The game waits until it has all four.
- **It says there isn't enough free space.** Delete something else from your phone and open the game again.
- **The game closes while starting.** Open it again. It tries a safer graphics mode by itself.
- **The game freezes or the picture looks broken.** Open setup again, tap **Compatibility renderer** to turn it on, and restart the game.
- **It still doesn't work.** [Report the problem](https://github.com/qmqz/Limitless-Dragoon/issues) with the name of your phone. Debug logging is on by default (and can be toggled on the setup screen), so attach the files from `Documents/Limitless Dragoon/logs` if you can.

---

## Building from source

**Start with `!run`.** It builds the game automatically if there’s no game JAR in `build/libs/`. On later launches it reuses the existing build. Run `!build` after changing the source or pulling updates.

### First launch

```bash
git clone https://github.com/qmqz/Limitless-Dragoon.git
cd Limitless-Dragoon
```

In the `Limitless-Dragoon` folder, create `isos/` and put your own disc files there (see [What you need](#what-you-need)). Put optional mods in `mods/`. The launcher reads both folders from the project root, even if you see folders with the same names under `build/libs/`.

- **Windows** — Double-click `!run.bat`. The build script can download Amazon Corretto JDK 25 into `jdk25/` if Java is missing.
- **Linux, macOS or Steam Deck** — Install JDK 25 and run `bash './!run.sh'` from the project folder.

### Rebuilding and testing

Run these commands from the project folder. A normal build skips tests and leaves the game closed. Use `!run` to play afterward.

| Task | Windows (PowerShell) | Linux, macOS or Steam Deck (Bash) |
|

---

## For modders

- **Scenery:** 4K backgrounds with cutouts and alternate states through `SubmapLayerManifest`, DDS and KTX2 textures, and streaming in the background.
- **Music:** `.opus` or `.ogg` files in `mods/<mod>/music/<songId>.*` replace the original songs.
- **Movies:** `.mp4`, `.mkv` or `.webm` files in `mods/<mod>/fmv/<name>.*` replace the original movies.
- **Scripts:** `ScriptSubfuncRegistry` adds script functions without clashing with other mods.
- **Mod API version:** 3.0.0. The source of the bundled mods is in [bundled-mods/src](bundled-mods/src).
- **Updates:** pass `-Dlimitlessdragoon.updateRepo=off` to turn off update checks, or `-Dlimitlessdragoon.updateRepo=owner/repo` to point them at another fork. The environment variable `LIMITLESS_DRAGOON_UPDATE_REPO` does the same.

Limitless Dragoon is developed openly with AI assistance and has automated tests.

---

## Credits

- **Severed Chains** is the engine this project is built on, made by the [Legend of Dragoon Modding community](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains).
- **dracinn** made [Severed Chains for Android](https://github.com/dracinn/Severed-Chains-Android), which the Android version is built on. It's licensed under AGPL-3.0, the same license as this project. We changed it to run Limitless Dragoon and added the HD art, HD arenas and new touch controls. Thank you, dracinn.
- **arks** made the [controller button icons](https://arks.itch.io/), used under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0).

More credits are in [CREDITS](CREDITS), [credits.txt](credits.txt) and the game's own credits.

---

## License, Attribution & Legal

- **License:** GNU Affero General Public License v3.0 ([LICENSE](LICENSE)). Corresponding source code for any distributed build must be made available under AGPL-3.0.
- **Fork Notice (AGPL-3.0):** Limitless Dragoon is a modified fork of the [original project](https://github.com/Legend-of-Dragoon-Modding/Severed-Chains) (base commit `f69e89944`, modified `2026-12-24`). Original author credits and third-party notices are preserved in [CREDITS](CREDITS), [credits.txt](credits.txt), and source file headers.
- **Assets:** Neither this repository nor the downloads contain the original game. Game data is read from the disc files you supply. *The Legend of Dragoon* belongs to Sony Interactive Entertainment, and this project isn't connected to them.
