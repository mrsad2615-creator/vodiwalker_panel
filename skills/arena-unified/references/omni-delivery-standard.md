# Delivery Standard

## Deliverables

Provide, as applicable: - complete source project; - reproducible
Gradle/build configuration; - installable APK or AAB only when actually
built; - tests and test results; - product and technical
documentation; - architecture and data-flow notes; - design-system and
accessibility notes; - changelog and known limitations; - installation,
build, and maintenance instructions.

## Release readiness

Check: - application ID and versioning; - manifest and permissions; -
target/minimum SDK rationale; - app icon, name, launch experience, and
store assets when in scope; - debug/release build configuration; -
signing configuration without exposing private keys; -
dependency/license review where feasible; - crash and logging
behavior; - data migration and backup implications; - privacy
disclosures where relevant.

## Artifact honesty

Only link or name artifacts that exist in the current workspace and have
been verified. Distinguish source code, debug APK, release APK, and AAB.
A successful debug build is not a signed production release.

## Handoff report

Use this structure:

### Outcome

VERIFIED / PARTIAL / BLOCKED

### Delivered

List actual files, features, and artifacts.

### Verification

List exact commands or procedures, pass/fail results, and environment.

### Remaining work

List defects, untested areas, limitations, and risks.

### How to use

Provide build, install, and run steps that match the actual artifact.

### Next recommended action

Give one concrete next step.

## Quality rule

Do not inflate completion percentages or use vague claims such as "fully
optimized", "bug-free", "military-grade", or "production-ready" without
defined criteria and evidence.
