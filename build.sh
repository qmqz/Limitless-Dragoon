#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

GRADLE_ARGS=(build -x test)
if [[ "${1:-}" == "--test" || "${1:-}" == "test" ]]; then
  GRADLE_ARGS=(build)
fi

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/java" ]]; then
  if [[ -x "./jdk25/bin/java" ]]; then
    export JAVA_HOME="$PWD/jdk25"
  fi
fi

echo "Building Severed Chains..."
./gradlew "${GRADLE_ARGS[@]}"

mkdir -p build/libs/isos build/libs/mods
if [[ -f build/libs/launch.sh ]]; then
  chmod +x build/libs/launch.sh
fi

echo
echo "Build complete!"
echo "Output folder: $PWD/build/libs"
echo "Drop your disc images into build/libs/isos and run ./build/libs/launch.sh"
