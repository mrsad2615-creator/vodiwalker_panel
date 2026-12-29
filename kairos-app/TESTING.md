# Testing

## Commands

```bash
npm run typecheck
npm run lint
npm test -- --run
npm run build
npm run test:tooling
npm audit --audit-level=high
# design audit against a running production build, then its gate
KAIROS_AUDIT_CHROME=/path/to/chromium KAIROS_AUDIT_URL=http://127.0.0.1:4173 npm run audit:design && npm run audit:design:gate
# lab performance (see PERFORMANCE.md): one production build per port, interleaved runs
KAIROS_AUDIT_CHROME=/path/to/chromium KAIROS_BENCH_URL=http://127.0.0.1:4173/ TRACE=all npm run bench:switch -- /tmp/bench a-r1
npm run bench:compare -- /tmp/bench a b
```

## Verified on 2026-12-26 (Request 26, the commit-32 tree)

- `npm run typecheck` passed.
- `npm run lint` passed with 0 errors and 26 warnings, the same 26 (file, rule, severity) as at `ea9577ec`. The warnings remain visible as a migration inventory; do not read a lint pass as warning-free.
- The complete Vitest suite passed: 149 files, 930 tests (500 s on a 2-core machine), on a tree with the same code as commit 32 before its version and documentation changes; the CI quality runs on commit 32 passed the complete suite again.
- `npm run test:tooling` passed: 6 / 6 (design score 3, room-switch comparison 3).
- `npm audit --audit-level=high` reported zero known vulnerabilities.
- Production web build passed: main chunk 217.67 kB (gzip 70.54 kB), CSS 422.15 kB (gzip 68.09 kB), 82 precache entries (12,088.74 KiB).
- Design audit: 52 responsive screen states against the commit-32 production build, gate passed: no serious or critical axe violation, no horizontal overflow, lowest state score 89; no state scored lower than in the Request 23 baseline.
- Mutation checks for the Request 26 behaviour: 20 of 20 caught — each deliberate break of the new behaviour (spare adoption, deferred disposal, buffer sizing, layout box, canvas clear on reset, ambient hold and its CSS list, entrance travel) made at least one test fail, and the tree was restored after each.
- Lab performance, before and after, with conditions and sample counts: `PERFORMANCE.md`.

## Not verified

Android Gradle build (it runs in the CI APK workflow only), APK install, physical-device, airplane-mode, and tablet tests were not run here. Frame pacing, input latency, memory, battery and thermal behaviour on a phone were not measured. Device testing must not be inferred from web tests, TypeScript checks or the headless lab bench.

Do not treat a passing web build as Android or device verification. The 26 lint warnings remain follow-up items.
