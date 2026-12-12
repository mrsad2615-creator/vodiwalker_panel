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
- Do not run a healthy-path sweep while user traffic, another measurement, or thermal pressure makes the result misleading or costly.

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

- Respect metered/unmetered probe budgets, user-traffic contention, battery, and thermal state.
- Never add destination probing silently. Future target-reachability checks must be opt-in, limited to user-provided domains, and report DNS/TLS/HTTP outcomes separately.
- Keep diagnostics local and privacy-safe: no proxy credentials, tokens, request contents, or full credential-bearing URLs. Record only the minimum route identifier and aggregate measurement needed to explain a decision.

## Delivery plan and gates

### Phase 1 — policy correctness (current work)

- Connect the RTT trend signal to the live scout with freshness and cooldown rules.
- Separate search authorization from route-switch authorization.
- Restrict reconnect events to the default network and active sessions.
- Run the chain RTT hint concurrently with Psiphon startup.
- Use measurement confidence for Strong-mode early stopping and candidate ranking.

**Gate:** targeted unit tests, Android debug build, lint/quality checks, and emulator install/smoke test all pass. The current workspace cannot run Gradle locally until a JDK is available; a prior CI pass does not validate this working tree.

### Phase 2 — observability and diagnosis

- Emit structured, local summaries for startup duration, handshake/data-plane milestones, RTT sample count and distribution, throughput/failures, network handoffs, selected route, and reason for each search/switch.
- Add a privacy review and ensure logs distinguish probe-endpoint failure from tunnel failure.
- Use real device logs to identify whether the dominant cause is route quality, endpoint reachability, DNS, network handoff, or lifecycle/port contention.

**Gate:** every recovery decision can be reconstructed from logs without recording user traffic or secrets.

### Phase 3 — destination-aware validation

- If users report specific inaccessible sites, add an optional, bounded reachability profile for explicitly configured targets. Keep it separate from generic speed ranking so one blocked destination does not falsely label the whole tunnel dead.
- Validate expected exit country only when the user selected one; do not infer or silently change egress policy.

**Gate:** target probes are opt-in, privacy-reviewed, bounded, and tested for both success and false-negative behavior.

### Phase 4 — controlled rollout

- Compare Turbo and Strong on Wi-Fi, cellular, metered links, Wi-Fi-to-cellular handoff, and configured Psiphon chains.
- Track startup time, sustained throughput, reconnect count, false switches, failed candidate promotions, probe bytes, and battery/thermal impact.
- Roll out only after the build and device matrix pass; keep a rollback path for policy constants and strategy behavior.

## Current status

Phase 1 changes are in the working tree, including confidence-aware Strong selection. The root cause of the reported quality problems remains unconfirmed. Tests and build have not completed because this environment has no `java` executable/JDK; do not treat the changes as device-validated until CI and real-device checks pass.
