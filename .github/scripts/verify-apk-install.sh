#!/usr/bin/env bash
set -euo pipefail

apk="$(find dist/input -type f -name '*universal*.apk' -print -quit)"
if [[ -z "$apk" || ! -s "$apk" ]]; then
  echo "::error title=Universal APK missing::Expected a non-empty *universal*.apk under dist/input."
  exit 2
fi

echo "Installing $apk ($(stat -c %s "$apk") bytes) on the clean emulator."
if output="$(adb install "$apk" 2>&1)"; then
  printf '%s\n' "$output"
else
  status=$?
  detail="$(printf '%s' "$output" | tr '\r\n' '  ' | cut -c1-1800)"
  echo "adb install failed with exit code $status: $detail"
  echo "::error title=Clean-emulator APK install failed::$detail"
  exit "$status"
fi

if installed_path="$(adb shell pm path io.github.immaghzbad.aetherst.preview 2>&1)" \
  && printf '%s\n' "$installed_path" | tr -d '\r' | grep -q '^package:'; then
  printf 'Package manager confirms installation: %s\n' "$(printf '%s' "$installed_path" | tr '\r\n' '  ')"
else
  detail="$(printf '%s' "${installed_path:-no package path returned}" | tr '\r\n' '  ' | cut -c1-1800)"
  echo "::error title=Installed package not found::Expected io.github.immaghzbad.aetherst.preview; pm path returned: $detail"
  exit 1
fi
