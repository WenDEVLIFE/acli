#!/usr/bin/env bash
# Consumer smoke test for the published-style Gradle plugin (from mavenLocal).
#
# Usage: gradle-plugin-consumer-smoke.sh [version]
# Requires: JDK 21, Android SDK (ANDROID_HOME or ANDROID_SDK_ROOT), network for Gradle deps.
set -euo pipefail

VERSION="${1:-0.0.0-ci}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/acli-gradle-plugin-smoke.XXXXXX")"
cleanup() {
  rm -rf "$WORK"
}
trap cleanup EXIT

if [ -z "${ANDROID_HOME:-}" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
fi
if [ -z "${ANDROID_HOME:-}" ] || [ ! -d "$ANDROID_HOME" ]; then
  echo "gradle-plugin-consumer-smoke: ANDROID_HOME/ANDROID_SDK_ROOT must point to an Android SDK" >&2
  exit 1
fi

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21 2>/dev/null || true)}"

cd "$REPO_ROOT"
echo "== publishing plugin/core/cli to mavenLocal (version $VERSION)"
./gradlew publishToMavenLocal "-PreleaseVersion=$VERSION" --console=plain -q
./gradlew installDist "-PreleaseVersion=$VERSION" --console=plain -q
CLI="$REPO_ROOT/build/install/acli/bin/acli"
test -x "$CLI"

PROJECT="$WORK/demo"
echo "== creating consumer project"
"$CLI" create "$PROJECT" --name PluginDemo --package com.example.plugindemo --language kotlin --ui compose > /dev/null

python3 - "$PROJECT" "$VERSION" <<'PY'
import pathlib
import sys

project = pathlib.Path(sys.argv[1])
version = sys.argv[2]
settings = project / "settings.gradle.kts"
settings_text = settings.read_text()
assert "repositories {" in settings_text
settings.write_text(settings_text.replace("repositories {", "repositories {\n            mavenLocal()", 1))
build = project / "build.gradle.kts"
build_text = build.read_text()
assert "plugins {" in build_text
build.write_text(build_text.replace("plugins {", f'plugins {{\n    id("io.github.wendevlife.acli") version "{version}"', 1))
PY

cd "$PROJECT"

run_step() {
  local name="$1"
  shift
  local log="$WORK/$name.log"
  if ! "$@" > "$log" 2>&1; then
    echo "FAILED: $name" >&2
    tail -80 "$log" >&2
    exit 1
  fi
}

run_step setup-firebase ./gradlew acliSetup -Pacli.backend=firebase --configuration-cache --configuration-cache-problems=fail --console=plain
grep -q "Applied " "$WORK/setup-firebase.log"
grep -q "backend: firebase" acli.yaml
test -f app/src/main/kotlin/com/example/plugindemo/data/backend/FirebaseProvider.kt
echo "acliSetup backend=firebase: PASS"

run_step setup-noop ./gradlew acliSetup -Pacli.backend=firebase --configuration-cache --configuration-cache-problems=fail --console=plain
grep -q "No changes needed." "$WORK/setup-noop.log"
echo "acliSetup rerun no-op: PASS"

run_step build-firebase ./gradlew assembleDebug testDebugUnitTest --console=plain
grep -q "BUILD SUCCESSFUL" "$WORK/build-firebase.log"
echo "Firebase build: PASS"

run_step setup-supabase ./gradlew acliSetup -Pacli.backend=supabase --configuration-cache --configuration-cache-problems=fail --console=plain
grep -q "Applied " "$WORK/setup-supabase.log"
grep -q "backend: supabase" acli.yaml
test -f app/src/main/kotlin/com/example/plugindemo/data/backend/SupabaseProvider.kt
echo "acliSetup switch firebase -> supabase: PASS"

run_step validate ./gradlew acliValidate --console=plain
grep -q "No compatibility findings." "$WORK/validate.log"
echo "acliValidate: PASS"

run_step build-supabase ./gradlew assembleDebug testDebugUnitTest --console=plain
grep -q "BUILD SUCCESSFUL" "$WORK/build-supabase.log"
echo "Supabase build: PASS"

python3 - "$PROJECT/build.gradle.kts" <<'PY'
import pathlib
import sys

build = pathlib.Path(sys.argv[1])
text = build.read_text()
lines = [line for line in text.splitlines(keepends=True) if "id(\"io.github.wendevlife.acli\")" not in line]
build.write_text("".join(lines))
PY
run_step build-without-plugin ./gradlew assembleDebug --console=plain
grep -q "BUILD SUCCESSFUL" "$WORK/build-without-plugin.log"
echo "Plugin declaration removal build: PASS"

echo "Gradle plugin consumer smoke passed (firebase, supabase, validate, no-op, plugin removal)."
