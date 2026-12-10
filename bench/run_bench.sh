#!/usr/bin/env bash
# Link benchmark of the AetherST core on an Android emulator (run by .github/workflows/aetherst-bench.yml
# through reactivecircus/android-emulator-runner, which provides a booted emulator and adb).
#
# What is measured, and how:
#   * The core binary is the APK's own x86_64 build (AetherST/app/src/main/jniLibs/x86_64/libaether.so), pushed to
#     the emulator and started exactly the way the app starts it (same arguments and environment).
#   * netem (delay + jitter + loss) is applied inside the emulator on its network interface, so every packet of the
#     WireGuard tunnel crosses the shaped link. The measurements themselves go through `adb forward`, which does
#     not cross that interface: only the tunnel is shaped, never the measurement channel.
#   * curl (on the runner) talks to the core's SOCKS5 listener through the forward with remote DNS, like the app's
#     LinkProbe: full HTTPS requests to www.cloudflare.com (round trip) and downloads from speed.cloudflare.com.
#   * "ready" is the first HTTPS request that succeeds through the tunnel (data plane validated), timed from the
#     process start with 250 ms resolution.
#
# What this is NOT: the Iranian network. There is no DPI, no throttling and no carrier loss pattern here — only the
# delay/jitter/loss given to netem. Absolute figures belong to the runner; comparisons between edges, profiles and
# settings under the same shaping are what transfer.
#
# Output: bench/results/<run>/results.json (one object per measurement), core.log per run, summary.md.
set -u
cd "$(dirname "$0")/.."
# Trace file: everything the script prints or any command reports (stderr included) lands here synchronously, and
# the last lines are re-emitted as check-run notices on exit — the one channel a reader without log access has.
TRACE_FILE="${BENCH_TRACE_FILE:-/tmp/aether-bench-trace.log}"   # (TRACE is the Cloudflare trace URL below)
: > "$TRACE_FILE"
exec 3>&1                      # fd 3 = the runner's stdout (workflow commands must go there)
exec >> "$TRACE_FILE" 2>&1     # everything else: stdout and stderr of every command -> trace
# GitHub shows at most 10 notices per step (run 48169470848: every notice after the tenth was dropped), so the
# results and the trace tail are each sent as ONE notice, with newlines encoded as %0A.
NOTES=""
notice() { NOTES="$NOTES
$*"; echo "[bench] $*"; }
enc() { sed 's/%/%25/g; s/\r/%0D/g' | awk '{ printf "%s%%0A", $0 }'; }
emit_notices() {
  echo "[bench] script ended at line $LINENO (exit $?)"
  [ -n "$NOTES" ] && echo "::notice title=AetherST bench results::$(printf '%s' "$NOTES" | enc)" >&3
  echo "::notice title=AetherST bench trace (last lines)::$(tail -n "${TRACE_TAIL:-45}" "$TRACE_FILE" | cut -c1-200 | enc)" >&3
}
trap emit_notices EXIT

# Network profile. BENCH_PROFILE=iran_mobile (default) stands for Hamrah Aval mobile data on a cell tower:
# CGNAT, a longer and jitterier round trip, 2-3% loss and a per-flow cap on international traffic; iran_fixed
# for a home line; lab for the old 200 ms ± 20 / 1% without a cap. DELAY_MS/JITTER_MS/LOSS_PCT/RATE_MBPS override.
BENCH_PROFILE="${BENCH_PROFILE:-iran_mobile}"
case "$BENCH_PROFILE" in
  iran_mobile) DEF_DELAY=90;  DEF_JITTER=40; DEF_LOSS=3; DEF_RATE=20 ;;
  iran_fixed)  DEF_DELAY=55;  DEF_JITTER=10; DEF_LOSS=1; DEF_RATE=40 ;;
  lab)         DEF_DELAY=200; DEF_JITTER=20; DEF_LOSS=1; DEF_RATE=0 ;;
  *) echo "::error title=AetherST bench::unknown BENCH_PROFILE '$BENCH_PROFILE' (iran_mobile | iran_fixed | lab)"; exit 2 ;;
esac
DELAY_MS="${DELAY_MS:-$DEF_DELAY}"
JITTER_MS="${JITTER_MS:-$DEF_JITTER}"
LOSS_PCT="${LOSS_PCT:-$DEF_LOSS}"
RATE_MBPS="${RATE_MBPS:-$DEF_RATE}"
EDGES="${EDGES:-162.159.192.1:2408,188.114.96.1:2408,162.159.192.1:1701,188.114.96.1:4500,162.159.193.1:908,188.114.97.1:854}"
PROFILE="${PROFILE:-high}"
OUT="bench/results/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$OUT"

BIN="AetherST/app/src/main/jniLibs/x86_64/libaether.so"
DEV_DIR=/data/local/tmp/aether
PORT=1820
SOCKS="127.0.0.1:$PORT"
TRACE="https://www.cloudflare.com/cdn-cgi/trace"
DOWN="https://speed.cloudflare.com/__down?bytes="

# Every device call is time-bounded: an emulator that goes offline mid-run must not hang the job (the first
# run of this benchmark was cancelled at the 60-min job timeout with no log to show where it stood).
ADB_BIN="$(command -v adb)"
[ -n "$ADB_BIN" ] || { echo "::error title=AetherST bench::adb is not on PATH"; exit 2; }
adb() { timeout 90 "$ADB_BIN" "$@"; }
log() { echo "[bench] $*"; }

adb wait-for-device
notice "emulator up: Android $(adb shell getprop ro.build.version.release | tr -d '\r') (SDK $(adb shell getprop ro.build.version.sdk | tr -d '\r')), $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
adb root >/dev/null 2>&1 || notice "adb root not available (netem needs it)"
adb wait-for-device
adb shell "mkdir -p $DEV_DIR" 
adb push "$BIN" "$DEV_DIR/aether" >/dev/null || { log "push failed"; exit 1; }
adb shell "chmod 755 $DEV_DIR/aether"
adb forward tcp:$PORT tcp:$PORT >/dev/null

# Every non-loopback interface of the emulator gets the shaping. Android routes by policy (per-uid tables), so
# the interface `ip route get` names for the shell is not necessarily the one the core's packets leave by
# (run 48167606707: netem on eth0 only, and the tunnel's HTTPS round trip still read 31-73 ms).
# Keep the interface list space-separated: it is embedded in one quoted `adb shell` command below, where literal
# newlines would split the remote `for` statement (and /system/bin/sh would error at the second interface name).
IFACES="$(adb shell 'ls /sys/class/net' | tr -d '\r' | grep -v -E '^(lo|dummy0|ifb[0-9]+|tun[0-9]+)$' | paste -sd ' ' -)"
[ -n "$IFACES" ] || IFACES=eth0
log "interfaces: $(echo $IFACES)"

NETEM_OK=0
set_netem() { # delay jitter loss [rate_mbit] — a rate of 0 means no cap
  local shaped="" i rate=""
  [ "${4:-0}" \> 0 ] 2>/dev/null && rate=" rate ${4}mbit"
  for i in $IFACES; do
    adb shell "tc qdisc del dev $i root 2>/dev/null; tc qdisc add dev $i root netem delay ${1}ms ${2}ms loss ${3}%$rate" >/dev/null 2>&1
    adb shell "tc qdisc show dev $i" | tr -d '\r' | grep -q netem && shaped="$shaped $i"
  done
  { for i in $IFACES; do echo "== $i"; adb shell "tc qdisc show dev $i" | tr -d '\r'; done; } > "$OUT/tc.txt"
  NETEM_OK=0; [ -n "$shaped" ] && NETEM_OK=1
  SHAPED_IFACES="$shaped"
}
clear_netem() { local i; for i in $IFACES; do adb shell "tc qdisc del dev $i root 2>/dev/null" >/dev/null 2>&1; done; }
# Control measurement: the device's own ping to 1.1.1.1 must show the delay, or the shaping is not on the path.
control_ping() { # prints the average rtt in ms of four pings from the device to 1.1.1.1
  local out
  out="$(adb shell "ping -c 4 -W 3 1.1.1.1 2>&1" | tr -d '\r')"
  echo "control ping, raw: $(echo "$out" | tail -3 | tr '\n' ' ' | cut -c1-220)"
  echo "$out" | awk -F'/' '/min\/avg\/max/ { print $2 }' | tail -1
}

adb shell "cd $DEV_DIR && ./aether --help" > "$OUT/help.txt" 2>&1 || true

# Starts the core with the app's own arguments/env. $1 = pinned edge or "" (scan). Extra env via EXTRA_ENV.
start_core() {
  local pin="${1:-}"
  local args="--bind $SOCKS -4 --no-quick-reconnect --keepalive 5 --validate-secs 10 --reconnect-secs 2"
  local env="AETHER_PROTOCOL=wg AETHER_NOIZE=balanced AETHER_SCAN=turbo AETHER_IP=auto AETHER_SOCKS=$SOCKS AETHER_PERF_PROFILE=$PROFILE AETHER_LOG_LEVEL=info AETHER_QUICK_RECONNECT=0 ${EXTRA_ENV:-}"
  if [ -n "$pin" ]; then
    args="$args --peer $pin --wg-peer $pin"
    env="$env AETHER_WG_PEER=$pin AETHER_PEER=$pin"
  fi
  adb shell "rm -f $DEV_DIR/core.log"
  # nohup + redirected descriptors: the core survives the end of the adb shell session.
  CORE_PID="$(adb shell "cd $DEV_DIR && env $env nohup ./aether $args > core.log 2>&1 & echo \$!" | tr -d '\r' | tail -1)"
  CORE_T0=$(date +%s.%N)
}

stop_core() {
  [ -n "${CORE_PID:-}" ] && adb shell "kill ${CORE_PID} 2>/dev/null" >/dev/null 2>&1
  # Wait for the listener to go, so the next run never lands on a held port.
  for _ in $(seq 1 40); do
    curl -s -m 1 --socks5-hostname "$SOCKS" -o /dev/null "$TRACE" 2>/dev/null && sleep 0.25 || break
  done
  # Belt and braces: the core's command line is "./aether --bind ..." (it is started from its directory), so the
  # pattern matches that, not the directory path.
  adb shell "pkill -f 'aether --bind' 2>/dev/null" >/dev/null 2>&1
  CORE_PID=""
}

# First successful request through the tunnel = ready. Prints the milliseconds since start, or "" on timeout.
wait_ready() { # max seconds
  local deadline=$(( $(date +%s) + ${1:-60} ))
  while [ "$(date +%s)" -lt "$deadline" ]; do
    if [ "$(curl -s -m 3 --socks5-hostname "$SOCKS" -o /dev/null -w '%{http_code}' "$TRACE" 2>/dev/null)" = "200" ]; then
      awk -v a="$CORE_T0" -v b="$(date +%s.%N)" 'BEGIN { printf "%.0f", (b - a) * 1000 }'
      return 0
    fi
    sleep 0.25
  done
  return 1
}

# Full HTTPS request: median of N values of a curl timing (ms).
rtt_median() { # n field
  local n="${1:-5}" field="${2:-time_starttransfer}" vals v
  vals=""
  for _ in $(seq 1 "$n"); do
    v="$(curl -s -m 20 --socks5-hostname "$SOCKS" -o /dev/null -w "%{$field}" "$TRACE" 2>/dev/null)"
    # curl reports seconds (0.712345); the median is taken in whole milliseconds.
    [ -n "$v" ] && [ "$(echo "$v" | awk '{printf "%d", $1 * 1000}')" -gt 0 ] && vals="$vals $(echo "$v" | awk '{printf "%.0f", $1 * 1000}')"
  done
  echo "$vals" | tr ' ' '\n' | sed '/^$/d' | sort -n | awk '{a[NR]=$1} END {if (NR==0) print ""; else print a[int((NR+1)/2)]}'
}

# One download: prints "bytes_per_second seconds" (empty on failure).
download() { # bytes maxseconds
  curl -s -m "${2:-60}" --socks5-hostname "$SOCKS" -o /dev/null -w '%{speed_download} %{time_total} %{size_download}' "${DOWN}${1}" 2>/dev/null
}

# Four parallel downloads of 4 MB: prints the summed throughput in bytes/s and the wall time.
parallel4() {
  local f0 t0 t1
  t0=$(date +%s.%N)
  f0="$(download 4000000 60 & download 4000000 60 & download 4000000 60 & download 4000000 60; wait)"
  t1=$(date +%s.%N)
  # Two lines: the summed throughput, then the per-flow figures (a subshell cannot set the caller's variables).
  echo "$f0" | awk -v wall="$(echo "$t1 - $t0" | bc)" '{s+=$1} END {printf "%.0f %.2f", s, wall}'
  echo "$f0" | awk '{printf "%.0f kbit/s over %.1fs (%d MB); ", $1*8/1000, $2, $3/1000000}'
}

emit() { # json fields...
  echo "$*" >> "$OUT/results.jsonl"
}

log "netem: delay ${DELAY_MS}ms ± ${JITTER_MS}ms, loss ${LOSS_PCT}%, rate ${RATE_MBPS:-0} mbit/s on [$(echo $IFACES)]"
if [ "$DELAY_MS" -gt 0 ]; then
  set_netem "$DELAY_MS" "$JITTER_MS" "$LOSS_PCT" "$RATE_MBPS"
  if [ "$NETEM_OK" = 1 ]; then
    CP="$(control_ping)"
    notice "netem applied on [${SHAPED_IFACES# }]: delay ${DELAY_MS}ms ± ${JITTER_MS}ms, loss ${LOSS_PCT}%, rate ${RATE_MBPS:-0} mbit/s; control ping from the device to 1.1.1.1 averages ${CP:-?} ms (the one-way delay must be visible here, or the shaping is not on the path)"
  else
    notice "WARNING: netem is not available on this kernel -> every row below is unshaped"
  fi
else
  clear_netem
fi

# ---- Experiment A: the core's own hunt (no pinned edge) under the shaped link.
log "A: scan (no pin)"
start_core ""
READY="$(wait_ready 90 || true)"
if [ -n "$READY" ]; then
  RTT="$(rtt_median 5)"; TLS="$(rtt_median 5 time_appconnect)"
  DOWN1="$(download 10000000 60)"
  emit "{\"exp\":\"scan\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"profile\":\"$PROFILE\",\"ready_ms\":$READY,\"rtt_ms\":${RTT:-null},\"tls_ms\":${TLS:-null},\"single_bps\":$(echo "$DOWN1" | awk '{printf "%.0f", $1}')}"
  notice "A scan: ready ${READY} ms, HTTPS RTT ${RTT} ms, single flow $(echo "$DOWN1" | awk '{printf "%.1f Mbit/s", $1*8/1e6}')"
else
  emit "{\"exp\":\"scan\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"profile\":\"$PROFILE\",\"ready_ms\":null}"
  notice "A scan: never became ready in 90 s"
fi
adb pull "$DEV_DIR/core.log" "$OUT/core-scan.log" >/dev/null 2>&1 || true
echo "--- core scan log (lines about edges/scan/selection):"
grep -iE 'scan|select|chosen|edge|gateway|rtt|latency|best' "$OUT/core-scan.log" 2>/dev/null | cut -c1-200 | head -40
echo "--- help:"
head -40 "$OUT/help.txt" 2>/dev/null | cut -c1-160
stop_core

# ---- Experiment B: each pinned edge — handshake time, round trip, single-flow throughput.
BEST=""; BEST_RTT=""
for e in ${EDGES//,/ }; do
  log "B: pinned $e"
  start_core "$e"
  READY="$(wait_ready 60 || true)"
  if [ -n "$READY" ]; then
    RTT="$(rtt_median 5)"; TLS="$(rtt_median 5 time_appconnect)"
    DOWN1="$(download 5000000 60)"
    BPS="$(echo "$DOWN1" | awk '{printf "%.0f", $1}')"
    emit "{\"exp\":\"pinned\",\"edge\":\"$e\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"profile\":\"$PROFILE\",\"ready_ms\":$READY,\"rtt_ms\":${RTT:-null},\"tls_ms\":${TLS:-null},\"single_bps\":$BPS}"
    notice "B pinned $e: ready ${READY} ms, HTTPS RTT ${RTT} ms, single flow $(echo "$BPS" | awk '{printf "%.1f Mbit/s", $1*8/1e6}')"
    if [ -z "$BEST_RTT" ] || [ "${RTT:-99999}" -lt "$BEST_RTT" ]; then BEST="$e"; BEST_RTT="${RTT:-99999}"; fi
  else
    emit "{\"exp\":\"pinned\",\"edge\":\"$e\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"profile\":\"$PROFILE\",\"ready_ms\":null}"
    notice "B pinned $e: never became ready in 60 s"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-pinned-$(echo "$e" | tr ':.' '__').log" >/dev/null 2>&1 || true
  stop_core
done

# ---- Experiment C: perf profile on the best measured edge (the app's "auto" = High).
[ -n "$BEST" ] || BEST="$(echo "${EDGES}" | cut -d, -f1)"
for p in medium high; do
  log "C: profile $p on $BEST"
  PROFILE="$p" EXTRA_ENV="" start_core "$BEST"
  READY="$(wait_ready 60 || true)"
  if [ -n "$READY" ]; then
    RTT="$(rtt_median 5)"
    DOWN1="$(download 10000000 60)"
    DOWN2="$(download 10000000 60)"
    S2="$(echo "$DOWN2" | awk '{printf "%.0f", $1}')"
    P4_OUT="$(parallel4)"
    P4="$(echo "$P4_OUT" | head -1)"
    P4_FLOWS="$(echo "$P4_OUT" | tail -1)"
    emit "{\"exp\":\"profile\",\"profile\":\"$p\",\"edge\":\"$BEST\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"ready_ms\":$READY,\"rtt_ms\":${RTT:-null},\"single_bps\":$(echo "$DOWN1" | awk '{printf "%.0f", $1}'),\"parallel4_bps\":$(echo "$P4" | awk '{printf "%.0f", $1}'),\"parallel4_flows\":\"$(echo "$P4_FLOWS" | tr '\n' ';' | tr -d ' ')\",\"single_sample2_bps\":${S2:-null}}"
    notice "C profile $p on $BEST: single $(echo "$DOWN1" | awk '{printf "%.1f", $1*8/1e6}') / $(echo "$DOWN2" | awk '{printf "%.1f", $1*8/1e6}') Mbit/s (two samples), 4 flows $(echo "$P4" | awk '{printf "%.1f", $1*8/1e6}') Mbit/s [$P4_FLOWS]"
  else
    log "C: $p never became ready"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-profile-$p.log" >/dev/null 2>&1 || true
  stop_core
done
PROFILE="high"

# ---- Experiment D: the same best edge with no shaping, for the runner's own clean-path reference.
if [ "$DELAY_MS" -gt 0 ]; then
  log "D: clean path (no netem) on $BEST"
  clear_netem
  start_core "$BEST"
  READY="$(wait_ready 60 || true)"
  if [ -n "$READY" ]; then
    RTT="$(rtt_median 5)"
    DOWN1="$(download 10000000 60)"
    emit "{\"exp\":\"pinned\",\"edge\":\"$BEST\",\"netem\":{\"delay_ms\":0,\"jitter_ms\":0,\"loss_pct\":0},\"profile\":\"$PROFILE\",\"ready_ms\":$READY,\"rtt_ms\":${RTT:-null},\"single_bps\":$(echo "$DOWN1" | awk '{printf "%.0f", $1}')}"
    notice "D clean path $BEST: ready ${READY} ms, HTTPS RTT ${RTT} ms, single flow $(echo "$DOWN1" | awk '{printf "%.1f Mbit/s", $1*8/1e6}')"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-clean.log" >/dev/null 2>&1 || true
  stop_core
fi

# ---- Experiment E: a 1410-byte path MTU (what the auto-detect measured on the user's line). NordVPN sizes a
# WireGuard tunnel at path MTU - 80 and documents the failure of an oversized tunnel MTU as "small requests work,
# large transfers stall" (nordvpn-mtu-repro). The core's own WG MTU is not exposed, so this is measured: the
# emulator's interface is capped at 1410 and a 10 MB download is attempted; a download that stops far short of
# its size while the round trip keeps answering is that stall.
if [ "$DELAY_MS" -gt 0 ]; then set_netem "$DELAY_MS" "$JITTER_MS" "$LOSS_PCT"; fi
ORIG_MTU="$(adb shell "cat /sys/class/net/$(echo $IFACES | awk '{print $1}')/mtu" | tr -d '\r')"
log "E: path MTU 1410 (interfaces were $ORIG_MTU)"
for i in $IFACES; do adb shell "ip link set dev $i mtu 1410" >/dev/null 2>&1; done
start_core "$BEST"
READY="$(wait_ready 60 || true)"
if [ -n "$READY" ]; then
  RTT="$(rtt_median 3)"
  DOWNE="$(download 10000000 45)"
  SIZE_E="$(echo "$DOWNE" | awk '{print $3}')"
  emit "{\"exp\":\"mtu1410\",\"edge\":\"$BEST\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT},\"ready_ms\":$READY,\"rtt_ms\":${RTT:-null},\"bytes_of_10M\":${SIZE_E:-0},\"single_bps\":$(echo "$DOWNE" | awk '{printf "%.0f", $1}')}"
  notice "E path MTU 1410 on $BEST: HTTPS RTT ${RTT} ms, delivered $((${SIZE_E:-0} / 1000000)) of 10 MB in $(echo "$DOWNE" | awk '{printf "%.1f", $2}') s ($(echo "$DOWNE" | awk '{printf "%.1f Mbit/s", $1*8/1e6}'))"
else
  notice "E path MTU 1410 on $BEST: never became ready"
fi
adb pull "$DEV_DIR/core.log" "$OUT/core-mtu1410.log" >/dev/null 2>&1 || true
stop_core
for i in $IFACES; do adb shell "ip link set dev $i mtu ${ORIG_MTU:-1500}" >/dev/null 2>&1; done

# ---- Experiment F: a 3-second blackout on the path (throttling / burst blocking), then the time until the
# tunnel answers again — the figure a user feels as "the line dropped and came back".
if [ "$DELAY_MS" -gt 0 ] && [ "$NETEM_OK" = 1 ]; then
  log "F: blackout 3 s on $BEST, then recovery"
  set_netem "$DELAY_MS" "$JITTER_MS" "$LOSS_PCT" "$RATE_MBPS"
  start_core "$BEST"
  READY0="$(wait_ready 60 || true)"
  if [ -n "$READY0" ]; then
    set_netem "$DELAY_MS" "$JITTER_MS" 100 0
    sleep 3
    set_netem "$DELAY_MS" "$JITTER_MS" "$LOSS_PCT" "$RATE_MBPS"
    T0=$(date +%s.%N); RECOVER=""
    for _ in $(seq 1 240); do
      if [ "$(curl -s -m 2 --socks5-hostname "$SOCKS" -o /dev/null -w '%{http_code}' "$TRACE" 2>/dev/null)" = "200" ]; then
        RECOVER="$(awk -v a="$T0" -v b="$(date +%s.%N)" 'BEGIN { printf "%.0f", (b - a) * 1000 }')"; break
      fi
      sleep 0.25
    done
    RTT_AFTER="$(rtt_median 5)"
    emit "{\"exp\":\"blackout\",\"edge\":\"$BEST\",\"profile\":\"$PROFILE\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT,\"rate_mbps\":$RATE_MBPS},\"ready_ms\":$READY0,\"recover_ms\":${RECOVER:-null},\"rtt_after_ms\":${RTT_AFTER:-null}}"
    notice "F blackout 3 s on $BEST: the tunnel answered again ${RECOVER:-never} ms after the path came back; HTTPS RTT after that ${RTT_AFTER:-?} ms"
  else
    emit "{\"exp\":\"blackout\",\"edge\":\"$BEST\",\"profile\":\"$PROFILE\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT,\"rate_mbps\":$RATE_MBPS},\"ready_ms\":null}"
    notice "F blackout on $BEST: the core never became ready"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-blackout.log" >/dev/null 2>&1 || true
  stop_core
fi

# ---- Experiment G: the app's own health check (https://www.gstatic.com/generate_204 — the number shown as
# "Ping" in the app), median of five full requests through the tunnel.
if [ "$DELAY_MS" -gt 0 ] && [ "$NETEM_OK" = 1 ]; then
  log "G: app health check (gstatic generate_204) on $BEST"
  start_core "$BEST"
  READY0="$(wait_ready 60 || true)"
  if [ -n "$READY0" ]; then
    H=""
    for _ in 1 2 3 4 5; do
      v="$(curl -s -m 20 --socks5-hostname "$SOCKS" -o /dev/null -w '%{time_starttransfer}' https://www.gstatic.com/generate_204 2>/dev/null)"
      [ -n "$v" ] && H="$H $(echo "$v" | awk '{printf "%.0f", $1 * 1000}')"
    done
    HM="$(echo "$H" | tr ' ' '\n' | sed '/^$/d' | sort -n | awk '{a[NR]=$1} END {if (NR==0) print ""; else print a[int((NR+1)/2)]}')"
    emit "{\"exp\":\"healthcheck\",\"edge\":\"$BEST\",\"profile\":\"$PROFILE\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT,\"rate_mbps\":$RATE_MBPS},\"ready_ms\":$READY0,\"rtt_ms\":${HM:-null},\"url\":\"gstatic generate_204\"}"
    notice "G app health check on $BEST (gstatic generate_204): median ${HM:-?} ms over 5 requests"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-healthcheck.log" >/dev/null 2>&1 || true
  stop_core
fi

# ---- Experiment H: DPI-style interference. A middlebox that recognises the WireGuard handshake does not have to
# block the port — dropping every other datagram to it is enough to slow a flow down. Half of the UDP datagrams to
# the edge's port are dropped here (on top of the profile's loss) and the question is how long the core still needs
# to bring the tunnel up. Nothing here inspects packet contents: a real DPI reads the handshake, this only imitates
# its effect on the wire.
if [ "$DELAY_MS" -gt 0 ] && [ "$NETEM_OK" = 1 ]; then
  PORT_H="${BEST##*:}"
  RULE="-p udp --dport $PORT_H -m statistic --mode random --probability 0.5 -j DROP"
  if adb shell "iptables -I OUTPUT $RULE" >/dev/null 2>&1 && adb shell "iptables -C OUTPUT $RULE" >/dev/null 2>&1; then
    log "H: 50% of the UDP datagrams to port $PORT_H dropped (DPI-style) on $BEST"
    start_core "$BEST"
    READY0="$(wait_ready 90 || true)"
    if [ -n "$READY0" ]; then
      RTT_H="$(rtt_median 5)"
      DOWN_H="$(download 5000000 60)"
      emit "{\"exp\":\"dpi_drop50\",\"edge\":\"$BEST\",\"profile\":\"$PROFILE\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT,\"rate_mbps\":$RATE_MBPS},\"ready_ms\":$READY0,\"rtt_ms\":${RTT_H:-null},\"single_bps\":$(echo "$DOWN_H" | awk '{printf "%.0f", $1}')}"
      notice "H DPI-style drop (50% of UDP to port $PORT_H) on $BEST: ready ${READY0} ms, HTTPS RTT ${RTT_H:-?} ms, single flow $(echo "$DOWN_H" | awk '{printf "%.1f Mbit/s", $1*8/1e6}')"
    else
      emit "{\"exp\":\"dpi_drop50\",\"edge\":\"$BEST\",\"profile\":\"$PROFILE\",\"netem\":{\"delay_ms\":$DELAY_MS,\"jitter_ms\":$JITTER_MS,\"loss_pct\":$LOSS_PCT,\"rate_mbps\":$RATE_MBPS},\"ready_ms\":null}"
      notice "H DPI-style drop on $BEST: the core never became ready in 90 s"
    fi
    adb pull "$DEV_DIR/core.log" "$OUT/core-dpi.log" >/dev/null 2>&1 || true
    adb shell "iptables -D OUTPUT $RULE" >/dev/null 2>&1 || true
    stop_core
  else
    notice "H DPI-style drop: iptables/statistic is not available on this emulator -> skipped (no figure)"
  fi
fi
clear_netem

# ---- Experiment I: bytes on the wire per byte of payload, per aethernoise profile. The phone's data counter sees
# the interface counters, not the payload: this is where the padding shows (the 1.18.10 device log: 3.2-4.1 wire
# bytes per byte the apps received with the chain primary and aethernoize "balanced").
iface_bytes() { # prints "rx tx" summed over the shaped interfaces, or fails if no valid counter pair was read
  adb shell "for i in $IFACES; do cat /sys/class/net/\$i/statistics/rx_bytes /sys/class/net/\$i/statistics/tx_bytes; done" |
    tr -d '\r' |
    awk '
      $1 ~ /^[0-9]+$/ {
        if (count % 2 == 0) rx += $1; else tx += $1
        count++
      }
      END {
        if (count == 0 || count % 2 != 0) exit 1
        printf "%.0f %.0f\n", rx, tx
      }'
}
I_TARGET=2000000
{
  echo "## I: wire bytes per payload byte"
  echo
  echo "A $I_TARGET-byte download through the core; the emulator's interface counters before and after (the tunnel only: the measurement channel runs on loopback). Wire = what the phone's counter sees; payload = what an app received."
  echo
  echo "| Protocol | aethernoise | payload (B) | wire rx (B) | wire tx (B) | rx / payload | tx / payload | download (s) |"
  echo "|---|---|---|---|---|---|---|---|"
} > "$OUT/overhead.md"
I_NOTES=""
for spec in "wg off" "wg light" "wg balanced" "wg gfw" "wg aggressive" "gool balanced"; do
  proto="${spec%% *}"; nz="${spec##* }"
  log "I: $proto noize=$nz"
  if [ "$proto" = "gool" ]; then EXTRA_ENV="AETHER_NOIZE=$nz AETHER_PROTOCOL=$proto" start_core ""; else EXTRA_ENV="AETHER_NOIZE=$nz AETHER_PROTOCOL=$proto" start_core "$BEST"; fi
  if wait_ready 60 >/dev/null 2>&1; then
    curl -s -m 30 --socks5-hostname "$SOCKS" -o /dev/null "$TRACE" 2>/dev/null
    B0="$(iface_bytes 2>/dev/null || true)"
    D="$(download $I_TARGET 180)"
    sleep 1
    B1="$(iface_bytes 2>/dev/null || true)"
    SECS="$(echo "$D" | awk '{printf "%.1f", $2}')"
    GOT="$(echo "$D" | awk '{printf "%.0f", $3}')"
    if [ -z "$GOT" ] || [ "$GOT" -le 0 ] 2>/dev/null; then
      echo "| $proto | $nz | 0 | - | - | - | - | $SECS |" >> "$OUT/overhead.md"
      log "I: $proto/$nz returned no payload; wire counters and overhead ratio not reported"
      adb pull "$DEV_DIR/core.log" "$OUT/core-overhead-$proto-$nz.log" >/dev/null 2>&1 || true
      stop_core
      continue
    fi
    if ! [[ "$B0" =~ ^[0-9]+[[:space:]]+[0-9]+$ ]] || ! [[ "$B1" =~ ^[0-9]+[[:space:]]+[0-9]+$ ]]; then
      echo "| $proto | $nz | $GOT | - | - | - | - | $SECS |" >> "$OUT/overhead.md"
      log "I: $proto/$nz could not read interface counters; overhead ratio not computed"
      adb pull "$DEV_DIR/core.log" "$OUT/core-overhead-$proto-$nz.log" >/dev/null 2>&1 || true
      stop_core
      continue
    fi
    read -r RX0 TX0 <<< "$B0"
    read -r RX1 TX1 <<< "$B1"
    RX=$((RX1 - RX0)); TX=$((TX1 - TX0))
    if [ "$RX" -le 0 ] || [ "$TX" -le 0 ]; then
      echo "| $proto | $nz | $GOT | - | - | - | - | $SECS |" >> "$OUT/overhead.md"
      log "I: $proto/$nz got a non-positive wire-counter delta (rx=$RX tx=$TX); overhead ratio not computed"
      adb pull "$DEV_DIR/core.log" "$OUT/core-overhead-$proto-$nz.log" >/dev/null 2>&1 || true
      stop_core
      continue
    fi
    I_PAYLOAD="$GOT"
    LINE="$(echo "$I_PAYLOAD $RX $TX $SECS" | awk '{printf "| %s | %s | %s | %s | %s | %.2f | %.2f | %s |", "'"$proto"'", "'"$nz"'", $1, $2, $3, $2 / $1, $3 / $1, $4}')"
    echo "$LINE" >> "$OUT/overhead.md"
    I_NOTES="$I_NOTES; $proto/$nz rx $(echo "$I_PAYLOAD $RX" | awk '{printf "%.2f", $2 / $1}')x tx $(echo "$I_PAYLOAD $TX" | awk '{printf "%.2f", $2 / $1}')x"
    log "I: $proto/$nz -> $LINE"
  else
    echo "| $proto | $nz | - | - | - | never ready | - | - |" >> "$OUT/overhead.md"
    log "I: $proto/$nz never became ready"
  fi
  adb pull "$DEV_DIR/core.log" "$OUT/core-overhead-$proto-$nz.log" >/dev/null 2>&1 || true
  stop_core
done
EXTRA_ENV=""
cat "$OUT/overhead.md" >> "${GITHUB_STEP_SUMMARY:-/tmp/bench-summary.md}"
notice "I wire bytes per payload byte (2 MB download):${I_NOTES}"

# ---- Summary.
{
  echo "## AetherST link benchmark (Android emulator, x86_64 core)"
  echo
  if [ "$DELAY_MS" -gt 0 ] && [ "$NETEM_OK" = 1 ]; then
    echo "Core: the APK's own x86_64 binary. Path: GitHub runner → Cloudflare WARP edge, netem delay **${DELAY_MS} ms ± ${JITTER_MS} ms, loss ${LOSS_PCT}%** on [${SHAPED_IFACES# }] inside the emulator (the tunnel only; the measurement channel is not shaped). Control: the device's ping to 1.1.1.1 averaged **${CP:-?} ms**."
  elif [ "$DELAY_MS" -gt 0 ]; then
    echo "Core: the APK's own x86_64 binary. **netem was requested (${DELAY_MS} ms, ${LOSS_PCT}% loss) but is not available on the emulator kernel — every row below is UNSHAPED (the runner's clean path).**"
  else
    echo "Core: the APK's own x86_64 binary. No shaping requested: the runner's clean path to the Cloudflare edge."
  fi
  echo "Profile **$BENCH_PROFILE** (delay ${DELAY_MS} ms ± ${JITTER_MS} ms, loss ${LOSS_PCT}%, rate cap ${RATE_MBPS:-0} Mbit/s). This is **not** the Iranian network: there is no DPI and no carrier throttling here, only the shaping above — compare rows with each other, not with a phone in Iran."
  echo
  echo "| Experiment | Edge | Profile | netem | ready (ms) | HTTPS RTT (ms) | single flow (Mbit/s) | 4 flows (Mbit/s) |"
  echo "|---|---|---|---|---|---|---|---|"
  while IFS= read -r line; do
    echo "$line" | python3 -c '
import json,sys
r=json.loads(sys.stdin.read()); n=r["netem"]
def m(v,s=1e6):
    return "-" if v is None else ("%.2f" % (v*8/s))
print("| %s | %s | %s | %s/%s/%s | %s | %s | %s | %s |" % (r["exp"], r.get("edge","-"), r.get("profile","-"), n["delay_ms"], n["jitter_ms"], n["loss_pct"],
      r.get("ready_ms","-"), r.get("rtt_ms","-"), m(r.get("single_bps")), m(r.get("parallel4_bps"))))'
  done < "$OUT/results.jsonl"
} > "$OUT/summary.md"
cat "$OUT/summary.md"
cat "$OUT/summary.md" >> "${GITHUB_STEP_SUMMARY:-/tmp/bench-summary.md}"
notice "Table (ready = process start to first successful HTTPS request; RTT = full HTTPS request; netem delay/jitter/loss):
$(grep '^|' "$OUT/summary.md" | grep -v '^|---')"
log "results in $OUT"
