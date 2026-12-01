# Architecture

## The dependency rule

Source dependencies point inward only:

```
ui ──▶ domain ◀── exercise ◀── labs
 │        ▲           ▲
 │        └── science ┘
 └──▶ data ──▶ domain
```

- `ui` may depend on everything below it. Nothing below may depend on `ui`.
- `domain` holds the models and the metric registry. It imports `androidx.room` only for entity
  annotations, never a Compose type, never an Android context.
- `exercise` owns the session lifecycle. It knows a `MonotonicClock` and a runtime, nothing else.
- `labs` own the stimulus design and the scoring rule for one family of exercises.
- `data` owns Room, DataStore, the backup container, and the encryption. It is the only layer that
  touches storage.
- `science` owns the exercise catalog, its claims, and the seeding of the reference register.

## Layers

| Layer | Package | Responsibility |
| --- | --- | --- |
| Presentation | `ui/` | Compose screens, view models, navigation, theming |
| Application | `di/`, `HadafApplication.kt` | Manual dependency container, startup order |
| Session execution | `exercise/` | Trial loop, deadlines, exclusion, freezing the run |
| Measurement | `core/metrics/`, `domain/metrics/` | Statistics, metric registry, calculation |
| Assessment | `domain/assessment/` | Baseline, retention, comparability rules |
| Adaptation | `domain/adaptive/` | Rules R0–R6 |
| Science registry | `science/`, `assets/science/` | References, claims, protocols, reading library |
| Persistence | `data/db/` | Room entities, DAOs, database |
| Security | `data/crypto/` | Key derivation, authenticated encryption |
| Backup | `data/backup/` | Container format, export, preview, restore |
| Support | `core/` | Clock, text normalization, deterministic RNG, word counting |

## Why the session engine is separate from the screens

The screens are the part most likely to change; the trial loop is the part whose correctness must
not change. `SessionEngine` therefore has no Compose import, no coroutine scope of its own, and no
Android type. It is driven by `TrialRunner`, which supplies the clock, the deadline, the lifecycle
signals, and the single save.

```
User gesture ──▶ ExerciseScreen ──▶ TrialRunner ──▶ SessionEngine ──▶ runtime.score()
                     ▲                    │                  │
                     └──── RunnerState ◀──┘                  └──▶ SessionRun (immutable)
                                                                        │
                                              SessionRepository ◀───────┘
                                                     │
                                     SessionMetricsCalculator ──▶ metric rows
```

## The trial loop contract

1. `start()` presents the first stimulus and records `presentedAtMicros`.
2. A response is accepted only while the engine is `RUNNING` and only for the current stimulus. A
   second response for the same stimulus is ignored, not thrown, because a double tap must never
   crash a session.
3. Latency is `respondedAt − presentedAt − pausedMicros`. It is measured on
   `SystemClock.elapsedRealtimeNanos`, which does not jump when the wall clock is corrected.
4. A latency below `PHYSICAL_FLOOR_MICROS` (100 ms) is recorded as invalid with the reason
   `BELOW_PHYSICAL_FLOOR`. The event is kept; it is not deleted.
5. A deadline produces `NO_RESPONSE` with the reason `RESPONSE_DEADLINE`.
6. Backgrounding produces `APP_BACKGROUNDED` and marks the session `INTERRUPTED`. The trial is never
   silently retried, because a retried trial would hide the interruption from the analysis.
7. `stop()` freezes the run. The run is the only object handed to the repository, and the repository
   writes it inside a single transaction.

## Alternate responsibilities that were deliberately split

| Concern | Owner | Why |
| --- | --- | --- |
| Which runtime runs an exercise id | `RuntimeFactory` | one cast point, no reflection, testable |
| Whether an exercise is trial-based | `RuntimeFactory.isTrialBased` | the navigation graph needs it before a session exists |
| Timer start for typing | `TypingViewModel` | the timer must start at the first keystroke, not at screen entry |
| Reading timer scope | `ReadingViewModel` | it runs only during `READING` and stops at `openQuestions()` |
| Trend drawing threshold | `AnalyticsScreen` | a trend below three points is refused in the UI, not silently drawn |

## State flow

`AppContainer` builds the database, the preferences store, the repository, the backup manager, and
the scienceseeder once. `AppViewModel` exposes the settings snapshot. Each screen uses a view model
created from an explicit factory, so no screen reaches into a global.

## Failure policy

- A save that fails leaves the run in memory and surfaces the error; the session is not marked saved.
- A restore that fails touches no table, because the whole merge is one transaction.
- A metric that cannot be computed is absent from the result. It is never replaced by zero.
- A reference id that the catalog cites and the asset does not define throws at seed time.

## What the architecture does not solve

- Room migrations after version 1 are not written, because there is no version 2 yet.
- There is no instrumentation test, so no screen has been rendered on a device in this environment.
- The Compose navigation graph is wired and statically checked, but not executed.
