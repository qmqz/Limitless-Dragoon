# Flatpak Packaging Draft (Upstream #1144)

This directory contains a **draft** Flatpak manifest for Limitless Dragoon (a Severed Chains fork) using:

- Runtime/SDK: `org.freedesktop.Platform` / `org.freedesktop.Sdk` `25.08`
- JDK Extension: `org.freedesktop.Sdk.Extension.openjdk25` `25.08` (bundled at `/app/jdk25`)
- Writable user data directory: `${XDG_DATA_HOME:-$HOME/.local/share}/severed-chains`

Users place retail ISOs/BINs in `~/.local/share/severed-chains/isos/` (or the Flatpak sandbox equivalent under `~/.var/app/org.legendofdragoon.SeveredChainsFork/data/severed-chains/isos/`). Read-only assets (`gfx`, `lang`, `patches`, `log4j2.xml`, `gamecontrollerdb.txt`) are symlinked from `/app/share/severed-chains/` while `files/`, `saves/`, `config/`, and `mods/` remain writable.

## Status & Remaining Steps Before Production / Flathub Submission

This manifest is a **draft**, not yet ready for offline Flathub builds:

1. **Offline dependencies:** Sandboxed `flatpak-builder` builds disable network access. Either:
   - Vendor Gradle/Maven dependencies (for example via `flatpak-gradle-generator` / offline Gradle cache), or
   - Switch `sources` to a pinned pre-built Linux release `.tar.gz` with verified `sha256` checksums.
2. **Metadata & desktop integration:** Add:
   - `org.legendofdragoon.SeveredChainsFork.desktop`
   - `org.legendofdragoon.SeveredChainsFork.metainfo.xml` (AppStream)
   - Application icon(s) (`hicolor/256x256`, `scalable`)
3. **Permissions tightening:** Audit `--device=all` (currently included for SDL/hidraw gamepads and rumble) and `--share=network` (updater / Discord Rich Presence) against Flathub review policy.
4. **Steam Deck & GPU testing:** Verify X11/Wayland, PipeWire/PulseAudio, OpenGL/GLES fallback, and Steam Input on both desktop Linux and SteamOS.
5. **Local draft note:** The wrapper executes `/app/jdk25/bin/java -Xmx2G -ea ... legend.game.Main` directly, keeping JVM flags before the main class and passing runtime version metadata via `-PversionChannel=flatpak`.

## Local Draft Verification (requires `flatpak-builder` on Linux)

```bash
flatpak install --user flathub \
  org.freedesktop.Platform//25.08 \
  org.freedesktop.Sdk//25.08 \
  org.freedesktop.Sdk.Extension.openjdk25//25.08

flatpak-builder --user --force-clean build-dir \
  flatpak/org.legendofdragoon.SeveredChainsFork.yml
```

*(Note: because Gradle downloads dependencies during the build step unless vendored, a sandboxed build will require `--share=network` on `build-options.build-args` only for local prototyping, or vendored offline dependencies for reproducible/Flathub builds.)*
