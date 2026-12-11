#!/usr/bin/env bash
set -euo pipefail

package="io.github.immaghzbad.aetherst.preview"

report_failure() {
  local title="$1" message="$2" status="$3"
  local detail
  detail="$(printf '%s' "$message" | tr '\r\n' '  ' | cut -c1-1800)"
  echo "::error title=$title::$detail"
  exit "$status"
}

# Exercise each APK independently. Uninstall between variants so the second test is
# also a first-install check rather than an update/signature-compatibility check.
for variant in universal arm64-v8a; do
  apk="$(find dist/input -type f -name "*${variant}*.apk" -print -quit)"
  if [[ -z "$apk" || ! -s "$apk" ]]; then
    report_failure "APK missing" "Expected a non-empty *${variant}*.apk under dist/input." 2
  fi

  if installed_path="$(adb shell pm path "$package" 2>&1)" \
    && printf '%s\n' "$installed_path" | tr -d '\r' | grep -q '^package:'; then
    if output="$(adb uninstall "$package" 2>&1)"; then
      echo "Removed prior smoke-test install: $(printf '%s' "$output" | tr '\r\n' ' ')"
    else
      status=$?
      report_failure "Could not reset emulator between APK variants" "$output" "$status"
    fi
  fi

  size="$(wc -c < "$apk" | tr -d '[:space:]')"
  echo "Installing $variant APK: $apk ($size bytes)."
  if output="$(adb install "$apk" 2>&1)"; then
    printf '%s\n' "$output"
  else
    status=$?
    report_failure "Clean-emulator $variant APK install failed" "$output" "$status"
  fi

  if installed_path="$(adb shell pm path "$package" 2>&1)" \
    && printf '%s\n' "$installed_path" | tr -d '\r' | grep -q '^package:'; then
    printf '%s APK installed: %s\n' "$variant" "$(printf '%s' "$installed_path" | tr '\r\n' ' ')"
  else
    report_failure "Installed package not found" "Expected $package after installing $variant; pm path returned: ${installed_path:-no output}." 1
  fi
done
