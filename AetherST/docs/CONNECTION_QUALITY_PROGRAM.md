# AetherST connection-quality program

## Outcome

Optimize for **time to a usable tunnel, sustained speed, stability, and the user's configured egress/privacy path**—not for a single speed-test score. A route is never called universally “best”: quality depends on the device, carrier, location, congestion, destination, and time.

The operating preference for this work is speed-forward but balanced: connect promptly, compare alternatives in the background where possible, and never replace a live route on an RTT spike alone.

## Quality dimensions and failure taxonomy

Keep these failure classes separate so recovery policy treats the cause rather than the symptom:

1. **Startup/reachability:** core process, handshake, listener, and first useful data-plane response.
2. **Live path quality:** repeated RTT, RTT trend, throughput under load, request failures, and confidence in each measurement.
3. **Route change:** default physical-network loss/handoff versus loss of an unrelated secondary network.
4. **Egress/reachability:** DNS, TLS, HTTP, exit country, and user-selected destination reachability. A Cloudflare probe is a path sample, not proof that arbitrary sites are reachable.
5. **Lifecycle/resource failures:** stale listeners, process ownership, thermal throttling, metered data, and recovery races.

A log line or one failed request is evidence to classify—not proof of root cause.

## Connection strategy policy

| Strategy | Startup behavior | Quality behavior | Resource posture |
| --- | --- | --- | --- |
| Normal | Start the configured route immediately | Recover on established failure signals; no proactive route sweep | Lowest extra traffic |
| Turbo | Start immediately on a remembered compatible route, or the configured route | Run a light, traffic-aware comparison after the tunnel is usable; only a measured winner may replace it | Bounded background work; yields to user traffic and thermal constraints |
| Strong | Compare routes before connecting, with a hard budget and a normal-connect fallback | Prefer confidence-adjusted measured quality; retain a live measured stand-in where available | Higher startup latency and probe use, explicitly bounded |

The strategy must not silently change the configured chain provider, proxy path, privacy mode, or desired egress.

## Decision rules

### Observation and search

- Treat a silent path, sustained absolute slowness, sustained low real-user throughput, and a rising RTT trend as distinct signals.
- The RTT trend requires at least five fresh, consecutive idle-path samples, a material baseline-relative increase, a positive slope, and a cooldown since the last comparison wave. Clear history across traffic gaps, failures, route changes, and completed comparisons.
- A trend signal authorizes a light comparison only. It does not mark the tunnel down, activate Psiphon fallback, or directly switch routes.
- Yield healthy-path sweeps to user traffic and other measurements. When Android reports power-save mode or at least moderate thermal pressure, serialize live probes instead of running them concurrently.

### Candidate scoring and switching

- Require a candidate to complete the data-plane measurement; handshake-only and stale measurements are not switch evidence.
- Discount sparse samples, retain per-route reliability, and evaluate latency, throughput, and failures together.
- Keep the active route unless a candidate clears the configured confidence, quality, and hysteresis margins. A candidate failing the data-plane test is never promoted.
- End a Strong pre-search early only when the candidate has repeatable samples, interactive-range latency, usable throughput, and the existing score threshold. Otherwise continue within the hard budget.
- Preserve the measured runner-up as a stand-in when safe. Do not sacrifice a live tunnel for an unverified improvement.

### Network lifecycle and chain

- Only the default-network callback may initiate default-path reconnect handling; policy also requires a live session, smart reconnect enabled, and no user stop in progress.
- Keep network handoff, process restart, TUN teardown, and user stop idempotent and separately logged.
- Start Psiphon without waiting for a serial RTT probe. A fresh slow-link hint may extend only the bounded readiness wait; missing or normal RTT never delays initial startup.

### Data, privacy, and resource budgets

- Respect metered/unmetered probe budgets, user-traffic contention, battery, and thermal state. For each live comparison wave, Android power-save mode or at least moderate thermal status caps probe concurrency at one core; recovery still runs, with the candidate order, per-probe measurement size, and switch rules unchanged. Serializing can lengthen a wave, and is not evidence of lower total data use, energy, or faster recovery; validate those outcomes on devices before making such claims.
- Never add destination probing silently. Future target-reachability checks must be opt-in, limited to user-provided domains, and report DNS/TLS/HTTP outcomes separately.
- Keep diagnostics local and privacy-safe: no proxy credentials, tokens, request contents, or full credential-bearing URLs. Record only the minimum route identifier and aggregate measurement needed to explain a decision.

## Delivery plan and gates

### Phase 1 — policy correctness (implemented)

- Connect the RTT trend signal to the live scout with freshness and cooldown rules.
- Separate search authorization from route-switch authorization.
- Restrict reconnect events to the default network and active sessions.
- Run the chain RTT hint concurrently with Psiphon startup.
- Use measurement confidence for Strong-mode early stopping and candidate ranking.

**Gate:** unit/Robolectric tests, Android debug build, lint, screenshots, and quality scoring passed in GitHub Actions for commit `5902cc0`. The emulator-install job was skipped, so this is not device validation.

### Phase 2 — observability and diagnosis (in progress)

- Emit structured, local summaries for startup duration, RTT distribution, candidate throughput/failures, selected route family, and the reason/outcome of each search and switch.
- Continue with default-network handoff and reconnect-policy events; distinguish probe-process failure from data-plane failure.
- Add a privacy review and use real device logs to identify whether the dominant cause is route quality, endpoint reachability, DNS, network handoff, or lifecycle/port contention.

The first implementation writes `[Quality] event=...` entries through the existing on-device log repository. It covers connect begin/ready/failure, pre-connect search summaries, live comparison triggers, candidate decisions, route-switch results, and handoff type. It reports only protocol/transport/path family plus aggregate counts and percentiles—no edge addresses, proxy URLs, destinations, credentials, request bodies, network calls, or remote telemetry.

**Gate:** every recovery decision can be reconstructed from logs without recording user traffic or secrets; verify on a real device before using the logs to declare a root cause.

### Phase 3 — destination-aware validation

- If users report specific inaccessible sites, add an optional, bounded reachability profile for explicitly configured targets. Keep it separate from generic speed ranking so one blocked destination does not falsely label the whole tunnel dead.
- Validate expected exit country only when the user selected one; do not infer or silently change egress policy.

**Gate:** target probes are opt-in, privacy-reviewed, bounded, and tested for both success and false-negative behavior.

### Phase 4 — controlled rollout

- Compare Turbo and Strong on Wi-Fi, cellular, metered links, Wi-Fi-to-cellular handoff, and configured Psiphon chains.
- Track startup time, sustained throughput, reconnect count, false switches, failed candidate promotions, probe bytes, and battery/thermal impact.
- Roll out only after the build and device matrix pass; keep a rollback path for policy constants and strategy behavior.

## Current status

Phase 1 policy changes passed the CI build and test gate on commit `5902cc0`; the emulator install job was skipped. The first Phase 2 structured-diagnostics slice is implemented on the current branch; default-network transition diagnostics and real-device validation remain. This sandbox has no local JDK, so builds and tests use GitHub Actions. The root cause remains unconfirmed; target domains and expected egress country were not provided, so no destination probes or egress assumptions have been added.
