#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

if [[ ! -f "build/libs/launch.sh" ]]; then
  echo "No build found yet. Running !build.sh first..."
  bash "./!build.sh"
fi

if [[ -x "./jdk25/bin/java" ]]; then
  export PATH="$PWD/jdk25/bin:$PATH"
fi

exec bash "build/libs/launch.sh" "$@"
