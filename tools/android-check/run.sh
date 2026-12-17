#!/usr/bin/env bash
# Cross-module checks for the modules the JVM gate cannot compile.
set -euo pipefail
exec python3 "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/check.py"
