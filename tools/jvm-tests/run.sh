#!/usr/bin/env bash
# ---------------------------------------------------------------------------------------------
# Run the project's pure-JVM Kotlin tests without Gradle.
#
# Why this exists: this environment cannot install the Android SDK or resolve Maven
# dependencies, so `./gradlew test` is impossible here.  What IS possible is compiling and
# running the modules that have no Android dependency — `domain` (all the island's decision
# logic) and the subset of tests that only touch domain + plain JVM APIs.
#
# What it does:
#   1. compiles the domain module to a jar
#   2. compiles the JUnit shim + reflective runner from tools/jvm-tests/src
#   3. copies the selected tests to a scratch dir and rewrites `import org.junit.Assert.*`
#      into explicit imports (Kotlin cannot star-import from an object; the repo is NOT
#      modified — only the scratch copies)
#   4. runs them from inside the `testing` module, because several tests resolve fixture
#      paths relative to `..` and would otherwise fail on a path error rather than a real one
#
# Usage:  tools/jvm-tests/run.sh              # default suite
#         tools/jvm-tests/run.sh --all-pure   # every test file with no android/androidx import
# ---------------------------------------------------------------------------------------------
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DYNOVA="$ROOT/DYNOVA/dynova"
WORK="${WORK:-/tmp/jvm-tests-work}"
SUITE="default"
[[ "${1:-}" == "--all-pure" ]] && SUITE="all"

# ---- toolchain ----------------------------------------------------------------------------
if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME:-/nonexistent}/bin/java" ]]; then
  source "$ROOT/tools/jvm-tests/bootstrap.sh" >/dev/null
fi
export PATH="$JAVA_HOME/bin:$PATH"

STDLIB="$KC/lib/kotlin-stdlib.jar"
COROUTINES="$KC/lib/kotlinx-coroutines-core-jvm.jar"
KOTLINC="$KC/bin/kotlinc-jvm"

mkdir -p "$WORK"/{domain,shim,tests,tsrc}

# ---- 1. domain ----------------------------------------------------------------------------
echo "[jvm-tests] compiling domain"
"$KOTLINC" $(find "$DYNOVA/domain/src/main" -name '*.kt') \
  -cp "$COROUTINES" -d "$WORK/domain/domain.jar" -nowarn

# ---- 2. shim ------------------------------------------------------------------------------
echo "[jvm-tests] compiling junit shim"
"$KOTLINC" "$ROOT"/tools/jvm-tests/src/org/junit/*.kt \
  -d "$WORK/shim/junit-shim.jar" -nowarn

# ---- 3. pick tests ------------------------------------------------------------------------
TESTDIR="$DYNOVA/testing/src/test/kotlin/com/dynova/testing"
if [[ "$SUITE" == "all" ]]; then
  # every test file that imports neither android nor androidx anywhere
  mapfile -t FILES < <(for f in "$TESTDIR"/*.kt; do
    grep -qE '^import (android|androidx)' "$f" || echo "$f"
  done)
else
  FILES=(
    "$TESTDIR/BackupPrivacyRulesTests.kt"
    "$TESTDIR/DynovaV6PriorityTests.kt"
    "$TESTDIR/IslandShellArchitectureTests.kt"
    "$TESTDIR/LunaAssetQualityTests.kt"
    "$TESTDIR/MediaMetadataPresentationTests.kt"
    "$TESTDIR/ScheduledFocusTests.kt"
    "$TESTDIR/IslandPlacementEngineTests.kt"
    "$TESTDIR/DynovaV610AlignmentTests.kt"
    "$TESTDIR/IslandTimingPolicyTests.kt"
    "$TESTDIR/PriorityArbitrationTests.kt"
    "$TESTDIR/PlaybackPositionCalculatorTests.kt"
    "$TESTDIR/OtpCodeExtractorTests.kt"
    "$TESTDIR/PrivacyRedactionTests.kt"
    "$TESTDIR/SettingsSanitizeTests.kt"
    "$TESTDIR/TimerStateMachineTests.kt"
    "$TESTDIR/TimerPresetsTests.kt"
    "$TESTDIR/NotificationHistoryTests.kt"
    "$TESTDIR/IslandDragPolicyTests.kt"
    "$TESTDIR/GestureIntentTests.kt"
    "$TESTDIR/GlassElevationTests.kt"
    "$TESTDIR/BatteryInsightTests.kt"
    "$TESTDIR/MultiSessionSelectorTests.kt"
    "$TESTDIR/TimeTextTests.kt"
    "$TESTDIR/SpringPhysicsTests.kt"
    "$TESTDIR/TypeRampTests.kt"
    "$TESTDIR/ContrastAuditTests.kt"
    "$TESTDIR/TypographyAxesTests.kt"
    "$TESTDIR/EasingAndOrchestrationTests.kt"
    "$TESTDIR/IconGeometryTests.kt"
    "$TESTDIR/ColorSpacesTests.kt"
    "$TESTDIR/SpacingTests.kt"
    "$TESTDIR/SurfacesTests.kt"
    "$TESTDIR/MotionGesturesTests.kt"
    "$TESTDIR/DepthTests.kt"
    "$TESTDIR/HapticsTests.kt"
    "$TESTDIR/AccessibilityTests.kt"
    "$TESTDIR/SimulationTests.kt"
    "$TESTDIR/CompactChromeTests.kt"
    "$TESTDIR/IslandEffectsTests.kt"
  )
fi

rm -rf "$WORK/tsrc"; mkdir -p "$WORK/tsrc"
for f in "${FILES[@]}"; do
  base=$(basename "$f")
  # star-import from the shim object is not a legal Kotlin form; expand it
  sed -E 's/^import org\.junit\.Assert\.\*$/import org.junit.Assert.assertEquals\nimport org.junit.Assert.assertTrue\nimport org.junit.Assert.assertFalse\nimport org.junit.Assert.assertNull\nimport org.junit.Assert.assertNotNull\nimport org.junit.Assert.assertNotEquals/' \
    "$f" > "$WORK/tsrc/$base"
done

echo "[jvm-tests] compiling ${#FILES[@]} test files"
CP="$WORK/shim/junit-shim.jar:$COROUTINES:$WORK/domain/domain.jar"
"$KOTLINC" "$WORK"/tsrc/*.kt "$DYNOVA/testing/src/main/kotlin/com/dynova/testing/DynovaTestFakes.kt" \
  -cp "$CP" -d "$WORK/tests/tests.jar" -nowarn

# ---- 4. run -------------------------------------------------------------------------------
CLASSES=()
for f in "${FILES[@]}"; do
  CLASSES+=("com.dynova.testing.$(basename "$f" .kt)")
done

# cwd matters: several tests resolve fixture paths from `..`, i.e. relative to the testing
# module.  Running from anywhere else turns a pass into a path error.
cd "$DYNOVA/testing"
# the stdlib must be on the *runtime* classpath too, not only at compile time
"$JAVA_HOME/bin/java" -cp "$STDLIB:$CP:$WORK/tests/tests.jar" org.junit.Runner "${CLASSES[@]}"

# ---- 5. checks on the hand-written JavaScript ----------------------------------------------
# The preview and the effects lab are second implementations of rules that also exist in
# Kotlin. They are only worth having if they cannot drift, so they are checked here rather
# than trusted.
cd "$ROOT"
if command -v node >/dev/null 2>&1; then
  node tools/jvm-tests/check-compact-chrome.mjs | tail -3
fi
