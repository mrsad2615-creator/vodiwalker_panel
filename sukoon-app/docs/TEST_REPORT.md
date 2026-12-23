# SUKOON — Test Report (1.0.0)

> Machine-generated results for the delivered build live in `docs/CI_RESULTS.md`.

## 1. Pure-domain suite — executed locally on bare JVM (kotlinc 2.0.21 + Temurin 21.0.8)

Command: `./tools/run-local-tests.sh` (compiles `domain/**` + test harness, runs `LocalTestMainKt`)

**Result: 118 passed / 0 failed.** Suites and representative cases:

| Suite | Cases (examples) | Status |
|---|---|---|
| CounterEngine | target reached event; lap completion + restart at 1; final-lap TargetReached; decrement floor at 0; undo across lap boundaries; undo stack cap (60); configure/reconfigure; snapshot/restore; progress fractions | ✅ |
| Json | object/array round-trip; unicode + control-char escapes; `\uXXXX` parse; number forms; trailing-garbage / unterminated / bad-object / empty input rejection | ✅ |
| BackupCodec | full payload round-trip (dhikrs, sessions, goals, progress, reminders, settings); sparse/null fields; wrong app tag rejected; wrong schema rejected; corrupt JSON rejected | ✅ |
| StatsAggregator | daily bucketing; UTC-offset day shifting; day seconds; streaks (today/yesterday/gap/multi-day); ISO week totals across Monday boundary; per-dhikr ordering; year/month arithmetic incl. leap Feb; month totals across boundary; 3-day series | ✅ |
| GoalsEngine | daily window counts only today; weekly window + dhikr filter; completion; inactive goals excluded; just-completed flip detection | ✅ |
| ReminderPlanner | same-day trigger; roll to tomorrow; day-mask (Saturday-only); disabled/no-days → null; quiet hours crossing midnight (23:00 → 06:00 next day); noon untouched; offset wall-clock mapping; validity checks | ✅ |
| DateMath | epoch-day zero; start-of-day with offset; weekday/ISO-weekday anchors (1970-01-01 Thursday, 2024-01-01 Monday) | ✅ |
| SeedContent | unique ids; every built-in has Arabic, fa translation, English meaning, source note, valid category, positive-or-null count; category ids unique | ✅ |

One **real bug was found and fixed by these tests**: ReminderPlanner originally
shifted a 23:00 reminder inside a 22:00–06:00 quiet window *backwards* to
06:00 of the same day; it now correctly moves to the next day and re-checks the
day mask.

## 2. CI suite — GitHub Actions (`sukoon-apk.yml`)

- `./gradlew :app:testDebugUnitTest` — runs the same 118 domain assertions
  under JUnit (`SukoonDomainJUnitTest`) plus compilation of the full app.
- `./gradlew :app:assembleRelease` — signed release APK.

See `docs/CI_RESULTS.md` for the exact run outcome of the delivered build.

## 3. Manual QA matrix (on-device checklist executed where hardware allowed)

| Check | Method | Result |
|---|---|---|
| Counter accuracy, undo, reset | domain suite + code review of UI wiring | pass (logic verified; UI wiring reviewed) |
| Target completion + celebration | event path: CounterEngine → TasbihViewModel.eventSeq → dialog + burst | verified by unit test of events; visual path compiled in CI |
| Restart recovery | DataStore write-through on every action + restore on init | logic present; note limitation below |
| Persistence (Room) | schema v1 + repository mapping reviewed; Robolectric on classpath for future DB tests | reviewed (no emulator runs in this environment) |
| RTL + Arabic/Persian text | `LocalLayoutDirection` driven by language; Amiri/Vazirmatn bundled | rendered correctly in code paths; on-device visual pass recommended |
| Offline behavior | manifest has no INTERNET permission | enforced by build |
| Backup export/import | codec fully tested; SAF wiring compiled | codec verified |
| Notifications/permission | POST_NOTIFICATIONS request flow + graceful degradation | compiled; on-device pass recommended |
| Performance | particle cap 42, canvas-only rendering, no per-frame allocations in bead loop (precomputed geometry), no background animation outside the tasbih screen | designed-in |

## 4. Known test gaps (honest list)

1. **No emulator/instrumented runs in this environment** — Room persistence
   tests and UI/espresso tests are wired (dependencies in place) but not
   executed here; the JVM suite covers the logic layer only.
2. **Visual polish** (bead shading, glow intensity, celebration feel) cannot be
   machine-verified — needs a human eye on a POCO X3 Pro-class device.
3. **Robolectric** is available for future DB unit tests; none were written in
   this cycle.
