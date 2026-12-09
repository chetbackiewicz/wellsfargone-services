#!/usr/bin/env bash
# Run a command under a specific JDK major version.
# Usage: scripts/with-jdk.sh <jdk-major> <command> [args...]
#
# JDK lookup order: JAVA_HOME_<major>, JAVA_HOME_<major>_X64/_ARM64 (set by actions/setup-java),
# macOS java_home, the current JAVA_HOME, then /usr/lib/jvm/*.
set -euo pipefail

major="${1:?usage: with-jdk.sh <jdk-major> <command> [args...]}"
shift

java_major() {
  "$1/bin/java" -version 2>&1 | sed -n '1s/.*version "\([0-9]*\)[."].*/\1/p'
}

resolve_home() {
  local var candidate
  for var in "JAVA_HOME_${major}" "JAVA_HOME_${major}_X64" "JAVA_HOME_${major}_ARM64"; do
    candidate="${!var:-}"
    if [ -n "$candidate" ] && [ -x "$candidate/bin/java" ]; then echo "$candidate"; return 0; fi
  done
  if [ -x /usr/libexec/java_home ]; then
    candidate="$(/usr/libexec/java_home -v "$major" 2>/dev/null || true)"
    if [ -n "$candidate" ]; then echo "$candidate"; return 0; fi
  fi
  for candidate in "${JAVA_HOME:-}" /usr/lib/jvm/*; do
    if [ -x "$candidate/bin/java" ] && [ "$(java_major "$candidate")" = "$major" ]; then echo "$candidate"; return 0; fi
  done
  return 1
}

if ! JAVA_HOME="$(resolve_home)"; then
  echo "with-jdk.sh: no JDK $major found. Install one or export JAVA_HOME_${major}=/path/to/jdk" >&2
  exit 127
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
exec "$@"
