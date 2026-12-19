# VodiWalker relay performance and stability policy

## Objective

Optimize end-to-end useful throughput and connection survival without trading away correctness, user quota enforcement, or predictable memory use. There is no universally fastest buffer or worker count: the result depends on host kernel, RAM, CPU, TLS termination, RTT, packet loss, carrier NAT, and the number of concurrent streams. Tune only from measurements on the deployed host and representative clients.

## Server data path

- Parse the raw VLESS/TCP header with bounded `readexactly` steps. TCP packet boundaries are not protocol boundaries; a fragmented header must not be mistaken for an invalid client. Any application payload that arrived with the header remains in the stream reader for the relay pumps.
- Preserve TCP half-close. EOF in the upload direction sends FIN upstream but does not cancel a target's final response. Quota denial or a transport error still cancels the opposite direction. Raw TCP, WebSocket, and packet-up use pre-forward quota checks. XHTTP stream gates choose exact per-chunk checks when a byte cap exists at gate initialization; unlimited gates retain adaptive aggregate accounting. Changing a cap during an already-running XHTTP stream is not an immediate exact boundary—reconnect that stream to apply the new cap precisely.
- Bound XHTTP downlink buffering to about **2 MiB per session** (`16 × 128 KiB` maximum queue items). A slow consumer applies backpressure; a temporarily disconnected GET can reconnect for 30 seconds, after which the reaper closes an abandoned stream. Only one GET consumer may drain a session at a time.
- Keep the XHTTP upload high-water adaptive but bounded (256 KiB start, 64 KiB–2 MiB range). Let the host kernel auto-tune TCP send/receive buffers by default; explicit socket buffer overrides are opt-in and capped. Enable TCP keepalive on relay stream sockets to discover dead peers and keep dormant paths observable.
- Stop the XHTTP reaper and owned TCP streams during application shutdown, flush usage, then persist state.
- Keep one Uvicorn worker while links, quotas, sessions, and locks are process-local. More workers would create divergent state and quota views; scale out only after moving this state to shared storage.

## Android probe client

`LinkProbe` keeps at most 48 OkHttp clients, keyed by local core port and timeout. The cache is access-ordered and evicts one least-recently-used client at a time; it no longer destroys every warm TLS/connection pool when the limit is reached. Port replacement still explicitly forgets that port's clients.

## Operator controls

`env.example` lists the bounded relay controls. `TCP_LISTEN_PORT` is the local raw-TCP listener; any public TCP mapping must be configured by the operator to point at it. This change does not alter provider routing or open ports. `RELAY_SOCKET_BUFFER_BYTES=0` is deliberate: it preserves kernel TCP auto-tuning. Set a nonzero value only after a repeatable benchmark on the exact deployment image/kernel, and compare both throughput and memory at the expected concurrent-stream count. Keep `workers=1` until shared state is implemented.

## Verification and rollout

The Python relay workflow compiles/imports the production modules and runs loopback protocol/lifecycle tests. The Android workflow continues to validate the client build, route-selection tests, Robolectric suite, and screenshots. Neither CI workflow proves carrier reachability or absolute user throughput.

For a production rollout, compare old and new revisions on the same server and client matrix: idle and loaded RTT, single-stream and multi-stream sustained throughput, startup-to-first-byte, interrupted upload with final response, slow-reader memory, disconnect cleanup, quota boundary, and Wi-Fi/cellular handoff. Capture aggregate counters only; never log credentials, request contents, or user traffic. Existing relay paths log connection metadata (including client IPs and some destination host:port values), so treat those logs as sensitive and verify access and retention before rollout. Roll back if throughput regresses materially or memory per active stream rises beyond the host budget.
