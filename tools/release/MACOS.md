# macOS check, 2026-12-23

No Mac was available, so the game has never been started on one. "Checked" means tested on a Windows PC or read from the files; "expected" is reasoning.

## Fixed on branch macos-fixes
- **Possible freeze at start or on opening a menu.** HD Menus draws with Java's AWT, which can hang when the game holds the Mac's first thread (JDK-8019496 gives headless mode as the way round it). `launch-macos.sh` and `!run.sh` (Mac branch only) now pass `-Djava.awt.headless=true`. Expected to work, needs a Mac.
- **HD movies could stop the game.** The video library is built for macOS 15 and may not load on older versions. `Fmv.java` (shared code) now also falls back to the original movie when a library cannot load. Compiled, not run.

## Checked, no problem found
- **OpenGL 4.1:** the only OpenGL 4.3 calls are debug labels behind a debug context check. All shaders are `#version 330`. `maccheck/ShaderCheck.java` linked the 11 engine shaders and the 5 made by the shipped WorldFX, WaterFX and ArenaHD v13 jars, in a forward compatible 4.1 core context (NVIDIA) and with the glslang reference compiler. No sampler clashes, highest texture unit 8 of 16. HD Menus, HD Party and Transitions make no OpenGL calls themselves. This does not prove Apple's own compiler accepts them.
- **Libraries:** `maccheck/natives.py` found every LWJGL, FFmpeg, JavaFX and JNA library for both Mac types. FFmpeg's Apple Silicon jar has an Intel `libatomic`, but nothing in that jar links to it. Discord's library is plain Java.
- **Lowest macOS:** Java 11, JavaFX (Intel file read) 11, SDL and OpenAL 11 or older. HD movies: built for 15.
- **Java download:** both links answer, and the archives unpack to `jdk25/Contents/Home`. Apple Silicon's `java` is signed.
- **Launcher:** for both types, every jar it names exists and `bash -n` passes. Run with bash 5, not the Mac's 3.2; nothing newer than 3.2 was seen.
- **Paths:** literal `gfx`, `lang` and `patches` paths match the real upper and lower case.
- **Updater:** picks the right Mac file and keeps launch.sh executable (read only).

## Known differences
- Menu letters use Franklin Gothic Medium, a Windows font. Elsewhere Java picks another font. Similar fonts came out 5% narrower to 3% wider in a sample line, so text should fit but look different. Affects Linux too. The Android branch has ready-made letters (`lettering.mask`) that could be reused; HD Menus would need a rebuild.
- On Retina screens the game draws at the normal, not the doubled, resolution, so it looks softer.
- The developer debugger (JavaFX inside the game) may not open.
- Lines are always one pixel wide on a Mac.

## To test on a Mac, both types if possible
Start and title, opening a menu, a fight with ArenaHD, water in Fletz and on the world map, an HD movie, fullscreen, sound, controller, and an update.

## Steps for players
The download is not signed by Apple, so double-clicking does not work well. Starting it from Terminal should avoid the warning (expected, not tested).
1. Double-click the download to unpack it, and move the folder out of Downloads, for example to your home folder.
2. Put the disc files in the `isos` folder.
3. Open Terminal, type `bash ` with a space after it, drag `launch.sh` into the window and press Return. The first start downloads Java (about 220 MB).
4. If macOS still blocks something, open System Settings, Privacy & Security, scroll down, click **Open Anyway**, then **Open** ([Apple's steps](https://support.apple.com/en-us/102445)). Or type `xattr -dr com.apple.quarantine ` with a space, drag the game folder in, press Return and try again.
