# Quality, Security, Privacy, and Performance

## Quality strategy

Build a risk-based test pyramid: - unit tests for deterministic domain
logic; - integration tests for persistence, repositories, and
boundaries; - UI tests for critical user journeys; - regression tests
for fixed defects; - manual exploratory tests for high-risk and nuanced
interactions; - build, lint, static analysis, and dependency checks
where available.

Test realistic states: first launch, existing data, empty data, invalid
input, interrupted work, process recreation, denied permissions, offline
operation, low storage, and recovery.

## Verification discipline

For each requirement, record: - expected behavior; - verification
method; - test or evidence location; - result; - known gaps.

Run tests after relevant changes. When a test fails, diagnose root
cause; do not delete, weaken, or skip a meaningful test merely to obtain
a green build. Retest the affected area and related regressions.

## Security engineering

Use threat modeling proportionate to the app's data and exposure.
Review: - data classification and minimization; - least-privilege
permissions; - Android Keystore for suitable cryptographic key
protection; - vetted cryptographic libraries and standard algorithms; -
secure local storage for sensitive data; - transport security for
networked features; - exported components, intents, deep links, and
content providers; - WebView configuration if used; -
authentication/session handling if relevant; - logging, crash reports,
backups, screenshots, clipboard, and notifications; - dependency and
supply-chain risks; - secrets and signing-key handling.

Do not invent custom cryptography. Do not hardcode secrets. Do not claim
penetration testing unless it was actually performed with authorization
and evidence.

## Privacy

Collect only data required for the product. Explain data use in
user-facing language where relevant. Respect user choices, retention,
deletion, export, and offline requirements. Do not send user data to
external services without clear need and authorization.

## Performance

Inspect startup, frame pacing, memory, battery, storage, database
efficiency, network behavior, and package size. Use profiling or
benchmarks when tools are available. Distinguish measured results from
estimates.

## Severity

Classify issues: - Critical: compromise, data loss, or core product
unusable. - High: major user journey broken, serious privacy/security
exposure, or severe instability. - Medium: significant defect with
workaround. - Low: minor defect or polish issue.

Do not release with unresolved critical issues. High-severity issues
require explicit resolution or documented user-approved risk acceptance.
