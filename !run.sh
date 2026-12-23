#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
if [[ -x ./jdk25/Contents/Home/bin/java ]]; then
  export JAVA_HOME="$PWD/jdk25/Contents/Home"
fi

find_game_jar() {
  for f in build/libs/lod-game-*.jar; do
    if [[ -f "$f" && "$f" != *-sources.jar ]]; then
      echo "$f"
      return 0
    fi
  done
  return 1
}

GAME_JAR="$(find_game_jar || true)"
if [[ -z "$GAME_JAR" ]]; then
  if [[ -d libs && -f launch.sh ]] && compgen -G 'lod-game-*.jar' >/dev/null; then
    exec bash ./launch.sh "$@"
  fi
  echo "No build found yet. Running !build.sh first..."
  bash "./!build.sh"
  GAME_JAR="$(find_game_jar)"
fi

JAVA_BIN="java"
if [[ -x "./jdk25/bin/java" ]]; then
  JAVA_BIN="./jdk25/bin/java"
elif [[ -x "./build/libs/jdk25/bin/java" ]]; then
  JAVA_BIN="./build/libs/jdk25/bin/java"
elif [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
  JAVA_BIN="${JAVA_HOME}/bin/java"
fi

if [[ "$(uname -s)" == "Darwin" ]]; then
  exec "$JAVA_BIN" -XstartOnFirstThread -Djava.awt.headless=true -Xmx2G -ea -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma \
    --add-opens java.base/java.util=ALL-UNNAMED \
    --add-exports java.base/jdk.internal.misc=ALL-UNNAMED \
    --enable-native-access=ALL-UNNAMED \
    -cp "build/libs/libs/*:${GAME_JAR}" legend.game.Main "$@"
else
  exec env __GL_THREADED_OPTIMIZATIONS=0 "$JAVA_BIN" -Xmx2G -ea -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma \
    --add-opens java.base/java.util=ALL-UNNAMED \
    --add-exports java.base/jdk.internal.misc=ALL-UNNAMED \
    --enable-native-access=ALL-UNNAMED \
    -cp "${GAME_JAR}:build/libs/libs/*" legend.game.Main "$@"
fi
