#!/bin/bash

# die on errors
set -e

COMPILED="@false@"

if [ "$COMPILED" != "true" ]; then
  echo "You are trying to run the Limitless Dragoon source code. Please see README.md for build instructions."
  read -r -p "Press enter to exit" || true
  exit 1
fi

SCRIPT_DIR="$( cd -- "$( dirname -- "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )"
cd -- "$SCRIPT_DIR"

if [[ "$PWD" == *":"* ]]; then
  echo "Java cannot launch with a colon (:) in the path. Please rename the directory or move Limitless Dragoon to a different directory."
  echo "Current directory: $PWD"
  read -r -p "Press enter to exit" || true
  exit 1
fi

JAVA="./jdk25/bin/java"

if [[ ! -f "$JAVA" ]]; then
  if ! command -v konsole > /dev/null; then
    /bin/bash ./download-java || true
  elif [[ -n "${LD_PRELOAD:-}" ]]; then
    LD_PRELOAD="${LD_PRELOAD/_32/_64}" konsole --fullscreen -e /bin/bash ./download-java || true
  else
    konsole --fullscreen -e /bin/bash ./download-java || true
  fi
fi

if [[ ! -x "$JAVA" ]]; then
  echo "Java executable not found or not executable: $JAVA"
  read -r -p "Press enter to exit" || true
  exit 1
fi

set +e
"$JAVA" -Xmx2G -ea -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma --add-opens java.base/java.util=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED --enable-native-access=ALL-UNNAMED -cp "lod-game-@version@.jar:@libs@" legend.game.Main "$@"
EXIT_CODE=$?
set -e

read -r -p "Press enter to exit" || true
exit "$EXIT_CODE"
