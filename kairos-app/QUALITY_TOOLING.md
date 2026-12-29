# KAIROS quality tooling

The tools are reviewers. Their score is evidence to investigate, not a claim that an app is safe, accessible or pleasant by itself. A human still reviews sensitive changes and the product on target devices.

## Automated checks by layer

| Layer | Tool / test | What it reports or blocks | Current limitation |
|---|---|---|---|
| Source correctness | TypeScript `tsc -b --noEmit` | Type errors across app and native bridges | Does not prove runtime behavior. |
| Code style / common defects | ESLint 10 + `eslint-plugin-react-hooks` 7 | Core lint errors block. React Compiler diagnostics remain visible as warnings. | Current migration inventory (2026-12-26): 26 warnings across legacy effects/ref render patterns and one unused assignment. These are explicit follow-up work, not hidden; rules-of-hooks and exhaustive-deps remain blocking. |
| Domain modules | Vitest 5.1.2, with named suites per module | Behavior, edge cases, failure and persistence checks; full suite runs in CI | Coverage is not the same as quality; visual flows need browser and device testing. |
| User-interface accessibility | axe-core 4.14.1 in isolated Playwright/Chromium sessions | WCAG rule findings for each captured screen state | axe cannot judge clarity, cultural fit, visual hierarchy or every keyboard/screen-reader flow. |
| Layout / touch / text | KAIROS design audit | 320, 390 and 768 px viewports, overflow, target dimensions, font sizes and screenshots | Browser geometry is a proxy; real fingers and system text scaling need device tests. |
| Design review score | Per-screen 0–100 heuristic, documented in the screenshot report | Combines axe impact-weighted score (55%), 44px target proxy (25%), horizontal overflow (10%) and 12px text proxy (10%). Scores below 75 are flagged for review. | This is explicitly **not** a WCAG compliance rating or an aesthetic score. One low screen should be inspected; do not optimize to the number alone. |
| Offline / no AI policy | `offlinePolicy.test.ts`, source scan and Android manifest policy assertions | Fails for app-network calls, network permissions not removed, AI SDKs or retired live model fields | Does not inspect every native transitive dependency or prove airplane-mode behavior. |
| Room-switch performance (lab) | `npm run bench:switch` (`tools/room-switch-bench.cjs`) and `npm run bench:compare` (`tools/room-switch-compare.mjs`, tested by `room-switch-compare.test.mjs`) | Per room switch on a production build: ready time, Event Timing of the tap, long tasks, heading travel, layout shift; with `TRACE=all` also main-thread work by kind, GPU-process time, synchronous GPU round trips and WebGL contexts. Budgets and how to read them: `PERFORMANCE.md`. | Headless Chromium with software GL and a throttled CPU: compare builds run interleaved on one machine; the times are not phone times and GPU-bound numbers swing between runs. Not run in CI. |
| Package supply chain | `npm audit --audit-level=high`, Dependabot, dependency-review action | Vulnerability advisories and risky dependency diffs | Advisory databases can lag; exceptions need written justification and an expiry. |
| Android code | Java unit tests and APK workflow | Native logic / compile and APK packaging when manually run | This workspace lacks the SDK; emulator, install, offline mode, notifications, widgets and audio remain device acceptance work. |

## Action on a finding

1. Read the failing rule and exact screen/module. Do not suppress a finding to get a green badge.
2. Reproduce it in the relevant module test or local browser audit.
3. Fix the source, add a regression case, and rerun that module's suite plus the full CI gates.
4. Keep blocking findings blocking. If a third-party limitation cannot yet be fixed, document affected surface, risk, mitigation, owner and re-review date; do not silently lower the gate.
5. Review screenshots at small, standard and tablet widths. The score points to weak spots; it does not replace a design decision.

## Change management

- Dependency upgrades change `package-lock.json`; use `npm ci` to verify the lockfile is reproducible.
- Vitest and axe are pinned by the lockfile; Dependabot proposes updates instead of silently moving production builds.
- `npm audit` currently reports zero known vulnerabilities after the latest updates and tested transitive overrides. Recheck in CI; this can change when the advisory database changes.
- Do not publish an APK or source archive from CI until Android signing-key handling is resolved.
