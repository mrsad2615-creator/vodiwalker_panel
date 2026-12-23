#!/usr/bin/env bash
# Runs a command inside the benchmark's network namespace (BENCH_NS) when it exists, otherwise as-is.
# Used with `exec` from a subshell so that the caller's $! is the command's own PID (ip netns exec execs the command).
if [ -n "${BENCH_NS:-}" ] && [ -e "/var/run/netns/$BENCH_NS" ]; then
  exec ip netns exec "$BENCH_NS" "$@"
fi
exec "$@"
