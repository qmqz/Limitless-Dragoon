# Linux, Steam Deck and macOS builds: status on 2026-12-23

Nothing is pushed or published.

- **Linux:** played in Debian under WSL (Mesa d3d12): first launch, title, menus, three water scenes and a fight. Not tried on native AMD, Intel or NVIDIA drivers, with sound or with a controller.
- **Steam Deck:** started on Debian with a stand-in for `konsole`, up to the intro. Never run on a Deck.
- **macOS:** never run. See `MACOS.md` for what was checked and what needs a Mac.
- `release.yml` has not run on GitHub yet. It builds all five downloads and publishes only for a tag or when `publish` is ticked.

Left for 2.0: merge the Android branch and the doubled character fix, build again with `package.sh`, update the release notes and version, and check that `release.yml` fits the Android download. `LEGACY_MODS` can point at the main checkout's `mods` folder.

**Blocker for the final downloads:** ArenaHD-v13.jar holds original game textures (found by the Android work). It is fine for local tests, but must not ship. When the cleaned mod is ready, update `legacy-mods.sha256` and the "Fetch the large bundled mods" step in `release.yml`, which still takes v13 from release 1.0, then check the other bundled mods for original game files too.
