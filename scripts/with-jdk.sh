#!/usr/bin/env bash
# Run a command under a specific JDK major version.
# Usage: scripts/with-jdk.sh <11|17|21> <command> [args...]
#
# JDK lookup order, first match wins:
#   1. JAVA_HOME_<version>, if set (it must point at a JDK of that version)
#   2. /usr/libexec/java_home -v <version> (macOS)
#   3. $(brew --prefix)/opt/openjdk@<version> (Homebrew on macOS or Linux)
set -euo pipefail

SUPPORTED="11 17 21"

if [ "$#" -lt 2 ]; then
  echo "usage: with-jdk.sh <${SUPPORTED// /|}> <command> [args...]" >&2
  exit 2
fi
version="$1"
shift

case " $SUPPORTED " in
  *" $version "*) ;;
  *) echo "with-jdk.sh: unsupported JDK version '$version' (supported: $SUPPORTED)" >&2; exit 2 ;;
esac

java_major() {
  "$1/bin/java" -version 2>&1 | sed -n '1s/.*version "\([0-9]*\)[."].*/\1/p'
}

is_jdk() {
  [ -n "$1" ] && [ -x "$1/bin/java" ] && [ "$(java_major "$1")" = "$version" ]
}

resolve_home() {
  local var="JAVA_HOME_${version}" candidate prefix
  if [ -n "${!var:-}" ]; then
    # An explicit override that is wrong should fail loudly, not fall through to another JDK.
    if is_jdk "${!var}"; then echo "${!var}"; return 0; fi
    echo "with-jdk.sh: $var=${!var} is not a JDK $version" >&2
    return 1
  fi
  if [ -x /usr/libexec/java_home ]; then
    candidate="$(/usr/libexec/java_home -v "$version" 2>/dev/null || true)"
    if is_jdk "$candidate"; then echo "$candidate"; return 0; fi
  fi
  if command -v brew >/dev/null 2>&1; then
    prefix="$(brew --prefix)/opt/openjdk@$version"
    # macOS kegs keep the JDK home inside a bundle; Linux kegs are the home themselves.
    for candidate in "$prefix/libexec/openjdk.jdk/Contents/Home" "$prefix"; do
      if is_jdk "$candidate"; then echo "$candidate"; return 0; fi
    done
  fi
  echo "with-jdk.sh: no JDK $version found (checked JAVA_HOME_$version, /usr/libexec/java_home -v $version," \
    "\$(brew --prefix)/opt/openjdk@$version). Install it (brew install openjdk@$version) or export JAVA_HOME_$version=/path/to/jdk" >&2
  return 1
}

if ! JAVA_HOME="$(resolve_home)"; then
  exit 127
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
exec "$@"
