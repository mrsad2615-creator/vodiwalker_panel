#!/usr/bin/env bash
set -euo pipefail

log="ci-connected-tests.log"
if ./gradlew --no-daemon --console=plain :app:connectedDebugAndroidTest > "$log" 2>&1; then
  cat "$log"
  exit 0
else
  status=$?
fi
cat "$log"
tail -n 90 "$log" >> "${GITHUB_STEP_SUMMARY:-/dev/null}" || true
message=$(python3 -c 'import pathlib,sys; s=" ".join(pathlib.Path(sys.argv[1]).read_text(errors="replace").splitlines()[-25:]); print(s[-3000:].replace("%","%25"))' "$log")
echo "::error::Connected Android UI tests failed (exit $status): $message"
exit "$status"
