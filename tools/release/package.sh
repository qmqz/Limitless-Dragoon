#!/usr/bin/env bash
# Builds one release archive and checks it. Run on Linux (or WSL) with JDK 25, zip and unzip.
#
#   ARENA_HD=/path/to/ArenaHD-v14.jar tools/release/package.sh <windows|linux|steamdeck|macos-arm|macos-intel>
#
# ArenaHD-v14.jar is too large for the repository. bundled-mods/src/ArenaHD-v14/build.sh makes it
# from the ArenaHD-v13.jar in the release-1.0 download. Never ship v13, it holds original game textures.
# Optional: VERSION_BUILD, VERSION_HASH, VERSION_CHANNEL, VERSION_TIMESTAMP.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$HERE/../.."

PLATFORM="${1:-}"
case "$PLATFORM" in
  windows)     OS=windows; ARCH=x86_64;  NAME=Limitless_Dragoon_Windows.zip;          NATIVES=natives-windows ;;
  linux)       OS=linux;   ARCH=x86_64;  NAME=Limitless_Dragoon_Linux.tar.gz;         NATIVES=natives-linux ;;
  steamdeck)   OS=linux;   ARCH=x86_64;  NAME=Limitless_Dragoon_Steam_Deck.tar.gz;    NATIVES=natives-linux ;;
  macos-arm)   OS=macos;   ARCH=aarch64; NAME=Limitless_Dragoon_MacOS_M1.tar.gz;      NATIVES=natives-macos-arm64 ;;
  macos-intel) OS=macos;   ARCH=x86_64;  NAME=Limitless_Dragoon_MacOS_Intel.tar.gz;   NATIVES=natives-macos ;;
  *) echo "Usage: $0 <windows|linux|steamdeck|macos-arm|macos-intel>" >&2; exit 2 ;;
esac

fail() { echo "ERROR: $*" >&2; exit 1; }

: "${ARENA_HD:?Set ARENA_HD to ArenaHD-v14.jar}"
[[ "$(basename "$ARENA_HD")" == ArenaHD-v14.jar && -s "$ARENA_HD" ]] || fail "ARENA_HD must be ArenaHD-v14.jar"

ARGS=(build -x test "-Pos=$OS" "-Parch=$ARCH")
if [[ "$PLATFORM" == steamdeck ]]; then ARGS+=(-Psteamdeck=true); fi
if [[ -n "${VERSION_BUILD:-}" ]]; then ARGS+=("-PversionBuild=$VERSION_BUILD"); fi
if [[ -n "${VERSION_HASH:-}" ]]; then ARGS+=("-PversionHash=$VERSION_HASH"); fi
if [[ -n "${VERSION_CHANNEL:-}" ]]; then ARGS+=("-PversionChannel=$VERSION_CHANNEL"); fi
if [[ -n "${VERSION_TIMESTAMP:-}" ]]; then ARGS+=("-PversionTimestamp=$VERSION_TIMESTAMP"); fi
bash ./gradlew "${ARGS[@]}"

LIBS=build/libs
DIST=build/dist
mkdir -p "$LIBS/isos" "$LIBS/mods" "$DIST"
cp "$ARENA_HD" bundled-mods/*.jar "$LIBS/mods/"
# Ship HDMenus as v10 so extracting the 4K texture pack (which contains an older
# HDMenus-v09.jar) never prompts to overwrite it; ModHousekeeping cleans up v09 on launch.
mv "$LIBS/mods/HDMenus-v09.jar" "$LIBS/mods/HDMenus-v10.jar"
echo "Place your ISOs or BINs in this folder" > "$LIBS/isos/help.txt"
echo "Place your mods in this folder" > "$LIBS/mods/help.txt"

# Check the contents before packing
[[ "$(cd "$LIBS/mods" && echo *.jar)" == "ArenaHD-v14.jar HDMenus-v10.jar HDParty-v02.jar Transitions-v02.jar WaterFX-v05.jar WorldFX-v06.jar" ]] || fail "Unexpected mods in $LIBS/mods"
for f in build.gradle gradle/wrapper/gradle-wrapper.jar launch.conf updater.jar gfx lang patches libs; do
  [[ -e "$LIBS/$f" ]] || fail "$f is missing"
done
compgen -G "$LIBS/lod-game-*.jar" > /dev/null || fail "The game jar is missing"
# mogul-dabas also brings a few small Linux libraries to every platform. They are never loaded elsewhere.
for lib in lwjgl lwjgl-{mimalloc,sdl,opengl,opengles,openal,opus,stb,assimp,shaderc,spvc}; do
  compgen -G "$LIBS/libs/$lib-3*-$NATIVES.jar" > /dev/null || fail "$lib has no $NATIVES library"
done

if [[ "$OS" == windows ]]; then
  LAUNCHER="$LIBS/launch.bat"
  SCRIPTS=('!run.bat' '!build.bat')
else
  LAUNCHER="$LIBS/launch.sh"
  SCRIPTS=('!run.sh' '!build.sh' launch.sh gradlew download-java)
  for f in "${SCRIPTS[@]}"; do
    [[ -s "$LIBS/$f" ]] || fail "$f is missing"
    ! grep -q $'\r' "$LIBS/$f" || fail "$f has Windows line endings"
    bash -n "$LIBS/$f"
    chmod +x "$LIBS/$f"
  done
fi
for f in "${SCRIPTS[@]}"; do [[ -s "$LIBS/$f" ]] || fail "$f is missing"; done
if grep -qE '@(false|version|libs|os|arch)@' "$LAUNCHER"; then fail "The launcher still has unfilled placeholders"; fi

# Every library the launcher names must be there
while read -r jar; do
  [[ -f "$LIBS/$jar" ]] || fail "The launcher needs $jar"
done < <(grep -oE 'libs/[^:;" ]+\.jar' "$LAUNCHER" | sort -u)

# Players bring their own discs. Never ship disc images, unpacked game data or saves.
[[ "$(ls "$LIBS/isos")" == help.txt ]] || fail "isos must be empty"
for d in files saves config jdk25; do [[ ! -e "$LIBS/$d" ]] || fail "$d must not be shipped"; done
BAD="$(find "$LIBS" -type f \( -iname '*.iso' -o -iname '*.bin' -o -iname '*.cue' -o -iname '*.img' -o -iname '*.chd' -o -iname '*.mcr' -o -iname '*.dsav' -o -iname '*.tim' \) -print)"
[[ -z "$BAD" ]] || fail "Game data found: $BAD"

rm -f "${DIST:?}/${NAME:?}"
if [[ "$OS" == windows ]]; then
  (cd "$LIBS" && zip -qr "../dist/$NAME" .)
  unzip -tqq "$DIST/$NAME"
else
  tar -czf "$DIST/$NAME" --owner=0 --group=0 -C "$LIBS" .
  tar -tzf "$DIST/$NAME" > /dev/null
fi
# GitHub refuses release files of 2 GiB or more
(( $(stat -c %s "$DIST/$NAME") < 2147483648 )) || fail "$NAME is too large for GitHub"
(cd "$DIST" && sha256sum "$NAME" && ls -lh "$NAME")
