#!/usr/bin/env bash
# Where the code stands against the 100 000-line target, per module.
#
# Counts Kotlin production sources only (`*/src/main/**/*.kt`) — the unit the target is
# measured in. Tests are reported separately because they are the reason to trust the rest.
#
# Usage: bash tools/loc/ledger.sh            # table + total
#        bash tools/loc/ledger.sh --brief    # one line
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
TARGET=100000

main_lines() { find "$1" -path '*/src/main/*' -name '*.kt' -print0 2>/dev/null | xargs -0 cat 2>/dev/null | wc -l; }
test_lines() { find "$1" -path '*/src/test/*' -name '*.kt' -print0 2>/dev/null | xargs -0 cat 2>/dev/null | wc -l; }

total_main=0
total_test=0
rows=""
for module in "$ROOT"/app "$ROOT"/benchmark "$ROOT"/core/* "$ROOT"/domain/* "$ROOT"/feature/*; do
  [ -d "$module" ] || continue
  name="${module#"$ROOT"/}"
  m="$(main_lines "$module")"
  t="$(test_lines "$module")"
  total_main=$((total_main + m))
  total_test=$((total_test + t))
  rows+="$(printf '%-28s %7d %7d\n' "$name" "$m" "$t")"$'\n'
done

pct=$(awk -v a="$total_main" -v b="$TARGET" 'BEGIN { printf "%.1f", 100*a/b }')
remaining=$((TARGET - total_main))

if [ "${1:-}" = "--brief" ]; then
  echo "kotlin main: $total_main / $TARGET (${pct}%), remaining: $remaining, tests: $total_test"
  exit 0
fi

printf '%-28s %7s %7s\n' "module" "main" "tests"
printf '%-28s %7s %7s\n' "----------------------------" "-------" "-------"
printf '%s' "$rows"
printf '%-28s %7d %7d\n' "TOTAL" "$total_main" "$total_test"
echo
echo "target   : $TARGET lines of Kotlin production code"
echo "progress : $total_main  (${pct}%)"
echo "remaining: $remaining"
