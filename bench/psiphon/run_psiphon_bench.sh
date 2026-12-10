#!/usr/bin/env bash
# Psiphon layer benchmark (run by .github/workflows/aetherst-psiphon-bench.yml on a GitHub-hosted runner).
#
# What is measured, and how:
#   * The real Psiphon core the app ships (psiphontunnel-2.0.41.aar = Psiphon-Labs/psiphon-tunnel-core v2.0.41),
#     built from that tag as the ConsoleClient and started with the app's own config (PsiphonController
#     .buildPsiphonConfig, copied in make_config.py and checked against the Kotlin source) and the APK's own
#     server_entries.txt.
#   * Psiphon dials through a local HTTP CONNECT proxy (connect_proxy.py), exactly as it dials through the
#     Author core's HTTP proxy in the app's two-layer chain (UpstreamProxyURL). Proxy and core live in a network
#     namespace whose veth link is shaped with netem: half the profile's round trip each way, its jitter and
#     loss, and its download rate cap. The measurements themselves go to Psiphon's SOCKS port on loopback.
#   * Per variant: time to the first tunnel (notice "Tunnels" >= 1) and to the first HTTPS request that works
#     through the tunnel; HTTPS round trip; exit IP and country over six connections (does the exit change?);
#     one-flow and four-flow download speed; which tunnel protocols Psiphon chose; how many server dials it
#     made; whether a fresh remote server list was fetched.
#
# What this is NOT: the Iranian network. The runner sits in a US data centre, so Psiphon picks servers for a US
# client; there is no DPI and no throttling here, only the netem link. Structural facts (does the config load,
# does the remote list get fetched, does a tunnel pool change the exit IP, what does a pool cost and gain under
# the same shaping) transfer; absolute speeds do not.
#
# Output: bench/results/psiphon-<utc>/results.jsonl, one directory per variant (config, notices, proxy log),
# summary.md — and the table as a check-run notice (the only channel readable without log access).
set -u
cd "$(dirname "$0")/../.."
TRACE_FILE="${BENCH_TRACE_FILE:-/tmp/psiphon-bench-trace.log}"
: > "$TRACE_FILE"
exec 3>&1
exec >> "$TRACE_FILE" 2>&1
NOTES=""
notice() { NOTES="$NOTES
$*"; echo "[psiphon-bench] $*"; }
enc() { sed 's/%/%25/g; s/\r/%0D/g' | awk '{ printf "%s%%0A", $0 }'; }
emit_notices() { # [status]
  echo "[psiphon-bench] script ended (exit ${1:-$?})"
  [ -n "$NOTES" ] && echo "::notice title=Psiphon bench results::$(printf '%s' "$NOTES" | enc)" >&3
  echo "::notice title=Psiphon bench trace (last lines)::$(tail -n "${TRACE_TAIL:-40}" "$TRACE_FILE" | cut -c1-220 | enc)" >&3
}
trap 'emit_notices $?' EXIT
log() { echo "[psiphon-bench] $*"; }

PSIPHON_BIN="${PSIPHON_BIN:?set PSIPHON_BIN to the built psiphon-tunnel-core ConsoleClient}"
[ -x "$PSIPHON_BIN" ] || { echo "::error title=Psiphon bench::PSIPHON_BIN is not executable: $PSIPHON_BIN"; exit 2; }
SERVER_LIST="${SERVER_LIST:-$PWD/AetherST/app/src/main/assets/server_entries.txt}"
NS_EXEC="$PWD/bench/psiphon/ns_exec.sh"   # absolute: the core is started from its variant directory
MIRROR="AetherST/app/src/main/java/io/github/immaghzbad/aetherst/core/PsiphonController.kt"
BENCH_PROFILE="${BENCH_PROFILE:-iran_mobile}"
case "$BENCH_PROFILE" in
  iran_mobile) DEF_DELAY=90;  DEF_JITTER=40; DEF_LOSS=3; DEF_RATE=20 ;;
  iran_fixed)  DEF_DELAY=55;  DEF_JITTER=10; DEF_LOSS=1; DEF_RATE=40 ;;
  clean)       DEF_DELAY=60;  DEF_JITTER=10; DEF_LOSS=0; DEF_RATE=50 ;;   # nothing lost: the ceiling, not Iran
  lab)         DEF_DELAY=200; DEF_JITTER=20; DEF_LOSS=1; DEF_RATE=0 ;;
  *) echo "::error title=Psiphon bench::unknown BENCH_PROFILE '$BENCH_PROFILE'"; exit 2 ;;
esac
RTT_MS="${DELAY_MS:-$DEF_DELAY}"
JITTER_MS="${JITTER_MS:-$DEF_JITTER}"
LOSS_PCT="${LOSS_PCT:-$DEF_LOSS}"
RATE_MBPS="${RATE_MBPS:-$DEF_RATE}"
CONNECT_BUDGET="${CONNECT_BUDGET:-150}"
VARIANTS="${VARIANTS:-app app_pool3 app_empty app_no_list_empty}"
NETNS="${NETNS:-1}"
SOCKS_PORT=1080
PROXY_PORT=3128
OUT="$PWD/bench/results/psiphon-$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$OUT" || { echo "::error title=Psiphon bench::cannot create $OUT"; exit 2; }
TRACE_URL="https://www.cloudflare.com/cdn-cgi/trace"
DOWN_URL="https://speed.cloudflare.com/__down?bytes="

# ---- the shaped link ---------------------------------------------------------------------------
# A network namespace with a veth pair to the runner: the core and the proxy run inside it. netem with half
# the round trip on each end (the profile's figure is a round trip), jitter, loss on both ends, the rate cap on
# the way into the namespace. Fallback: no namespace, netem on the runner's default interface (egress only).
NS=psn
NETNS_USED=0
IFACE="$(ip route show default 2>/dev/null | awk '{for(i=1;i<=NF;i++) if($i=="dev") print $(i+1); exit}')"
IFACE="${IFACE:-eth0}"
ONEWAY_MS=$(( RTT_MS / 2 ))
ns_create() {
  ip netns add "$NS" 2>>"$TRACE_FILE" || return 1
  ip link add veth0 type veth peer name veth1 2>>"$TRACE_FILE" || return 1
  ip link set veth1 netns "$NS" 2>>"$TRACE_FILE" || return 1
  ip addr add 10.99.0.1/24 dev veth0 2>>"$TRACE_FILE" || return 1
  ip link set veth0 up 2>>"$TRACE_FILE" || return 1
  ip netns exec "$NS" ip addr add 10.99.0.2/24 dev veth1 2>>"$TRACE_FILE" || return 1
  ip netns exec "$NS" ip link set veth1 up 2>>"$TRACE_FILE" || return 1
  ip netns exec "$NS" ip link set lo up 2>>"$TRACE_FILE" || return 1
  ip netns exec "$NS" ip route add default via 10.99.0.1 2>>"$TRACE_FILE" || return 1
  echo 1 > /proc/sys/net/ipv4/ip_forward 2>>"$TRACE_FILE" || return 1
  iptables -t nat -A POSTROUTING -s 10.99.0.0/24 -o "$IFACE" -j MASQUERADE 2>>"$TRACE_FILE" || return 1
  # The runner image runs Docker, whose FORWARD policy is DROP: let the namespace's packets through.
  iptables -I FORWARD 1 -s 10.99.0.0/24 -j ACCEPT 2>>"$TRACE_FILE"
  iptables -I FORWARD 1 -d 10.99.0.0/24 -j ACCEPT 2>>"$TRACE_FILE"
  mkdir -p "/etc/netns/$NS" && printf 'nameserver 1.1.1.1\nnameserver 8.8.8.8\n' > "/etc/netns/$NS/resolv.conf" || return 1
  local rate=""
  [ "$RATE_MBPS" -gt 0 ] 2>/dev/null && rate=" rate ${RATE_MBPS}mbit"
  # Offloads off, or netem's rate counts segments, not packets (run 48312397665: 851 Mbit/s through a 20 Mbit/s cap).
  command -v ethtool >/dev/null 2>&1 && ethtool -K veth0 tso off gso off gro off 2>>"$TRACE_FILE"
  tc qdisc add dev veth0 root netem delay ${ONEWAY_MS}ms ${JITTER_MS}ms loss ${LOSS_PCT}%$rate 2>>"$TRACE_FILE" || return 1
  ip netns exec "$NS" tc qdisc add dev veth1 root netem delay ${ONEWAY_MS}ms ${JITTER_MS}ms loss ${LOSS_PCT}% 2>>"$TRACE_FILE" || return 1
  return 0
}
setup_link() {
  NETNS_USED=0
  if [ "$NETNS" = 1 ] && ns_create; then
    NETNS_USED=1
  export BENCH_NS="$NS"
  else
    [ "$NETNS" = 1 ] && notice "network namespace setup failed -> netem on $IFACE (egress only), no rate cap"
    ip netns del "$NS" 2>/dev/null; ip link del veth0 2>/dev/null
    tc qdisc add dev "$IFACE" root netem delay ${RTT_MS}ms ${JITTER_MS}ms loss ${LOSS_PCT}% 2>>"$TRACE_FILE" || {
      echo "::error title=Psiphon bench::netem could not be applied to $IFACE"; exit 2; }
  fi
  { echo "netns=$NETNS_USED rtt=${RTT_MS}ms (one-way ${ONEWAY_MS}ms x2) jitter=${JITTER_MS}ms loss=${LOSS_PCT}% rate=${RATE_MBPS:-0}mbit";
    if [ "$NETNS_USED" = 1 ]; then tc qdisc show dev veth0; ip netns exec "$NS" tc qdisc show dev veth1; else tc qdisc show dev "$IFACE"; fi; } > "$OUT/tc.txt"
}
teardown_link() {
  if [ "$NETNS_USED" = 1 ]; then
    iptables -t nat -D POSTROUTING -s 10.99.0.0/24 -o "$IFACE" -j MASQUERADE 2>/dev/null
    iptables -D FORWARD -s 10.99.0.0/24 -j ACCEPT 2>/dev/null; iptables -D FORWARD -d 10.99.0.0/24 -j ACCEPT 2>/dev/null
    ip netns del "$NS" 2>/dev/null; ip link del veth0 2>/dev/null
  else
    tc qdisc del dev "$IFACE" root 2>/dev/null
  fi
}
trap 'st=$?; teardown_link; emit_notices "$st"' EXIT
ns() { if [ "$NETNS_USED" = 1 ]; then ip netns exec "$NS" "$@"; else "$@"; fi; }
# curl through Psiphon's SOCKS (remote DNS, like the app's LinkProbe); prints "code time speed".
socks_curl() { # url max_time
  ns curl --socks5-hostname "127.0.0.1:$SOCKS_PORT" -s -m "${2:-60}" -o "${3:-/dev/null}" \
     -w '%{http_code} %{time_total} %{speed_download} %{size_download}\n' "$1" 2>>"$TRACE_FILE"
}
now() { date +%s.%N; }
elapsed() { python3 -c "import sys; print('%.2f' % (float(sys.argv[1]) - float(sys.argv[2])))" "$(now)" "$1"; }
mbps() { awk '{ printf "%.2f", $3 * 8 / 1e6 }' <<<"$1"; }  # "code time speed size" -> Mbit/s
# Mbit/s, but "-" when the transfer was cut (fewer bytes than asked for: a timeout is not a speed)
full_mbps() { awk -v want="$2" '{ if ($4 < want * 0.9) printf "-"; else printf "%.2f", $3 * 8 / 1e6 }' <<<"$1"; }

# Control: the shaped link must be on the path — the median TCP connect time to 1.1.1.1:80 over it (ms), and
# the ping figure when ping works in the namespace.
control_rtt() {
  local i vals="" tcp ping
  for i in 1 2 3 4 5; do
    vals="$vals $(ns curl -s -m 10 -o /dev/null -w '%{time_connect}' http://1.1.1.1/ 2>>"$TRACE_FILE")"
  done
  tcp="$(printf '%s\n' $vals | sort -n | sed -n 3p | awk '{ printf "%.0f", $1 * 1000 }')"
  ping="$(ns ping -c 5 -i 0.3 -W 5 1.1.1.1 2>>"$TRACE_FILE" | awk -F'/' '/^rtt/ { printf "%.0f", $5; exit }')"
  echo "tcp-connect ${tcp:-?} ms, ping ${ping:-?} ms"
}

# ---- one variant --------------------------------------------------------------------------------
RUN_SEQ=0
run_variant() { # name [make_config args...]
  local name="$1"; shift
  RUN_SEQ=$((RUN_SEQ + 1))
  local dir="$OUT/$name-$RUN_SEQ"   # unique: a variant may run twice and the notices file must start empty
  local t0 pid ppid ready_s="" tunnel_s="" rtt="" exits="" ips="" countries="" one="" four="" line
  mkdir -p "$dir/data"
  python3 bench/psiphon/make_config.py --out "$dir/config.json" --data-root "$(cd "$dir/data" && pwd)" \
    --socks-port "$SOCKS_PORT" --upstream "http://127.0.0.1:$PROXY_PORT" --mirror "$MIRROR" --diagnostics "$@" > "$dir/make_config.log" 2>&1 || {
      notice "$name: config not built: $(tail -n 2 "$dir/make_config.log" | tr '\n' ' ')"; return; }
  # The subshell execs into the command, so $! is the process itself (a killed subshell would orphan it).
  local server_list="$SERVER_LIST"
  case "$name" in *_empty) server_list=/dev/null ;; esac
  ( exec bench/psiphon/ns_exec.sh python3 bench/psiphon/connect_proxy.py "127.0.0.1:$PROXY_PORT" ) 2> "$dir/proxy.log" &
  ppid=$!
  sleep 0.7
  t0="$(now)"
  ( cd "$dir" && exec "$NS_EXEC" env GOMAXPROCS=2 "$PSIPHON_BIN" -config "$dir/config.json" -dataRootDirectory "$dir/data" \
      -serverList "$server_list" -notices "$dir/notices.jsonl" ) > "$dir/console.log" 2>&1 &
  pid=$!
  log "$name: started (pid $pid), waiting up to ${CONNECT_BUDGET}s for a working tunnel"
  local waited=0
  while [ "$waited" -lt "$CONNECT_BUDGET" ]; do
    if ! kill -0 "$pid" 2>/dev/null; then
      core_died_s="$(elapsed "$t0")"
      log "$name: the core exited early after ${core_died_s}s (exit status $(wait "$pid" 2>/dev/null; echo $?)): $(tail -n 5 "$dir/console.log" 2>/dev/null | tr '\n' ' ')"
      break
    fi
    if [ -z "$tunnel_s" ] && grep '"noticeType":"Tunnels"' "$dir/notices.jsonl" 2>/dev/null | grep -q '"count":[1-9]'; then tunnel_s="$(elapsed "$t0")"; log "$name: first tunnel notice: $(grep '"noticeType":"Tunnels"' "$dir/notices.jsonl" | tail -n 1 | cut -c1-160)"; fi
    line="$(socks_curl "$TRACE_URL" 8 "$dir/trace_probe.txt")"
    if [ "${line%% *}" = "200" ]; then ready_s="$(elapsed "$t0")"; break; fi
    sleep 1; waited=$((waited + 1))
  done
  if [ -z "$ready_s" ]; then
    [ -n "${core_died_s:-}" ] && notice "$name: the core exited after ${core_died_s}s (no tunnel): $(tail -n 3 "$dir/notices.jsonl" 2>/dev/null | cut -c1-200 | tr '\n' ' ') | proxy: $(tail -n 3 "$dir/proxy.log" 2>/dev/null | cut -c1-120 | tr '\n' ' ')"
    notice "$name: NO TUNNEL within ${CONNECT_BUDGET}s — $(summarise_notices "$dir/notices.jsonl" | tr '\n' ' ') core: $(tail -n 3 "$dir/console.log" 2>/dev/null | cut -c1-160 | tr '\n' ' ')"
    kill "$pid" 2>/dev/null; wait "$pid" 2>/dev/null; kill "$ppid" 2>/dev/null; wait "$ppid" 2>/dev/null
    printf '{"variant":"%s","ready_s":null,"tunnel_s":%s}\n' "$name" "${tunnel_s:-null}" >> "$OUT/results.jsonl"
    return
  fi
  # Give Psiphon's handshake traffic a moment to clear the link, then measure.
  sleep 5
  local i; rtt=""
  for i in 1 2 3 4 5; do line="$(socks_curl "$TRACE_URL" 20 /dev/null)"; rtt="$rtt $(awk '{ printf "%.0f", $2 * 1000 }' <<<"$line")"; done
  sleep 45   # the remote server list fetcher runs after the tunnel is up: give it its window before counting
  rtt="$(printf '%s\n' $rtt | sort -n | sed -n 3p)"
  exits=""; ips=""; countries=""
  for i in 1 2 3 4 5 6; do
    line="$(socks_curl "$TRACE_URL" 20 "$dir/exit_$i.txt")"
    local ip loc; ip="$(awk -F= '/^ip=/{print $2}' "$dir/exit_$i.txt" 2>/dev/null | tr -d '\r')"; loc="$(awk -F= '/^loc=/{print $2}' "$dir/exit_$i.txt" 2>/dev/null | tr -d '\r')"
    exits="$exits ${ip:-?}/${loc:-?}"
  done
  ips="$(printf '%s\n' $exits | cut -d/ -f1 | sort -u | wc -l)"; countries="$(printf '%s\n' $exits | cut -d/ -f2 | sort -u | tr '\n' ',' | sed 's/,$//')"
  line="$(socks_curl "${DOWN_URL}6000000" 120 "$dir/down1.bin")"; one="$(full_mbps "$line" 6000000)"
  log "$name: 1-flow raw: $line"
  local pids=(); local f="$dir/down4"; rm -f "$f".*
  for i in 1 2 3 4; do socks_curl "${DOWN_URL}3000000" 120 "$f.$i" > "$f.speed.$i" & pids+=($!); done
  for i in "${pids[@]}"; do wait "$i"; done
  log "$name: 4-flow raw: $(cat "$f".speed.* | tr '\n' ';')"
  four="$(cat "$f".speed.* | awk '{ if ($4 < 2700000) cut++; s += $3 } END { if (cut) printf "-"; else printf "%.2f", s * 8 / 1e6 }')"
  kill "$pid" 2>/dev/null; wait "$pid" 2>/dev/null; kill "$ppid" 2>/dev/null; wait "$ppid" 2>/dev/null
  local summary; summary="$(summarise_notices "$dir/notices.jsonl")"
  local one_j="${one/-/null}" four_j="${four/-/null}"   # "-" (truncated transfers) is not JSON
  printf '{"variant":"%s","tunnel_s":%s,"ready_s":%s,"rtt_ms":%s,"exit_ips":%s,"exit_countries":"%s","single_mbps":%s,"four_mbps":%s,"dials_ok":%s,"dials_fail":%s,%s}\n' \
    "$name" "${tunnel_s:-null}" "${ready_s:-null}" "${rtt:-null}" "${ips:-null}" "${countries:-null}" "${one_j:-null}" "${four_j:-null}" \
    "$(grep -c ' ok ' "$dir/proxy.log")" "$(grep -c ' fail ' "$dir/proxy.log")" "$summary" >> "$OUT/results.jsonl"
  notice "$name: tunnel ${tunnel_s}s, ready ${ready_s}s, RTT ${rtt} ms, 1-flow ${one} Mbit/s, 4-flow ${four} Mbit/s, exits ${ips} IP(s) [${countries}], $(echo "$summary" | tr '\n' ' ')"
  notice "$name: server-list messages: $(python3 -c "
import json,sys
for line in open(sys.argv[1], errors='replace'):
    try: n=json.loads(line)
    except Exception: continue
    d=n.get('data') or {}
    if n.get('noticeType') in ('Info','Warning','Error') and 'server list' in str(d.get('message','')).lower(): print(str(d.get('message'))[:110])
" "$dir/notices.jsonl" 2>/dev/null | head -n 4 | tr '\n' '|')"
}

summarise_notices() { # notices.jsonl -> '"protocols":"A+B","tunnels_max":N,"remote_list":N,"regions":N'
  python3 - "$1" <<'EOF'
import json, sys, collections
types = collections.Counter(); protocols = collections.Counter(); regions = []; tunnels_max = 0; messages = []
try:
    open(sys.argv[1], encoding="utf-8").close()
except Exception:
    print('"notices":"none"'); sys.exit(0)
try:
    for line in open(sys.argv[1], encoding="utf-8", errors="replace"):
        line = line.strip()
        if not line.startswith("{"):
            continue
        try:
            n = json.loads(line)
        except Exception:
            continue
        t = n.get("noticeType"); types[t] += 1
        d = n.get("data") or {}
        if t in ("Info", "Warning", "Error") and isinstance(d, dict) and d.get("message"):
            messages.append(str(d["message"]))
        if t == "ConnectedServer" and isinstance(d, dict):
            protocols[d.get("protocol", "?")] += 1
        if t == "Tunnels" and isinstance(d, dict):
            tunnels_max = max(tunnels_max, int(d.get("count", 0) or 0))
        if t == "AvailableEgressRegions" and isinstance(d, dict):
            regions = d.get("regions") or []
    parts = ['"protocols":"%s"' % "+".join("%s:%d" % kv for kv in protocols.most_common()),
             '"tunnels_max":%d' % tunnels_max,
             '"remote_list":%d' % types.get("RemoteServerListResourceDownloaded", 0),
             '"regions":%d' % len(regions),
             '"errors":%d' % types.get("Error", 0),
             '"list_msgs":%d' % sum(1 for m in messages if "remote server list" in m.lower()),
             '"list_ok":%d' % sum(1 for m in messages if "remote server list" in m.lower() and ("stored" in m.lower() or "imported" in m.lower() or "fetched" in m.lower())),
             '"types":"%s"' % "+".join("%s:%d" % kv for kv in types.most_common(9))]
    print(",".join(parts))
except Exception as e:
    print('"notices_error":"%s"' % str(e)[:60])
EOF
}

# ---- go -----------------------------------------------------------------------------------------
log "psiphon core: $("$PSIPHON_BIN" -v 2>&1 | head -n 2 | tr '\n' ' ')"
log "server entries: $(wc -l < "$SERVER_LIST") lines of $(basename "$SERVER_LIST")"
setup_link
CTRL_RTT="$(control_rtt)"
notice "link check: $(ns curl -s -m 10 -o /dev/null -w 'http %{http_code} connect %{time_connect}s' http://1.1.1.1/ 2>&1 | tail -c 160) | default route: $(ip route show default | head -n 1) | FORWARD: $(iptables -S FORWARD 2>/dev/null | head -n 2 | tr '\n' ' ')"
notice "profile $BENCH_PROFILE: netem rtt ${RTT_MS}ms ± ${JITTER_MS}ms, ${LOSS_PCT}% loss, ${RATE_MBPS:-0} Mbit/s cap, netns=$NETNS_USED; control ping over the link: ${CTRL_RTT:-?} ms"
log "control ping: ${CTRL_RTT:-?} ms"
for v in $VARIANTS; do
  case "$v" in
    # The 1.18.6 config as the app builds it (bench/psiphon/make_config.py mirrors buildPsiphonConfig): the
    # remote server list, one tunnel.
    app)             run_variant app ;;
    # Three tunnels: what 1.18.5 shipped; faster on four parallel downloads under loss on this bench, but it
    # rotates the exit IP over a session (a 1.18.5 device session left through four IPs in three countries).
    app_pool3)       run_variant app_pool3 --set TunnelPoolSize=3 ;;
    # Proof of the remote server list. With NO embedded server entries (an APK whose servers are all dead or
    # blocked), the 1.18.6 config fetches the list and connects; the 1.18.4 config (no list) never can.
    # tunnel-core starts its list fetcher only when the config names the list, and fetches when it has no
    # candidate left or cannot establish in time.
    app_empty)       run_variant app_empty ;;
    app_no_list_empty) run_variant app_no_list_empty --no-list ;;   # the 1.18.4 config: expected to FAIL
    # Controlled comparison on one region: a pool spreads over whatever servers it finds, so unpinned pool and
    # single tunnel can land in different countries (ceiling run 48342075272: one US tunnel 16.8-23.9 Mbit/s,
    # three tunnels to DE/SG 8.5). Both pinned to the same region, the pool effect is seen alone.
    app_us)          run_variant app_us --set 'EgressRegion="US"' ;;
    app_pool3_us)    run_variant app_pool3_us --set TunnelPoolSize=3 --set 'EgressRegion="US"' ;;
    # Older names, kept so earlier commands still run.
    app_pool1 | app_list | app_list_empty | app_pool1_empty) run_variant "$v" ;;
    app_list_pool3)   run_variant "$v" --set TunnelPoolSize=3 ;;
    app_list_ssh)    run_variant app_list_ssh --set 'LimitTunnelProtocols=["SSH","OSSH","TLS-OSSH"]' ;;
    app_pool1_us)    run_variant app_pool1_us --set 'EgressRegion="US"' ;;
    *) notice "unknown variant $v" ;;
  esac
done
teardown_link
python3 - "$OUT" > "$OUT/summary.md" <<'EOF'
import json, sys
out = sys.argv[1]
print("| variant | tunnel (s) | ready (s) | RTT (ms) | 1 flow (Mbit/s) | 4 flows (Mbit/s) | exit IPs / countries | dials ok/fail | protocols | tunnels max | remote list |")
print("|---|---|---|---|---|---|---|---|---|---|---|")
def x(v):
    return "-" if v is None else v
for line in open(out + "/results.jsonl"):
    try:
        r = json.loads(line)
    except Exception as e:
        print("| BAD LINE: %s | %s |" % (line.strip()[:80], e)); continue
    r = {k: x(v) for k, v in r.items()}
    print("| %(variant)s | %(tunnel)s | %(ready)s | %(rtt)s | %(one)s | %(four)s | %(ips)s / %(countries)s | %(dials)s | %(protos)s | %(tmax)s | %(rl)s |" % {
        "variant": r["variant"], "tunnel": r.get("tunnel_s") or "-", "ready": r.get("ready_s") or "-",
        "rtt": r.get("rtt_ms") or "-", "one": r.get("single_mbps") or "-", "four": r.get("four_mbps") or "-",
        "ips": r.get("exit_ips") or "-", "countries": r.get("exit_countries") or "-",
        "dials": "%s/%s" % (r.get("dials_ok", "?"), r.get("dials_fail", "?")),
        "protos": r.get("protocols") or "-", "tmax": r.get("tunnels_max") or "-", "rl": r.get("remote_list", "-")})
EOF
cat "$OUT/summary.md"
cat "$OUT/summary.md" >> "${GITHUB_STEP_SUMMARY:-/tmp/psiphon-bench-summary.md}"
notice "Table (tunnel = first Psiphon tunnel; ready = first HTTPS request through it; exits over 6 connections):
$(grep '^|' "$OUT/summary.md" | grep -v '^|---')"
log "results in $OUT"
