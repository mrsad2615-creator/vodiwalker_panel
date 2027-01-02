# Smart connection: cleanest and least-congested route policy (proposal, draft)

Status: **design draft, not implemented, not built, not device-tested.** No code change in this document.
Scope: the Scout / Best Connection path only (pre-connect search, Strong and Turbo comparisons, route switching).

## 1. What the user asked for (our reading)

- Choose the route that is **cleanest**: least interference (DPI/SNI resets, targeted blocking, targeted throttling), low loss, stable.
- Choose the route that is **least congested** ("اشغال‌ترین" read as "busiest/most loaded"): low queueing delay under load (bufferbloat), not only a fast idle link.
- Use the strongest policy available, and explain each decision in logs.

## 2. Current behaviour (from code)

| Area | Current state | File |
| --- | --- | --- |
| Latency | Median of 3 small HTTPS requests on an **idle** link | `LinkProbe.kt` (`measure`) |
| Throughput | Steady-state download, log-scaled score, 6 s window | `LinkProbe.kt` (`DOWNLOAD_WINDOW_NS`, `score`) |
| Score | `0.65·throughput + 0.35·latency`, then ×(1 − 0.15 per failed request) | `LinkProbe.score` |
| Jitter / loss | Not measured. Only a failed-request count | — |
| Loaded latency (congestion) | Not measured | — |
| Independent check | All candidates measured against the same Cloudflare endpoints | `LinkProbe.kt` (`TRACE_URL`, `DOWN_URL`) |
| Memory | EMA with fixed 0.5 weight, 7-day TTL, cooldown after 3 failures | `LinkIntelligence.EdgeMemory` |
| Switch rule | Utility must beat current by margin 1.2 (healthy) or 1.05 (faded), plus cost; two independent downloads for a normal handoff | `LinkIntelligence.decide` |
| Candidate order | Greedy by `score × reliability`, round-robin across protocol families | `LinkIntelligence.Memory.rank` |
| Weak-link thresholds | RTT ≥ 1500 ms or < 500 kb/s counts as weak | `LinkJudgement` |

Gaps relative to the request:

1. **Congestion is invisible.** An idle-fast link with heavy queueing looks healthy. The 1500 ms weak-RTT threshold is far too lax to catch bufferbloat.
2. **Cleanliness is invisible.** A route that is reset or throttled only toward one destination looks the same as a route that is clean, as long as the single probe target answers.
3. **Single-target dependence.** Every candidate uses the same two Cloudflare endpoints. A block or throttle aimed at that target would penalise every route equally, or select the wrong one.
4. **Memory does not forget fast enough.** A fixed EMA with a 7-day TTL does not react to a route that changed quality on the same day (non-stationary network).

## 3. Sources and what each one contributes

- **IETF "Responsiveness under Working Conditions" (draft-ietf-ippm-responsiveness)** — https://datatracker.ietf.org/doc/draft-ietf-ippm-responsiveness/
  Measures latency *while the path is saturated* (load-generating connections added until goodput stops rising), reported as round-trips per minute (RPM). Grades: poor < 300 RPM (≈ 200 ms RTT), fair ≈ 1000 RPM (≈ 60 ms), good ≈ 6000 RPM (≈ 10 ms). Justifies adding a loaded-latency measurement and a bufferbloat penalty (loaded RTT − idle RTT).
- **RFC 3550 §6.4.1 interarrival jitter** — `J(i) = J(i−1) + (|D| − J(i−1)) / 16`. The RFC itself says the value is for comparison, not absolute judgement. Use it only to compare routes, with a 1/16 gain.
- **OONI (Interpreting OONI data; Investigating TLS blocking; Signal in Iran)** — https://ooni.org/support/interpreting-ooni-data/ , https://ooni.org/post/2020-tls-blocking-india/ , https://ooni.org/post/2021-how-signal-private-messenger-blocked-around-the-world/
  Blocking is judged by **comparing with a control vantage point**, and anomalies must be aggregated per target and per network, because single failures are false positives. SNI-based DPI produces resets or EOF during the TLS handshake. OONI reports TLS to 1.1.1.1:853 blocked in Iran regardless of SNI, so a route can fail on one endpoint and not another.
  OONI's throttling method compares a target against a baseline on a comparable path to rule out ordinary congestion. This is the model for "clean vs throttled".
- **RFC 8305 Happy Eyeballs v2** — https://www.rfc-editor.org/info/rfc8305 — staggered racing with a short connection-attempt delay (250 ms recommended). Relevant to starting candidates without waiting for each one to finish. The Scout already runs parallel waves, so this is a secondary improvement.
- **Discounted Thompson Sampling for non-stationary bandits (Qi, Wang, Zhu, arXiv:2305.10718)** — https://arxiv.org/abs/2305.10718 — exponential discounting of observations, with discount γ chosen from the expected number of change points. Supports replacing the fixed EMA with a discounted estimate, and motivates Thompson sampling for exploration of rarely-tested routes.

## 4. Proposed policy

### 4.1 Measurements per candidate (one wave)

1. **Idle RTT**: keep the current 3-request median, plus p90 across samples.
2. **Jitter**: RFC 3550-style smoothed |Δ| between consecutive idle RTT samples. Used only to rank routes against each other.
3. **Loaded RTT (congestion)**: start 4 load-generating downloads on the candidate, add connections while goodput rises by more than 5 % per second (up to a fixed cap), then measure RTT during saturation. Bufferbloat = loaded p50 − idle p50.
4. **Loss / interference**: failed or reset requests out of all requests, counted separately as *timeout*, *reset/EOF during TLS*, and *HTTP error*. Resets during TLS are the DPI signal.
5. **Control comparison (cleanliness)**: the same route is measured against **two or more independent endpoints**. A route that fails or is markedly slower on one endpoint while another endpoint is fine is classed as *endpoint-specific interference* (OONI-style). Requires an approved endpoint list (see §6).
6. **Steady throughput**: keep the current steady-state download, with the existing log scale.

### 4.2 Hard gates (a route is excluded from promotion if any holds)

- No usable data plane: current rule (RTT < 1500 ms and ≥ 400 kb/s).
- Loss ≥ 20 % of requests in the wave.
- Interference class = endpoint-specific on the user's configured destination class, or resets during TLS on ≥ 2 of 3 samples.
- Loaded RTT grade "poor" (loaded p50 > 200 ms) **and** bufferbloat > 150 ms. A route with a poor loaded grade can still be kept as a stand-in, but not promoted.

### 4.3 Score (replaces the current `score`)

Score in 0..1, computed only for routes that pass the gates:

- `tp` = log-throughput term (existing, unchanged).
- `lat` = idle latency term (existing).
- `load` = 1 − clamp((loaded_p50 − idle_p50) / 300 ms, 0, 1). This is the bufferbloat term.
- `jit` = 1 − clamp(jitter / 60 ms, 0, 1).
- `clean` = 1 − 0.5·(fraction of requests reset or timed out), with an extra penalty when endpoint-specific interference is seen.

Proposed weights (a starting point, to be tuned on device): `0.40·tp + 0.20·lat + 0.20·load + 0.10·jit + 0.10·clean`, with the existing failure multiplier kept for hard failures.

The previous 0.65/0.35 weighting ignored congestion and cleanliness entirely. The new weights keep throughput as the largest term, so a fast route is still preferred over a slow clean route.

### 4.4 Memory (non-stationary)

- Replace the fixed 0.5 EMA with a **discounted** estimate: each new observation weighs 1, and older observations decay by γ per wave. Choose γ from the expected change rate; start at 0.9 per wave. Keep the existing 7-day TTL and cooldown.
- Add a **change detector** per route (for example CUSUM on the score). When it fires, the route's memory is reset to the recent window, not averaged with the old state.

### 4.5 Switching

- Keep the existing hysteresis (1.2 healthy, 1.05 faded) and the throughput guard.
- Add **persistence**: a candidate must win in 2 of the last 3 scheduled waves before a live switch. This prevents flapping on a single noisy wave.
- Keep the rule that live tunnels are never replaced on a single RTT spike. The existing `DECISIVE_RECOVERY_*` constants stay.

### 4.6 Exploration (optional, phase 3)

Replace the greedy `rank` with discounted Thompson sampling over routes, updated after each wave. This gives rarely-tested routes a fair chance without a fixed exploration rate. Only for background comparisons (Strong and Turbo). Pre-connect search stays deterministic and time-bounded.

### 4.7 Budgets and privacy

- **Metered networks**: loaded-RTT tests add bytes. Default: not run on metered links; the existing metered caps remain.
- **Battery / thermal**: keep the existing serialization under power-save or moderate thermal pressure.
- **Destinations**: the control endpoints are fixed, public, and listed in the code. No user traffic, no user domains, no credentials. Any user-selected destination probes stay opt-in (already required by `CONNECTION_QUALITY_PROGRAM.md`).
- **Logs**: keep the existing `[Quality] event=…` format. Add only aggregate fields (loaded grade, interference class, persistence count). No endpoint addresses beyond what is already logged.

## 5. Tests and gates before any release

- Unit tests for each new term, the gates, persistence, and the change detector (pure JVM, no device).
- Replay test: feed recorded wave data (synthetic at first, real logs later) through the old and new policy, and count false switches and missed deaths.
- Device matrix (required before claiming improvement): Wi-Fi, cellular, metered, Wi-Fi-to-cellular handoff, with and without Psiphon. Track time to usable tunnel, sustained throughput, switch count, probe bytes, battery, thermal.
- Nothing in this document is validated yet. No device, no Gradle build, and no Android SDK were available in this sandbox.

## 6. Decisions needed before implementation

1. **Control endpoints**: which second and third independent public endpoints may be probed? Options: a second public speed-test host, or the user's own server. Each one is a new destination in the app, so it needs explicit approval.
2. **Metered policy**: is loaded-RTT measurement allowed on metered links at all? Recommendation: no.
3. **Rollout**: ship the new score behind a flag and compare on device against the old one for one week, or switch directly.

## 7. Phased plan

- **Phase A (no new traffic)**: jitter and loss from existing probe samples; discounted memory; persistence rule; change detector. Lowest risk; can use existing data.
- **Phase B (new traffic, needs approval)**: loaded-RTT measurement; control endpoints; interference classes; new score weights.
- **Phase C (exploration)**: discounted Thompson sampling for background comparisons.
- **Phase D (startup)**: staggered racing (RFC 8305 style) to shorten pre-connect search.

Each phase needs its own unit tests and a device run before the next phase.
