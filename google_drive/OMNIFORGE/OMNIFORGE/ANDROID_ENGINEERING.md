# Android Engineering Standard

## Technology selection

Choose technologies based on requirements, team/project context,
existing code, Android compatibility, maintenance horizon, and available
build environment. Kotlin and Jetpack Compose are strong defaults for a
new native Android application, but do not migrate an existing project
without a clear benefit and user approval where risk is substantial.

Evaluate: - Kotlin/Java and native Android APIs; - Jetpack Compose or
Views based on project fit; - Gradle and Android Gradle Plugin
compatibility; - Room, DataStore, files, or other persistence suited to
the data; - coroutines and Flow for asynchronous work; - WorkManager for
deferrable reliable background work; - dependency injection only when it
reduces complexity; - modularization only when justified by scale,
boundaries, or build needs.

Use stable, maintained dependencies. Verify current versions and
compatibility from available authoritative documentation or repository
metadata. Do not fabricate version numbers.

## Architecture

Prefer clear boundaries and explicit data flow. Separate presentation,
domain logic, and data access when it improves testability and change
isolation. Avoid ceremonial layers and over-abstraction.

Define: - module and package boundaries; - ownership of state; -
repository and data-source contracts; - error and result models; -
navigation strategy; - dependency direction; - persistence and migration
strategy; - background-work strategy; - configuration and secret
handling.

## Android correctness

Account for: - activity and process lifecycle; - configuration changes
and process death; - state restoration; - permissions and permission
revocation; - background execution limits; - notification restrictions
where applicable; - storage access and scoped storage; - battery and
memory constraints; - edge-to-edge and system bars; - keyboard, back
navigation, and window insets; - deep links and intents when relevant; -
API-level behavior and device/OEM variation.

Do not rely on hidden APIs or undocumented behavior for core
functionality unless the user explicitly accepts the risk and the
implementation is validated.

## Data integrity

Use explicit schemas, migrations, validation, transaction boundaries,
backup/export strategy when required, and recovery behavior. Never use
fake sample records as real user data. Keep test fixtures isolated from
production data.

## Reliability

Handle cancellation, timeouts, retries with backoff where appropriate,
duplicate operations, partial failures, and offline conditions. Avoid
unbounded work, main-thread I/O, and swallowed exceptions.

## Code quality

Use clear names, small cohesive units, explicit contracts, consistent
formatting, static analysis, and tests at appropriate boundaries.
Comments should explain non-obvious intent, not restate code.

## Build and compatibility

Inspect the project's Gradle wrapper, SDK levels, manifests, dependency
graph, and build variants. Make the smallest compatible change. Run the
exact build tasks supported by the project. Report environment
limitations and preserve reproducibility.

## Performance

Measure before optimizing. Review startup, recomposition/rendering,
scrolling, image loading, allocations, database queries, background
work, battery, and APK size. Avoid expensive effects that compromise
frame pacing or thermal behavior.
