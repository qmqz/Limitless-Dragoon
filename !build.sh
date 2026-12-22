#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
if [[ -x ./jdk25/Contents/Home/bin/java ]]; then
  export JAVA_HOME="$PWD/jdk25/Contents/Home"
fi

GRADLE_ARGS=(build -x test)
if [[ "${1:-}" == "--test" || "${1:-}" == "test" ]]; then
  GRADLE_ARGS=(build)
fi

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/java" ]]; then
  if [[ -x "./jdk25/bin/java" ]]; then
    export JAVA_HOME="$PWD/jdk25"
  fi
fi

echo "Building Limitless Dragoon 1.0..."
./gradlew "${GRADLE_ARGS[@]}"

mkdir -p build/libs/isos build/libs/mods
if [[ -f build/libs/launch.sh ]]; then
  chmod +x build/libs/launch.sh
fi

echo
echo "Build complete!"
echo "Drop your disc images into ./isos (and mods into ./mods), then run bash !run.sh"
