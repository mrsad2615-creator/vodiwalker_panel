# Testing

## Commands

```bash
npm run typecheck
npm run lint
npm test -- --run
npm run build
npm run test:tooling
npm audit --audit-level=high
```

## Verified in this work session

- `npm run typecheck` passed.
- `npm run lint` passed with 0 errors and 34 warnings. The warnings remain visible as a migration inventory; do not read a lint pass as warning-free.
- The complete Vitest suite passed: 88 files, 510 tests. The native ordering spec now resets bridge mocks before each test and expects one fallback start in its own isolated call sequence.
- Focused knowledge/design/assistant tests passed (21 tests).
- Design-score tooling tests passed (3/3).
- `npm audit --audit-level=high` reported zero known vulnerabilities.
- Production web build passed. Vite reported existing static/dynamic import warnings and an 843 kB minified main JS chunk.

## Not verified

Android Gradle build, APK install, physical-device, airplane-mode, and tablet tests were not run. Device testing must not be inferred from web tests or TypeScript checks.

Do not treat a passing web build as Android or device verification. The oversized main chunk and the 34 lint warnings remain follow-up items.
