#!/usr/bin/env bash
# Runs the pure-Kotlin ladder suite without Gradle and without an Android SDK.
#
# Why this exists: the 36-stage ladder lives in `domain:psychometrics`, which is a plain Kotlin/JVM
# module with no Android dependency. That means its tests can be compiled and executed on any JVM,
# even where `gradle`, `kotlinc` and the Android SDK are not installed — which is exactly the
# situation on a machine that can only read the sources.
#
# It compiles `domain/psychometrics/src/main` and every file under `src/test` with the Kotlin compiler
# published on npm (`kotlin-compiler`, a real JVM `kotlin-compiler.jar` plus stdlib), adds a
# five-line stub of `org.junit.Test` so `kotlin.test.Test` resolves, and runs every test method
# of every `*Test` class in that source set by reflection through `LadderTestRunner.kt`.
#
# Usage:  JAVA_HOME=/path/to/jdk17+ bash tools/ladder-check/run.sh
#         (or just `bash tools/ladder-check/run.sh` when `java` is on PATH)
#
# First run needs network access to registry.npmjs.org to fetch ~95 MB of compiler.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
CACHE="${LADDER_CHECK_CACHE:-$ROOT/.kotlin-check}"
WORK="$CACHE/work"
KC_DIR="$CACHE/node_modules/kotlin-compiler/lib"

if ! command -v java >/dev/null 2>&1; then
  echo "error: no 'java' on PATH. Point JAVA_HOME at a JDK 17+ and prepend \$JAVA_HOME/bin to PATH." >&2
  exit 1
fi

if [ ! -f "$KC_DIR/kotlin-compiler.jar" ]; then
  mkdir -p "$CACHE"
  echo "· fetching kotlin-compiler from npm (one time, ~95 MB)…"
  ( cd "$CACHE" && npm init -y >/dev/null 2>&1 && npm install kotlin-compiler --no-audit --no-fund >/dev/null )
fi

mkdir -p "$WORK/domain" "$WORK/junitstub" "$WORK/test"

echo "· compiling domain/psychometrics (main)…"
java -cp "$KC_DIR/kotlin-compiler.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn \
  -classpath "$KC_DIR/kotlin-stdlib.jar" \
  -d "$WORK/domain" \
  $(find "$ROOT/domain/psychometrics/src/main" -name '*.kt')

echo "· compiling the JUnit annotation stub…"
java -cp "$KC_DIR/kotlin-compiler.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn \
  -classpath "$KC_DIR/kotlin-stdlib.jar" \
  -d "$WORK/junitstub" \
  "$ROOT/tools/ladder-check/junit-stub.kt"

echo "· compiling the domain:psychometrics test sources…"
mapfile -t TEST_FILES < <(find "$ROOT/domain/psychometrics/src/test" -name '*.kt' | sort)
java -cp "$KC_DIR/kotlin-compiler.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn \
  -classpath "$KC_DIR/kotlin-stdlib.jar:$KC_DIR/kotlin-test.jar:$KC_DIR/kotlin-test-junit.jar:$WORK/domain:$WORK/junitstub" \
  -d "$WORK/test" \
  "${TEST_FILES[@]}" \
  "$ROOT/tools/ladder-check/LadderTestRunner.kt"

# Every top-level `class …Test` in the test source set is a suite; nothing is discovered by hand.
TEST_CLASSES=()
for f in "${TEST_FILES[@]}"; do
  pkg="$(grep -m1 -E '^package ' "$f" | sed 's/^package //')"
  while read -r cls; do
    [ -n "$cls" ] && TEST_CLASSES+=("${pkg}.${cls}")
  done < <(grep -oE '^class [A-Za-z0-9_]+Test' "$f" | sed 's/^class //')
done

echo "· running ${#TEST_CLASSES[@]} suites…"
java -cp "$WORK/test:$WORK/domain:$WORK/junitstub:$KC_DIR/kotlin-stdlib.jar:$KC_DIR/kotlin-test.jar" \
  LadderTestRunnerKt "${TEST_CLASSES[@]}"
