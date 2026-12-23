#!/usr/bin/env bash
# Runs the SUKOON pure-domain test suite on a bare JVM (no Android SDK, no
# Maven). Requires a JDK 17+ and kotlinc on PATH (or set JAVA_HOME/KOTLINC).
#
#   ./tools/run-local-tests.sh
#
# The same suites run under JUnit in CI via `./gradlew :app:testDebugUnitTest`.
set -euo pipefail
cd "$(dirname "$0")/.."

OUT=build/local-tests
mkdir -p "$OUT"

SOURCES=(
  app/src/main/java/com/sukoon/dhikr/domain/model/Models.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/Json.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/CounterEngine.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/StatsAggregator.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/GoalsEngine.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/ReminderPlanner.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/BackupCodec.kt
  app/src/main/java/com/sukoon/dhikr/domain/logic/SeedContent.kt
  app/src/test/java/com/sukoon/dhikr/testing/MiniTest.kt
  app/src/test/java/com/sukoon/dhikr/testing/DomainTests.kt
  app/src/test/java/com/sukoon/dhikr/testing/LocalTestMain.kt
)

kotlinc -nowarn -d "$OUT" "${SOURCES[@]}"

KOTLIN_STDLIB="${KOTLIN_STDLIB:-$(dirname "$(command -v kotlinc)")/../lib/kotlin-stdlib.jar}"
java -cp "$OUT:$KOTLIN_STDLIB" com.sukoon.dhikr.testing.LocalTestMainKt
