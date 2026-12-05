# Platform standards audit

What this file is: the app measured against published Android standards, one row per
standard, with the source and with what the code did before and after. Where a standard is
not met, the row says so and says what would be needed.

What this file is not: a quality score. A number invented here would be the same kind of
claim this project keeps having to remove.

Date of the audit: 2026-11-25. Code at `c874d2c`.

**Updated after CI run 47485584027** (commit `801bd06`), which is the first run in this project
where every job passed: 51 of 51 instrumented tests, and the release job installed and launched
its own minified APK on an emulator.

---

## 1. Media permissions, including partial access

**Standard.** A gallery that requests broad media access must handle three states — full,
partial (`READ_MEDIA_VISUAL_USER_SELECTED`, Android 14+), and denied — and must not persist
the permission state. Source:
[Grant partial access to photos and videos](https://developer.android.com/about/versions/14/changes/partial-photo-video-access).

**Before.** Correct. `MediaPermissions.state` returns `GRANTED`, `PARTIAL` or `DENIED`,
`required` builds the array per API level, the state is re-read in `onResume` after the user
returns from system Settings, and nothing about it is written to DataStore. This was the one
area of the app that already met the standard, and it is worth saying so rather than
implying everything was broken.

**After.** Unchanged. No defect found.

**Not covered.** The documentation recommends a visible control to change the selection when
access is partial. The app shows `PermissionScreen` for `DENIED` but has no "change my
selection" route for `PARTIAL`. That is a real gap and it is listed below.

---

## 2. A cached library goes stale

**Standard.** "If the app is caching MediaStore data when queried using ContentResolver, the
cache might not be up to date. Always query MediaStore using ContentResolver… Refresh the
results when your app goes through the onResume lifecycle as the user might switch from full
access to partial access." Same source. Android's own MediaStore sample replaced load-on-resume
with a `ContentObserver` ([android/storage-samples#25](https://github.com/android/storage-samples/issues/25)).

**Before.** No `ContentObserver` existed anywhere in `app/src/main`. The only load was
`LaunchedEffect(Unit) { mediaStore.load() }` in the shell, guarded by `loadedOnce`, so the
list was whatever existed when the process started. A photograph taken in the camera app, a
screenshot, or a file deleted over USB did not appear until the process was killed.

**After.** `MediaStore.observeChanges(scope)` registers a `ContentObserver` on
`Files.getContentUri("external")` with `notifyForDescendants = true`. Notifications are
coalesced over 300 ms so a camera roll finishing re-queries once rather than once per row.
The observer sets a flag that `refreshIfStale()` reads on `ON_START`, so a resume with no
changes costs nothing. A revoked permission makes registration throw, which is recorded as
an error and does not crash.

**Verified by.** Nothing. The code is there and is exercised by every screen, but no test adds
media while the app is open and asserts that the grid grows. That is a gap, stated here rather
than described as done.

---

## 3. A large library is silently truncated

**Standard.** A cursor is backed by a `CursorWindow` of roughly 2 MB; a single unbounded
query returns only what fits. Paging is the documented remedy
([ContentResolver query args](https://developer.android.com/reference/android/content/ContentResolver#QUERY_ARG_LIMIT)).

**Before.** `MediaRepository.loadAll` issued one `resolver.query` with no limit. With a row
of roughly 300 bytes of strings, a library past a few thousand items lost the tail — and
because the sort is `DATE_TAKEN DESC`, the tail is the **oldest** photographs. The grid drew
what it had, so the loss looked like files that do not exist.

**After.** `QUERY_ARG_LIMIT` / `QUERY_ARG_OFFSET` paging in pages of 500. The offset
arithmetic is `PageCursor` in `core`, with six unit tests covering the exact-multiple case,
the short-page case, the empty-first-page case, and the advance-by-rows-read rule.

**Verified by.** `PageCursorTest`, 6 tests, green in run 47485584027. The arithmetic is pinned;
the integration with `ContentResolver` is not, and cannot be without a device holding several
thousand rows.

---

## 4. Predictive back

**Standard.** Apps should opt in with `android:enableOnBackInvokedCallback="true"` and handle
Back through AndroidX `OnBackPressedDispatcher`; from Android 15 the developer option that
forced the animations is gone. Source:
[Add support for the predictive back gesture](https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture).

**Before.** Six `BackHandler` calls (correct API) but no opt-in in the manifest, so the
system animations could not run.

**After.** The flag is set on `<application>`.

**Not covered.** `BackHandler` is enabled imperatively per layer. The documentation's stronger
form is `PredictiveBackHandler`, which drives the transition from the gesture's progress
rather than switching at release. That is a design change across six routes and is not done.

---

## 5. R8 and app size

**Standard.** "Enable R8 optimization for release builds. It removes unused code and
resources and optimizes what remains." Play requires 25% optimisation, obfuscation and
shrinking for apps with more than 10 MB of DEX. Sources:
[What great technical quality looks like](https://developer.android.com/quality/technical),
[Play Console technical quality requirements](https://support.google.com/googleplay/android-developer/answer/17492799).

**Before.** `isMinifyEnabled = false` and `isShrinkResources` absent. The release APK was
17,114,521 bytes (tag `hgallery-v0.1.216`) with no shrinking, no obfuscation and no
optimisation.

**After.** Both enabled, with `proguard-rules.pro` written for this codebase (Compose's
generated composable members, the enum `values`/`valueOf` pairs whose names are persisted,
the no-argument constructors of `dev.hgallery.core.**`).

The APK is **4,788,077 bytes**, against 17,114,521 before: a 72% reduction, well past the 25%
Play requires. Release `hgallery-v0.1.241`.

**Verified by.** A new release-job step that installs the signed release APK on an emulator
and fails if the process crashes or never reaches the foreground. Before this, no job had
ever run the release build — the only APK users get was never executed in CI, which is why
"R8 off until validated on a device" could never end.

**Not done.** A baseline profile. It requires method signatures from a real launch; writing
them by hand would produce a file that reads like evidence and is not.

---

## 6. Startup and rendering budgets

**Standard.** Play treats a cold start of 5 s or more as slow, a warm start of 2 s, a hot
start of 1 s; a frame over 700 ms is frozen; 60 fps means 16.67 ms per frame. Sources:
[Android vitals](https://developer.android.com/topic/performance/vitals),
[Monitor your app's technical quality](https://support.google.com/googleplay/android-developer/answer/9844486).

**Before.** No measurement of any kind. No `reportFullyDrawn`, no `Trace` section, no macro
benchmark, so there is no number to compare against these budgets.

**After.** Still none. `IgnitionTest` asserts the launch sequence is under a second, which is
a bound on the animation and not on the start-up, and the two must not be confused.

**What it would take.** `:benchmark:macrobenchmark` with a `StartupTimingMetric` and a
`FrameTimingMetric`, run on the emulator, with the numbers committed as evidence. That is a
new Gradle module and roughly one CI cycle per configuration, and it is the next thing worth
building rather than the next thing worth claiming.

One number did come out of this work indirectly: a DataStore read was running on the main
thread. It was moved to IO (`flowOn`), and the effect was visible as seven tests that had
passed started failing because the first frame arrived late. That is evidence the read was
significant to start-up, not a measurement of it.

---

## 7. Accessibility

**Standard.** Every control needs a description; text should respect the user's font scale.
Checked here as a static count rather than an audit, because a full audit needs TalkBack and
a person.

**Current count.** 23 `contentDescription = stringResource(...)` against 17
`contentDescription = null`. The nulls are correct for decorative glyphs inside a larger
described control, but that has not been verified one at a time, so this row is a number and
not a verdict.

**Not done.** No font-scale test. The type scale is built in `sp`, which is the mechanism,
but nothing asserts a layout survives 1.3× or 2.0×.

---

## Summary of rows not met

| Row | State |
|---|---|
| Partial-access reselection control | Absent |
| `PredictiveBackHandler` per route | Absent |
| Startup and frame measurement | Absent |
| Baseline profile | Absent |
| Font-scale layout test | Absent |
| Accessibility audit | Absent |
| Observer behaviour under real media changes | Code present, unverified |
| Paging against a real >1-page library | Unit-tested only |

Eight rows. Each is a known absence rather than an untested claim, which is the difference
between this file and the acceptance tables it replaces.

## What the green run does and does not prove

Run 47485584027 passed 51 instrumented tests on an emulator and launched the minified release
APK. That proves the app navigates, that its screens exist, that the preference write survives
leaving the screen that made it, that the release binary does not crash on start, and that R8
did not strip anything needed at launch.

It does not prove the app looks right, that a real photo library pages correctly, that video
plays with sound, or that anything is fast. Those need a person with a phone, a library of a
few thousand items, and a macrobenchmark respectively.
