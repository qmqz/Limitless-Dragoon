# Linux, Steam Deck and macOS builds: status on 2026-12-23

Paused because the usage quota ran out. Nothing is pushed or published.

Done:
- `package.sh` builds and checks one download per platform. Only its syntax has been checked, it has not been run yet.
- `release.yml` builds all five downloads and publishes only for a tag or when `publish` is ticked. Not run yet.
- The Steam Deck download updates to the Steam Deck file. Not compiled yet.

Left:
1. Linux: finish the package install in the Debian WSL distro (`debian-setup.sh` is the Linux worker's draft, unreviewed). Clone this branch to `/root/limitless-dragoon`, run `package.sh linux` and `steamdeck`, then start the game and check water, a fight and the logs.
2. `launch.conf` ships `GPU_PREFERENCE=1`, so `launch-linux.sh` forces the NVIDIA driver on every PC. This probably breaks AMD and Intel; set those variables only when the NVIDIA driver is there.
3. macOS: check the engine, shaders and all six bundled mods against OpenGL 4.1, natives for both Mac types, the launcher, the Java download and the steps for opening an unsigned download. No findings were saved. `.claude/platform-builds-mac` is an unchanged clone. There is no Mac to test on.
4. Update the README and release notes, which still say Windows only.
5. Merge the final 2.0 code (Android branch and doubled character fix) and build again. Check that `release.yml` still fits the Android download.

`LEGACY_MODS` can point at the main checkout's `mods` folder; both jars there match the checksums.

**Blocker for the final downloads:** ArenaHD-v13.jar holds original game textures (found by the Android work). It is fine for local tests, but must not ship. When the cleaned mod is ready, update `legacy-mods.sha256` and the "Fetch the large bundled mods" step in `release.yml`, which still takes v13 from release 1.0, then check the other bundled mods for original game files too.
