#!/bin/sh
# Makes ArenaHD-v14.jar from the ArenaHD-v13.jar in release 1.0: the same art without the original game textures,
# which the mod now reads from the player's own files.
# usage: build.sh <ArenaHD-v13.jar> <ArenaHD-v14.jar>   (from the repository root)
set -e
new=$(mktemp -d)
cp -r bundled-mods/src/ArenaHD-v14/classes/seraphim "$new/"
mkdir "$new/seraphim/arena/uv"
cp android/src/hdpack/resources/seraphim/arena/uv/* "$new/seraphim/arena/uv/"
"${PYTHON:-python3}" tools/hdpack/rebuild_jar.py "$1" "$2" "$new" seraphim/arena/tim/
