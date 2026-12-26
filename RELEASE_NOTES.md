# Limitless Dragoon 2.1.8

## French, Italian and Japanese

You can now play with French, Italian or Japanese dialogue, names, voices and movies from your own discs. The menus and settings work without the extra discs. Lines the game cannot match use English.

1. Keep all four US discs available for setup. On Android, add the four language discs under the matching language on the setup screen. On desktop, put them in `isos` alongside the US discs.
2. For Japanese discs 1–3, select the Track 1 BIN files. Disc 4 uses a single BIN.
3. Restart the game and choose **Options → User Interface → Language**. Select **Français**, **Italiano** or **日本語**.

To keep English voices, turn off **Language Disc Voices** under **Audio**.

## Saves and campaign imports

- New saves and imports now keep both files when two names produce the same filename. You can still overwrite a slot explicitly.
- Campaigns with duplicate mod IDs can open again, including ones that list both `lod-core` and `lod_core`.
- Some saves from dracinn’s Android fork can now load without Dragoon Modifier or Lloyd Mod. Matching retail content replaces missing Dragoon Modifier entries. An extra Lloyd character can be skipped when another party member is available.
- Japanese campaign names now produce usable filenames.

**Back up imported saves and use a new slot.** Content from missing mods may be lost when you save again.

## Android stability and controls

- Fixed a font initialization crash and reduced memory use when opening menus on low-memory devices.
- Fixed repeated controller presses and buttons staying held after a disconnect or loss of focus.
- Added diagnostics for stalls when opening New Game or Options. If the issue continues, enable debug logging and include the log in your report.

The original handheld freeze and the reported imported save still need confirmation on the affected devices.
