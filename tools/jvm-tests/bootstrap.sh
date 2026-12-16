#!/usr/bin/env bash
# ---------------------------------------------------------------------------------------------
# Toolchain bootstrap for the JVM test harness.
#
# This sandbox has no JDK, no Gradle and no Android SDK, and the usual sources for them
# (Adoptium release assets, repo1.maven.org, dl.google.com) are not reachable.  A JDK and the
# Kotlin compiler ARE reachable through package mirrors that are, so they are fetched from
# there.  Everything lands under $JVM_TOOLCHAIN (default /tmp/jvm-toolchain) and is never
# committed.
#
#   python wheel  jdk4py            -> OpenJDK 25 runtime (JRE; no javac, which we do not need
#                                     because Kotlin compiles straight to bytecode)
#   npm package   kotlin-compiler   -> Kotlin 2.5.0 compiler, and it ships
#                                     kotlinx-coroutines-core-jvm.jar in its lib/ directory,
#                                     which is what the domain module needs.
#
# Sets up: JAVA_HOME, KC, and prints what it found.
# ---------------------------------------------------------------------------------------------
set -euo pipefail

TOOLCHAIN="${JVM_TOOLCHAIN:-/tmp/jvm-toolchain}"
KC_VERSION="${KC_VERSION:-2.5.0}"
JDK_WHEEL_VERSION="${JDK_WHEEL_VERSION:-25.0.5.1}"

mkdir -p "$TOOLCHAIN"/{wheel,ext,jdk,npm}

# ---- JDK ---------------------------------------------------------------------------------
if [[ ! -x "$TOOLCHAIN/jdk/bin/java" ]]; then
  echo "[bootstrap] fetching jdk4py wheel (OpenJDK $JDK_WHEEL_VERSION)"
  pip download "jdk4py==$JDK_WHEEL_VERSION" --no-deps -d "$TOOLCHAIN/wheel" >/dev/null
  WHEEL=$(ls "$TOOLCHAIN"/wheel/jdk4py-*.whl | head -1)
  rm -rf "$TOOLCHAIN/ext"; mkdir -p "$TOOLCHAIN/ext"
  python3 -m zipfile -e "$WHEEL" "$TOOLCHAIN/ext/"
  # the wheel ships the runtime read-only; java must be executable
  rm -rf "$TOOLCHAIN/jdk"
  cp -a "$TOOLCHAIN/ext/jdk4py/java-runtime" "$TOOLCHAIN/jdk"
  chmod -R u+x "$TOOLCHAIN/jdk/bin"
fi
export JAVA_HOME="$TOOLCHAIN/jdk"
export PATH="$JAVA_HOME/bin:$PATH"

# ---- Kotlin compiler ---------------------------------------------------------------------
if [[ ! -x "$TOOLCHAIN/npm/node_modules/kotlin-compiler/bin/kotlinc-jvm" ]]; then
  echo "[bootstrap] fetching kotlin-compiler $KC_VERSION from npm"
  ( cd "$TOOLCHAIN/npm" && npm install "kotlin-compiler@$KC_VERSION" --no-audit --no-fund >/dev/null )
fi
export KC="$TOOLCHAIN/npm/node_modules/kotlin-compiler"
chmod -R u+x "$KC/bin" 2>/dev/null || true

# ---- report ------------------------------------------------------------------------------
"$JAVA_HOME/bin/java" -version 2>&1 | head -1 | sed 's/^/[bootstrap] /'
"$KC/bin/kotlinc-jvm" -version 2>&1 | head -1 | sed 's/^/[bootstrap] /'
[[ -f "$KC/lib/kotlinx-coroutines-core-jvm.jar" ]] \
  && echo "[bootstrap] coroutines: yes" \
  || { echo "[bootstrap] coroutines: MISSING"; exit 1; }
echo "[bootstrap] JAVA_HOME=$JAVA_HOME"
echo "[bootstrap] KC=$KC"
