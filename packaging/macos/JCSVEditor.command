#!/bin/bash
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")" && pwd)"
JAR_FILE="$APP_DIR/JCSVEditor.jar"

if ! command -v java >/dev/null 2>&1; then
  echo "JCSVEditor requires Java 17 or newer."
  echo "Install Java 17+ (e.g. Eclipse Temurin / Homebrew openjdk@21) or download the '-with-jre' .dmg release."
  read -r -p "Press Enter to close..."
  exit 1
fi

exec java -Xmx8g -Xdock:name="JCSVEditor" -jar "$JAR_FILE" "$@"
