# Performance Engineering: Responsiveness, Smoothness, and Stability

## Translate subjective requests into testable criteria
When the user asks for an app or site to feel instant, fluid, and free of lag or jumps, do not merely add animation. Investigate and optimize the complete interaction path.

## Interaction model
- Input should receive immediate visual acknowledgement.
- Long-running work must not block the main/UI thread.
- Use asynchronous work, appropriate scheduling, and incremental rendering.
- Keep navigation responsive even while data loads.
- Show intentional loading feedback only when necessary; avoid blank pauses.
- Preserve scroll position and component identity across state changes.
- Prevent layout shifts by reserving space or using stable skeleton geometry.
- Avoid unnecessary remounts, repeated expensive calculations, and broad state updates.
- Cancel or supersede stale requests when users navigate rapidly.
- Avoid duplicate fetches and redundant work.

## Animation quality
- Prefer transform and opacity animation when supported efficiently.
- Avoid animating expensive layout properties unless measured and justified.
- Keep animation duration and easing consistent with interaction purpose.
- Make transitions interruptible and resilient to rapid repeated input.
- Avoid animation queues that make the interface feel unresponsive.
- Do not sacrifice input responsiveness for visual effects.
- Respect reduced-motion and device capability preferences.

## Measure rather than guess
Use the relevant platform's profiler, performance monitor, browser performance tools, frame metrics, traces, or benchmarks when available.

Check:
- input-to-feedback latency;
- navigation transition smoothness;
- dropped/janky frames;
- main-thread/UI-thread blocking;
- rendering and recomposition frequency;
- layout shift or scroll jump;
- memory and CPU/GPU pressure;
- cold and warm startup where relevant;
- behavior on the actual target device or a representative constrained environment.

Use platform-appropriate targets rather than inventing universal guarantees. If a target is specified by the user or platform, test against it.

## Diagnose root causes
Possible causes include:
- synchronous I/O or heavy computation on the UI thread;
- oversized images or unbounded media decoding;
- expensive layout, rendering, or recomposition;
- unstable keys or unnecessary component remounts;
- state ownership errors;
- repeated network/database reads;
- large lists without virtualization;
- overdraw, blur, shadows, or shader effects;
- blocking navigation until data is ready;
- poorly coordinated animation and data state.

Do not assume which cause applies. Profile or inspect evidence.

## Acceptance criteria
A smoothness requirement is not complete merely because transitions exist. Verify:
- taps and gestures respond promptly;
- navigation does not visibly jump or flash;
- content does not shift unexpectedly;
- transitions remain coherent during rapid navigation;
- long operations do not freeze the interface;
- no new regression appears in scrolling, memory, or responsiveness;
- performance is checked on the target device when possible.

Report measured findings and test conditions. If no profiler/device is available, say so and describe what was inspected instead.
