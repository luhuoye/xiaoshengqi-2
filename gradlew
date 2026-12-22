#!/bin/sh
# Minimal wrapper – prefer system/setup-gradle when present
DIR="$(cd "$(dirname "$0")" && pwd)"
if command -v gradle >/dev/null 2>&1; then
  exec gradle -p "$DIR" "$@"
fi
echo "Please install Gradle 8.7+ or use Android Studio" >&2
exit 1
