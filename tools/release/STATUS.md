# Building and testing the PC downloads

`release.yml` builds Windows, Linux, Steam Deck and both macOS downloads on GitHub and publishes only when all five succeeded. A `release-*` tag publishes. A manual run only builds, unless `publish` is ticked.

To build one here, on Linux or in WSL with JDK 25, zip and unzip:

    ARENA_HD=/path/to/ArenaHD-v14.jar bash tools/release/package.sh linux

`package.sh` checks the contents and refuses unexpected mods, disc images and other game files. Nobody has played on a real Steam Deck or Mac yet. See `MACOS.md` for what was checked and what needs a Mac.
