#!/usr/bin/env sh
# Lightweight Gradle launcher for environments where the wrapper JAR is unavailable.
# Downloads the pinned Gradle distribution once, then runs it normally.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
GRADLE_VERSION="8.13"
GRADLE_HOME_BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/blurcam-distributions"
GRADLE_HOME="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION"
GRADLE_BIN="$GRADLE_HOME/bin/gradle"
ARCHIVE="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION-bin.zip"

if [ ! -x "$GRADLE_BIN" ]; then
  mkdir -p "$GRADLE_HOME_BASE"
  if [ ! -s "$ARCHIVE" ] || ! unzip -tq "$ARCHIVE" >/dev/null 2>&1; then
    rm -f "$ARCHIVE" "$ARCHIVE.part"
    URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
    echo "Downloading Gradle $GRADLE_VERSION..."
    if command -v curl >/dev/null 2>&1; then
      curl -fL --retry 3 --connect-timeout 20 "$URL" -o "$ARCHIVE.part"
    elif command -v wget >/dev/null 2>&1; then
      wget -O "$ARCHIVE.part" "$URL"
    else
      echo "Install curl or wget first." >&2
      exit 1
    fi
    mv "$ARCHIVE.part" "$ARCHIVE"
    unzip -tq "$ARCHIVE" >/dev/null
  fi
  command -v unzip >/dev/null 2>&1 || { echo "Install unzip first." >&2; exit 1; }
  unzip -q -o "$ARCHIVE" -d "$GRADLE_HOME_BASE"
fi
exec "$GRADLE_BIN" -p "$ROOT" "$@"
