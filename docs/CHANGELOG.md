## v16.6 — A restore no longer resets the ladder or the XP, and a reboot no longer kills the reminder (2026-12-01)

Two silent data losses and one silent feature failure, all found by reading the code rather than by a failing test.

1. **Backups now carry the ladder position and the momentum ledger.** The encrypted vault restored sessions, metrics, plans and achievements — but *not* `clearedStages` / `currentStage`, and not the new XP rows. A successful restore therefore reset 36 stages of progress per protocol and set momentum back to zero, while reporting success. Both are now exported (`stageProgress`, `xpAwards`) and applied inside the same transaction, ladder first so the ledger and the sessions are restored against the same cleared count.
2. **The reminder survives a reboot.** `AlarmManager` alarms do not persist across a restart; the app re-armed on launch but nothing re-armed if the app was not opened for days. `BootReminderReceiver` (with `RECEIVE_BOOT_COMPLETED` and no other new permission) re-asks the policy on `BOOT_COMPLETED` and on `MY_PACKAGE_REPLACED`, so an update cannot silently stop the reminder either. It schedules nothing new: a rest day or a finished week still arms nothing.
3. **One entry point instead of two.** `ReminderEntryPoint` moved into its own file and is shared by the fire receiver and the boot receiver, so the graph has one door rather than a copy per component.
4. Tests 335/335, `android-check` 0 failures.

## v16.5 — Momentum becomes a ledger, so no week can rewrite itself (2026-12-01)

The last known simplification in the goal loop is gone. XP used to be recomputed on every home render from current counts (sessions × 20 + cleared × 30 + gates × 60), which meant a rule change would silently rewrite every past week, and the league compared this week against a history that had never been paid.

1. **`xp_awards` (schema v5) is an append-only ledger.** One row per paid event — `SCORED_SESSION`, `FRONTIER`, `STAGE_CLEARED`, `GATE_CLEARED` — each carrying its own epoch day, the stage, and the session token in the primary key. `recordStageOutcome` pays it from `Momentum.receiptFor`, the same function the post-session bar prints, so the receipt and the payment cannot diverge. A retried commit cannot pay twice, because the award id is derived from the session and the event.
2. **The league now compares complete weeks.** `Momentum.weeklyTotals` / `thisWeekAndHistory` group the ledger by ISO week, so stage and gate bonuses are dated rather than assumed; home reads `repository.totalXp()` and the awards of the last eight weeks instead of multiplying counts. Three new domain tests: the grouping, this-week-versus-history ordering, and the fact that a quiet week is absent rather than zero.
3. **`MIGRATION_4_5` backfills conservatively.** One row per scored session at the base rate, one per cleared stage, one per closed gate — and **no frontier bonuses**, because the database never recorded which stage was open at the time and inventing them would be fabricating history. An upgraded install starts slightly lower than the old formula and is honest about it; the comment says why.
4. **Practice still cannot pay, structurally.** Practice runs never reach `recordStageOutcome`, so there is no flag to forget and no branch to regress.
5. **The badge strip shows the newest three.** Milestones are ordered easiest-first, so `takeLast(3)` is the recent history; `take(3)` had been quietly describing a beginner forever.
6. Tests 335/335 (3 new), `android-check` 0 failures.

## v16.4 — The card obeys the plan, and the log reads its own early stops (2026-12-01)

1. **Home no longer suggests training on a rest day.** The today-card had one job and got it wrong twice: it prescribed a protocol on a day the person's own plan had set aside for rest, and it kept prescribing one after the week's target was met. It now has four honest states in a fixed order — **baseline due** (calibrate first), **rest day** («استراحت بخشی از پروتکل است، نه وقفه‌ای در آن», with practice offered as an option that pays nothing), **week complete** (anything more is optional and the target does not move), and only then the ranked suggestion with its reason. A suggestion that ignores its own plan teaches a person that the plan is decoration.
2. **Early stops are read back.** `UxReporter` gained `EARLY_STOP_MEDIAN_MS`, printed beside the completion ratio: how long people last before abandoning, and how often. Below six stops it prints the count and no verdict.
3. **The vocabulary lost a dead word.** `STAGE_NODE_TAPPED` was declared and emitted by nothing — the path map has no tappable stage nodes. An event that can never be written is a claim that a surface measures something it does not, so it was removed rather than wired to a gesture that does not exist.
4. Tests 332/332, `android-check` 0 failures.

## v16.3 — The last sections get their numbers, and the baseline becomes the first suggestion (2026-12-01)

Every section in `docs/UX_INSTRUMENTATION.md` now has both halves — an event that exists and a reading that prints it. Nothing in the app is measured by intention any more.

1. **Early stops are measured with their duration.** `UxRecorder` remembers when an arena opened; the five laboratories' exit paths call `onSessionAborted()`, which records `session_stopped_early` with the elapsed milliseconds. A completed session clears the mark, so pressing back on the briefing screen is not counted as an abort. A stop after four seconds and a stop after four minutes are different findings.
2. **Assessment is a measured section, and the baseline comes first.** `assessment_opened` fires when the battery screen appears and `assessment_finished` when a battery is committed (1 = baseline, 0 = re-test). More importantly, the today-card now offers the **calibration instead of a protocol** while `baselineCompleted` is false: an accuracy with no reference score beside it is a number without a denominator, and prescribing training before the baseline is prescribing before measuring.
3. **Onboarding has a funnel.** `onboarding_step` (value 0 = seen) and `onboarding_finished`, recorded from the root view model. It is the only funnel this product has, and the difference between the two counts is now a fact rather than an assumption.
4. **The reminder's effect is computed from both arms.** `UxReporter` compares sessions begun per *reminded* day with sessions begun per *quiet* day, over the log itself, and refuses to call the ratio claimable until each arm has six days. It is printed as `×1.00`, never as an effect size: a window the person chose is not a randomised trial, and the card does not pretend otherwise.
5. **The settings toggles are measured** (theme, font scale, haptics), and the measurement switch records nothing on the way out — it is written first, so the one event it must not record cannot slip through.
6. Tests stay at 332/332 (no new domain behaviour, only wiring), `android-check` 0 failures.

## v16.2 — The reminder actually fires, the log actually fills, and every number explains itself (2026-12-01)

v16.1 built the goal loop and left three promises unkept: the reminder had a policy but no alarm, the measurement log had a table but no writers, and XP had a total but no receipt. This release closes all three, and adds the first checker that can see the modules the JVM gate cannot.

1. **The reminder is now a real, local, ignorable alarm.** `ReminderDecisionSource` turns the stored window, the rest days and the week so far into a decision; `ReminderScheduler` arms exactly one `AlarmManager` alarm and cancels first, so turning the switch off cannot leave a stale notification behind; `ReminderReceiver` re-asks the policy **at fire time**, posts at most one notification, records the delivery only if it was really posted (refused permission ⇒ no record), and re-arms. The zone arithmetic goes through `LocalDate` rather than adding 24 h to a UTC instant, because the latter fires an hour late for half the world for half the year.
2. **The person's chosen weekdays now matter.** `ReminderPolicy.Context` gained `reminderWeekdays`; a day that is both chosen and declared rest is not eligible — the plan is the stronger statement of intent. Two new tests cover the chosen-day scan and the rest-day collision.
3. **The log has writers.** One recorder (`UxRecorder`) refuses to write when the switch is off, derives the section from the event enum, and is the only place a row is created. Emissions: home shown / today-card tapped, `session_started` at the end of every countdown, `session_finished` and `session_as_practice` on the single commit path all five laboratories share, journey and library (with the query length as the value), analytics and settings, and reminder delivery. `time_to_first_trial` is measured in-process and skipped after a restart rather than invented.
4. **The measurements are readable.** `UxReporter` reduces the log to one number per section, and analytics gained «سنجهٔ بخشها»: each number printed with its `n`, a dash instead of a zero when there is nothing, and "too few" below six observations — the same gate as everywhere else.
5. **Every XP number now explains itself.** `Momentum.receiptFor` returns the lines that paid, and `StageAdvanceBar` prints them: *scored session +20 · open stage +8 · stage cleared +30 · gate +60 — total 118*, or «تمرین آزاد: صفر امتیاز — به تعریف». A test asserts the receipt can never disagree with `awardFor`.
6. **`tools/android-check/run.sh` — a checker for the modules no compiler sees.** It verifies balanced delimiters with a real scanner (regexes misread JSON escaping), that every `com.hadaf.*` import resolves to a declaration, that every `Enum.MEMBER` reference exists on the declared enum, and that the repository's `ReminderPolicy.Context` named arguments match the data class in both directions. It found and killed a stray brace the human eye had already missed twice.
7. **Tests, 332 total (3 new)**, and both gates green: `ladder-check` 332/332, `android-check` 0 failures.

## v16.1 — The goal loop: one suggestion with its reason, and every section measured (2026-12-01)

The owner answered the four questions v16.0 left open. The answer to *who is this for* was «فقط میخوام به هدفهام برسم» — so home stops opening with a dashboard and starts opening with one protocol and the arithmetic behind choosing it. The answer to *which wave first* was «همه بخشها باید سنجیده بشن» — so every surface now has a measurement rather than a hope. Gamification and a local reminder were both approved, and both were built with the guardrails that keep them from damaging the measurements they sit beside.

1. **`GoalEngine`** — the week, as arithmetic a person can argue with. `Goal(focusLab, daysPerWeek ≤ 6, restDays)`; `possibleSessionsInWeek` shrinks the target to what the calendar allows so a rest day never reads as a missed day; `progress` returns `NOT_STARTED / BEHIND / ON_TRACK / COMPLETE / UNMEASURABLE` with the precedence documented (a Monday is not a failure; a green week needs `MIN_SCORED_SESSIONS_FOR_WEEK_TREND = 6` scored sessions, the same gate `SessionReport` uses, because two numbers answering "can I trust this yet?" must not disagree). `nextBestAction` ranks 31 candidates on published integer weights (plan +40, goal lab +30, staleness +18/+30, weakest-measured +22, short protocol +6, never-run +12, repeat −25) and breaks ties on `ExerciseId.ordinal`, so the same week always produces the same card.
2. **`Momentum`** — XP, badges, a league, and one rule: **momentum is earned by events, never by magnitudes.** A session pays the same whether accuracy was 71 % or 99 %; practice pays `XP_PRACTICE = 0` *by definition*; a cleared stage pays 30 and a gate 60. Badges are derived from counts, never stored, so a restored backup cannot disagree with the ledger. The league compares this week with the median of at least three previous weeks — no server, no other players, and the card says so in words.
3. **`ReminderPolicy`** — a local reminder, approved, built to be ignorable: one a day, at most six a week, never on a rest day, never once the week's target is met, never while a timed trial is on screen, and only inside the window the person chose. It returns the next *allowed* date rather than a boolean, because a date is more useful than a yes.
4. **Schema v4** — `UserPreference` gains `reminderEnabled` (default off), `reminderFrom/ToHour`, `reminderWeekdaysMask`, `uxEventsEnabled`; a new `ux_events` table holds the local measurement log; `MIGRATION_3_4` is additive with defaults so a v3 install upgrades without losing a session, and the existing row is never rewritten. Backups carry the new settings; the log deliberately does not travel.
5. **Home** — the `TodayCard` sits above every telemetry panel: protocol, open stage, length, a 60-second promise, the printed reason («چرا این یکی؟»), and one button that opens *that protocol*, not merely its laboratory (all five routes now take `protocolId` from here). Under the hero: the week as five discrete segments rather than a percentage bar, XP and level, badges, the personal league, and the two footnotes that make it defensible — XP is paid per event, practice pays nothing.
6. **Arena** — `ArenaPrecisionHeader` gains `isScored`, and every laboratory prints whether the run counts *before* it starts: «جلسهٔ سنجیده — در سوابق، آهنگ هفته و امتیاز شمرده میشود» or «تمرین آزاد — سنجیده نمیشود و صفر امتیاز دارد». The memory arena, which had no stop control at all and relied on the back gesture, now has the same 48 dp stop button the other four had.
7. **Settings** — a reminder panel with the hour window, the seven weekday chips and a save button (the default is a suggestion, not a decision), the local measurement-log switch with what it does and does not record, and the sentence that the reminder can only be local because the app holds no network permission.
8. **`docs/UX_INSTRUMENTATION.md`** and **`docs/USABILITY_ROADMAP_V17.md`** — one question, one number and one storage location per section, with an honest verdict for each: shipped, instrumented (events exist, read-out needs a week of data) or open. The row that matters most is home's: *median seconds from home visible to first trial started*, target under 60 s.
9. **Tests, 325 total (13 new)**: the calendar agrees with ISO weeks (Sunday belongs to the week, Monday does not); a rest day shrinks the target instead of stealing a day; Monday is `NOT_STARTED`; a week that cannot be finished says so even on Thursday; today's plan beats everything; a thin sample is never called "weak"; the same inputs always produce the same action; an action can never name a stage outside 1…36; practice pays zero; a gate pays its own bonus and nothing else does; a league stays silent below three weeks and compares against the median, not the best week; the reminder skips Fridays, respects the cap and stays silent during a trial; every sentence exists in both languages, Persian numbers use Persian digits, and **no sentence contains a guilt word** (asserted in FA and EN).

## v16.0 — A usability review of every section, and the first finding fixed (2026-12-01)

1. **`docs/USABILITY_REVIEW_V16.md`**: an expert heuristic evaluation of all seven surfaces (home, five laboratories, analytics, assessment, library/planner, settings, the stage) against five lenses — Nielsen's heuristics, self-determination theory, Stephen Few's dashboard hierarchy, uncertainty communication, and WCAG 2.2 — with a severity on every finding and an explicit limitation that a third of heuristic flags do not survive real testing. The one-sentence diagnosis: *the instrument is more honest than its competitors, but the app never answers "what do I do in the next sixty seconds?"*
2. **Severity 4, fixed:** the psychometric balance radar was hard-wired to four laboratories, so MEMORY was computed by the view model and then silently dropped by the chart; and every laboratory a person had never opened was painted at a 12% floor. The chart is now N-ary over `LaboratoryId.entries`, an unmeasured domain pulls its vertex to the centre and carries a hollow marker, the legend prints `—`, the screen-reader summary says "no data", and the analytics caption names exactly which laboratories are empty. A balance view that cannot show one of its axes is not a balance view.
3. **The research is in the document, not just in the code comments**: streaks and XP are refused with reasons (SDT compliance metrics, feature-richness study showing a *medium*-feature app beats the high-feature one, Hamari on participation badges decaying into noise), and the mastery branch is named instead — locked stages that open on measured accuracy, a 2–4 week milestone cadence.
4. Four questions are put to the owner rather than assumed: primary user, wave order, gamification stance, and whether a local reminder is acceptable in an air-gapped app.

## v15.1 — The map hands over the protocol, and the deck takes keys (2026-12-01)

1. **The path map's knowledge was being thrown away.** It draws one protocol's 36 stages, knows exactly which stage is open — and then launched a laboratory with no protocol at all, so the person re-picked from the overview. The five laboratory routes now carry an optional `protocolId`, the map's new start panel names the open stage and its bar, and the laboratory resolves the id against `ExerciseId` and opens that protocol's briefing. An unknown id is ignored rather than defaulted: opening a laboratory on a protocol that no longer exists would be a silent lie about which path is being walked.
2. **`SpatialDeck3D` is no longer thumb-only.** ← / → and the D-pad move one card and stop at both ends (`SpatialStage3D.stepFocus`, tested — a wrapping deck lies about the boundary); Enter, Numpad Enter and a D-pad centre press activate the focused card via `onActivate`, which on the stage opens the laboratory. Keys and drag coexist because a key press is not a pointer event.
3. **Two new domain tests** for `stepFocus` / `focusMoves` (281 total), and `design-previews/v15.0/path-map-start.png` for the map's new action.

## v15.0 — "What now?" finally has an answer: the next stage (2026-12-01)

1. **The finish screen used to end the ladder.** Every laboratory — vision, type, read, brain, memory — showed «مرحله پاک شد» and then offered exactly two things: play the same stage again, or leave. The stage that had just been *unlocked* was named in the card above and then unreachable without walking back to the path map. `StageAdvanceBar` now ends every session with the next stage by name, its pass bar, the one-sentence `StageLadder.delta` explaining why it is harder, a 36-stage progress bar with the six gates ticked, and one primary button that starts it.
2. **The offer is decided in the domain, not on the screen.** `StageLadder.advanceOffer(stage, passed, cleared)` returns `ADVANCE / REPEAT / START_OPEN / MAINTENANCE`, so five screens cannot answer *what now?* five different ways. Practice runs are offered the stage that was **already** open — never one they did not earn — and a cleared 36th stage offers maintenance rather than a 37th that does not exist. Five new tests, including one that sweeps every `cleared` value for all three `passed` states and asserts the offer never names a stage outside 1…36.
3. **A miss is shown, not hidden.** When the bar is not reached the next stage is still printed — named, priced at its bar, and marked `locked` in words as well as colour, with the exact number of accuracy points short. The primary button is disabled and drawn as a hole rather than a dimmed gold button, because "not now" and "not available" are different sentences.
4. **`startOfferedStage(stage)` in all five view models re-checks the unlock** against the state the database just returned, so a stale button cannot start a locked stage; then it prepares the next stage's trials and countdown directly — no trip through the briefing screen.
5. Memory keeps its stage sheet: the bar takes an optional footer slot, so «مرحله‌ها» sits next to «پایان» instead of being replaced.
6. **Evidence:** `design-previews/v15.0/stage-advance.png` (three states: cleared, missed, complete), rendered by `tools/design-preview-gen/render_advance.py`. English labels — Pillow cannot shape Persian on this box, and a preview with broken Persian would be worse evidence than none.

## v14.0 — The Stage: depth as a deliverable, not a garnish (2026-12-01)

1. **`SpatialStage3D` — the maths of a 3-D deck, outside Compose and under test.** Pinhole projection with the camera on +Z, an arc whose cards turn about the camera rather than sliding, depth normalised 0..1 so size / alpha / painter order cannot disagree, a focus weight with a one-card half-life, velocity-projected snapping, semi-implicit spring integration, settle times from ζ and k, an offset-and-delay ladder that stops fanning out at 420 ms, and a guard that refuses ambient oscillation inside Apple's uncomfortable band. 15 tests; one of them asserts that the expressive fast-spatial spring *does* overshoot — which is exactly why opacity here is a monotone function of depth and never a spring output.
2. **The camera is a long lens, and the document says why.** At distance 3.4 a five-card arc hides its outer cards completely behind their inner neighbours; at 7.6 each outer card keeps ~0.20 of a card width of itself visible. "There are five of these" is a legibility requirement, not a matter of taste.
3. **`SpatialDeck3D`** — a deck composable that writes only `graphicsLayer` transform and alpha per frame (compositor-cheap, no layout in the animation path), snaps the deck to the finger while it is down and hands the release velocity to the projection, re-targets from the present value instead of restarting, and collapses to a single frame when `MotionBudget` says the app is measuring. Plus `SpatialTiltCard` (6° cap, attenuated towards the periphery) and a dot rail derived from the same yaw.
4. **`HoloOrbDeck`** — a wireframe globe with one arc of light for the value. Perspective is normalised by the exact limb scale `√(c²−1)/c`, the globe is tipped back 22° so the equator projects as an ellipse instead of collapsing into a ruler across the number, the limb is drawn once so the grid resolves into a solid, and the arc dims to 0.34 behind the sphere but never disappears. Ambient rotation is 24 s per turn (≈0.04 Hz) and freezes under reduced motion or a timed trial.
5. **`SpatialShowcaseScreen` — the stage.** Orb, deck of the five laboratories, and a transition table that is *printed from* `SpatialStage3D.focusTravel` and the theme's motion tokens rather than written by hand. Reached from a new bento entry on home, routed at `ShowcaseRoute`. The orb's value and session count are `DEMO_*` constants, the caption under it says "illustrative value on placeholder sessions", and the screen ends with a boxed `§` boundary — a cropped screenshot of the stage cannot be passed off as a result.
6. **Found and fixed a package-level collision**: two top-level objects named `NexusMotion` in `com.hadaf.core.designsystem.theme` (duration constants and spring specs). The specs are now `NexusSprings`; nine call sites updated.
7. **The stage runs itself and yields.** One card every 3.6 s while untouched, stopped by the first touch, with a `PAUSE / PLAY` chip and `AUTO OFF` under reduced motion or a timed trial. The deck's entrance is staggered by the tested `ladder` (40 ms apart, nothing starting after 420 ms) and is opacity-only, so no card moves once it has been placed.
8. **Evidence**: `design-previews/v14.0/` (deck at rest, deck turned, a five-frame filmstrip of one card step, the orb at two angles), rendered by `tools/design-preview-gen/render_spatial.py`, which mirrors the Kotlin maths line for line. No Compose compiler on the box, so the composables are syntax-checked, not compiled — stated in `docs/SPATIAL_STAGE_V14.md` rather than glossed over.

## v13.5 — Export That Leaves With Its Own Caveat (2026-12-01)

1. **CSV export in settings.** `ProfileExport` was a tested domain object nobody could reach; it now has a panel that builds the file on demand from the stored sessions, copies it to the clipboard (no storage permission, no file picker — the air gap stays intact) and prints how many sessions, characters and lines went out.
2. Practice sessions are excluded from the export, because a CSV that mixes practice with measurement makes every downstream mean wrong. The boundary sentence is written *inside* the file, since an export outlives the app.
3. A five-argument `combine` degraded to the vararg overload and handed the lambda an array; the vault and export flows are now folded into one pair first, with a comment saying why.

## v13.4 — Path Map, and the Fifth Laboratory Finally Appears (2026-12-01)

1. **Path Map tab** in the quest hub: a protocol picker per laboratory, the 36-stage `StageRingDeck` with phase and gate, a `GateSweepDeck` only when `cleared` lands exactly on a gate, and the full 36-row ladder with `✓ / ◎ / ·` marks. Every value comes from the exercise table through `observeAllExercises()`.
2. **MEMORY was missing from most of the UI.** The domain has five laboratories and the shell routes all five, but home, library, settings, the analytics charts, the medallion deck and the repository's composite score each had four `when` arms — so the app could not have compiled, and a memory-only user saw an empty home. All arms are added; MEMORY's composite score is accuracy alone, because it has no d-prime and no Cowan k to lean on.
3. **Stale counts removed**: the home header hard-coded "31 protocols" while the catalog holds 48, and the lab grid printed "7 + 9 + 7 + 8". Both are now computed from `ExerciseId`/`LaboratoryId`.
4. **Bento parity**: with five laboratories the last grid row holds one card; it is padded with an equal-width spacer instead of stretching.

## v13.3 — Memory Trials Draw Their Own Space (2026-12-01)

1. **`MemoryFieldDeck` is now interactive.** It takes `onNodeTap` and resolves a tap to the nearest node using the same geometry that drew the field, so a four-pixel miss still lands on the node the person aimed at.
2. **Sequence trial** runs on the full 5×5 field instead of a row of equally sized boxes: the target cell carries the field's single glow (`PROBED`), the rest stay quiet, and the search space is real rather than implied.
3. **Span trial** gained a `SequenceRibbonDeck` above the token stage — a span is ordered, so it is drawn as time with a moving head, not as a row of dots.
4. **Free recall** gained a `RecallRailDeck` that counts only what has been typed, never what is correct: the app does not know yet.
5. Three previously unshipped decks (`MemoryFieldDeck`, `SequenceRibbonDeck`, `RecallRailDeck`) are now in product screens, and `FieldCaption` labels each one in both languages.

## v13.2 — The Report Page: A Claim Only Where The Archive Can Back It (2026-12-01)

### Engine (`:domain:psychometrics`)
1. New `SessionReport` turns a `ProfileSnapshot` into a document — headline, paragraphs, evidence rows, coverage meter, boundary — instead of leaving the assembly to a screen. Each row carries a **strength** (`ABSENT / ANECDOTE / SPREAD / TREND`), and the document carries a `Coverage` that states how many sessions are behind the claims and how many are required before a slope may be printed at all.
2. A trend whose slope sits inside its own error band is printed in neutral ink with "inside the error band: not a change yet". It is never painted as progress.
3. `formatSigned` prints a real minus and rounds without dangling decimals; nine tests cover coverage gating, the empty archive, rounding and glyph distinctness.

### Design system (`:core:designsystem`)
1. `ProgressReportDeck`: verdict → evidence → limits, with a 70 ms entrance ladder that collapses to zero duration under a measurement or reduced motion, a coverage meter, strength glyphs plus a one-line legend, and the boundary in a boxed footnote — the one sentence that must survive a screenshot.

### Analytics (`:feature:analytics`)
1. `PerformanceCenterScreen` now opens with the report page, assembled from the real archive and the furthest-cleared protocol's ladder position (`observeAllExercises` joined into the existing combine). Nothing on the page is estimated by the screen.

### Verification
1. Gate: **259 / 259** (was 250). Ledger: **36,546 / 100,000** (36.5%), 3,754 tests.
2. Preview: `design-previews/v13.2/progress-report.png` from `tools/design-preview-gen/render_report.py`. Two review passes: the first caught a legend that was missing (four glyphs, no key), a bare "✓" with no word, and a trend painted amber while inside its error band.
3. Honest gaps: English-only preview because Pillow cannot shape Persian here; `stageAdvanced`/`stageHeld` are passed as false because the archive does not record which session cleared a stage.

## v13.1 — Ground-Plane Search Field & Tested Orbit Geometry (2026-12-01)

### Engine (`:domain:psychometrics`)
1. `Orbit3D` now owns the projection the decks draw, with eight invariant tests. The depth sign was inverted everywhere: `scale = c/(c + z2)` made the *front* of the ring the small side, so the orbit was drawn inside-out in every preview since v13.0.
2. New `SearchFieldGeometry`: projects an array onto the same ground plane, decides occlusion by centre coverage (0.85 of the nearer marker's radius), converts screen distance into degrees of visual angle, prices a greedy scan route over the *visible* markers only, and scatters reproducible fields from a seed (`scatter`, `placeTargetAmong`, `tiltForVerticalBudget`).
3. Marker `notched` flag, so a conjunction level is authorable without a second marker shape.

### Design system (`:core:designsystem`)
1. `VisionSearchFieldDeck` / `SearchTrialSurface` / `SearchFieldCaption`: a shape-and-notch search field with a shared ground grid, horizon haze, painter's ordering by depth, and a solved-sample mode. Rule enforced in code: shape is the task, colour is only the answer.
2. `SearchFieldStage` rebuilt on the plane: oriented bars keep their orientation and colour, gain depth-based size, stroke and occlusion, and are dimmed (not deleted) when hidden.
3. Home screen: the recommended protocol's 36-stage path is now an orbit with a gate badge and an honest untouched state.

### Verification
1. Gate: **250 / 250** passing (was 222).
2. Ledger: **35,799 / 100,000** Kotlin lines (35.8%), 3,666 tests.
3. Previews: `design-previews/v13.1/{search-field,search-field-reveal,search-field-solved,search-bars}.png`, regenerated from `tools/design-preview-gen/render_search_field.py`.
4. Honest gaps: no Compose compiler here, so screens are syntax-checked only; the notch is not discriminable on the far row and the generator must not place notched distractors deeper than depth 0.85; no data/sync layer yet.

# HADAF Changelog (ASD-STE100)

## v5.4.0 — Reading the Shape of a Session

Ten modules, all built on the same premise: an average is a summary, and a summary cannot tell a
lapse from a style.

- **ex-Gaussian fit** — the fast body separated from the slow tail, with a lapse probability and a log-density for trial-level flags.
- **Search slope** — pop-out, guided or serial, with an efficiency index bounded 0..1.
- **Effort detection** — long-string, fast-guess share, even-odd consistency and a Glasgow-style effort score; insufficient effort is printed above the score, never used to delete it.
- **Multidimensional IRT** — two-slope items, the 2×2 information matrix and its determinant, and the rule that a profile smaller than its own error is not a profile.
- **Local percentiles** — kernel-smoothed empirical percentile shrunk toward a published reference, refusing to produce a number when neither basis exists.
- **Adherence** — cadence from the person's own four weeks, risk levels, and a return-not-continuation plan.
- **Keystroke dynamics** — digraph latency on the Persian layout, same-finger versus cross-hand, hesitation share kept out of the digraphs.
- **Persian text difficulty** — a stated-coefficient bander that reports its own corpus mismatches instead of hiding them.
- **Switching cost** — mixing and shift costs kept apart, unreliable differences refused, negative costs blamed on block order.
- **Progress narrative** — bad news first, the stage with its bar, the trend with its noise, adherence without moralising, and the transfer boundary always last.

## v5.3.0 — Content as an Instrument, and Three BRAIN Protocols

- **Persian lexical bank** — 150 entries carrying syllables, frequency band and concreteness; every sampler constrained and deterministic per seed.
- **Graded reading corpus** — 18 original passages, three per level, across three genres; questions tagged literal/bridging/inferential and scored by demand; effective reading rate = speed × weighted comprehension; the path alternates texts so none repeats back to back.
- **Sentence bank** — filler stream, intention cues with placement rules, matched inhibition pairs, and grammatical completions; prospective index = hits − false alarms.
- **Three BRAIN protocols** — updating under lures, rule shifting with a badge that changes mid-run, and sustained vigilance where the second-half drop is the measurement. Catalogue 42, ladder follows.
- **Five decision modules** — planner, governor, calibration policy, adaptive bank, person fit, longitudinal trend (see `MEASUREMENT_SPECIFICATION.md` §10).

## v5.2.0 — A Fifth Laboratory, and a Measurement Layer That Can Disagree With the Score

### MEMORY (`:domain:psychometrics`, `:feature:memory`)
1. **Eight protocols, eight constructs**: forward and backward span, paired associates, delayed free recall, event-based prospective memory, implicit sequence learning, pattern memory, running updating — each with its own scoring rule and citation, none pooled with BRAIN's working memory.
2. **A real module**: `:feature:memory` with its own ViewModel, arena (one runner, seven response shapes), telemetry and `MemoryRoute`; `NexusGlyph.MEMORY` (bell and echo) and the `MEMORY_ECHO_BELL` cue.
3. **The Ladder reaches 39 protocols** — 1,404 stages and 234 gates — and every document that quoted 31/1,116/186 was corrected.

### Measurement (`:domain:psychometrics/measurement|calibration|composite|quality|norms|reporting|planner`)
1. **IRT** — 1PL/2PL/3PL curves, Fisher information, EAP estimation on a 61-point grid, maximum-information selection with exposure control, M = 100/SD = 15 reporting scales.
2. **Calibration** — Rasch JMLE with infit/outfit, validated against a synthetic matrix whose difficulties the fit never receives.
3. **Composites** — fluid and language indices with disjoint membership, a reliability floor and propagated standard error.
4. **Session quality** — Theil–Sen fatigue, MAD lapses, anticipation share and speed–accuracy trade; every laboratory now refuses to move the ladder on a run that was not a measurement, while untimed protocols stay usable.
5. **External norms** — standard scores only for the two span protocols that have a published reference, with the caveat printed beside the number.
6. **Reports** — a fixed-sentence composer that puts flags before scores and ends every report with the transfer boundary.
7. **Planner** — a weekly plan built from spaced retrieval, interleaving and rest days.

### Verification
`tools/ladder-check` now discovers and runs every `*Test` class in `domain:psychometrics` (nine suites, 88 tests, Gradle-free). The expansion found `PsychometricsSuiteTest`, seven tests that had been in the repository and never executed.

## v5.1.0 — The 36-Stage Path, and Engines That Are Drawn Rather Than Typed (2026-12-01)

### The Path (`:domain:psychometrics`, `:core:designsystem`, all `:feature:*`)
1. **`StageLadder`**: 36 stages, six phases of six, gates at 6/12/18/24/30/36, strictly sequential unlocking, pass bars ramping `70 → 94` with load `1 → 10`. 39 protocols × 36 = **1,404 stages, 234 gates**. `passBar(stage)` is the single source of the rule; practice never unlocks.
2. **The ladder is enforced everywhere** — VISION, TYPE, READ, BRAIN: stage select, briefing deck (`LaboratoryBriefingDeck(ladderStage, ladderCleared, …)`), outcome card, and Room-persisted `ladderPosition` via `recordStageOutcome`.
3. **The path speaks**: four cues (`STAGE_OPENED` 80 ms, `GATE_SEALED` 150 ms, `STAGE_CLEARED` 190 ms, `STAGE_HELD` 95 ms) measured on a JVM — 3,528 / 6,615 / 8,379 / 4,189 samples, no onset clicks.

### Engine Graphics (`:core:designsystem`, `:feature:vision`, `:feature:brain`)
1. **One instrument language** — `Modifier.fieldChrome(accent, lattice, fixation)` frames the search field, Gabor, MOT, UFOV and cueing fields with the same corner ticks, placement lattice and fixation point.
2. **`gaborPatch`** — a real grating: 15 bars, 4.5 cycles, Gaussian envelope, mid-tone aperture, ring. Replaced seven hard bars.
3. **`VisuospatialMark`** — eight vector marks; `visuospatialCodeFor()` maps both the matrix's ints and the N-back's Greek letters onto them. A glyph resolve to `-1` is now a test failure, not a silent font fallback.
4. **Eriksen flanker** — five vector arrows at identical weight, plus a ringed stop signal; **Stroop** keys carry the hue as a swatch and the label in neutral ink; **dual vigilance** draws ◈ ▲ ● ■ as paths and runs its clock over `presentationDurationMs` with the mask at 22 % (SART's 250/1150).
5. **Density-correct geometry** — UFOV ring, cueing field, Corsi grid and every radius now derive from the canvas; the UFOV ring gained eight spokes so a sector is a place.
6. **Response-time leak removed** — the vigilance stage's accent colour no longer depends on `isCriticalTarget`.

### Verification
`tools/ladder-check`: 22/22 ladder tests on a real Kotlin compiler, Gradle-free. Compose and Room remain build-machine gates; `design-previews/v12.0/` holds five design sheets rendered from the same constants, explicitly labelled as references, not screenshots.

## v5.0.0 — Calibrated Optical Contrast, Zero-Spoiler Psychometrics & 31-Engine Flagship (2026-12-01)

### Psychometric & Cognitive Engine Integrity (`:domain:psychometrics`, `:feature:*`)
1. **Balanced & Shuffled Reading Comprehension Bank**: Rebalanced all 30 bilingual reading questions to uniform answer-key entropy (`{0:7, 1:7, 2:8, 3:8}`) plus runtime Fisher-Yates option permutation (`ComprehensionQuestion.shuffled(rng)`) and localized cognitive-type badges.
2. **Zero-Spoiler Deductive Syllogisms**: Expanded the bilingual syllogism bank to 16 formal arguments (`Barbara`, `Celarent`, `Modus Ponens`, `Modus Tollens`, `Disjunctive`, `Affirming the Consequent`, `Denying the Antecedent`, `Undistributed Middle`, `Illicit Major`), stripped pre-answer validity spoilers from premise strings, and added post-trial formal `rationale` explanations.
3. **Genuine 4-Stage Standardized Baseline Battery**: Replaced placeholder buttons in `StandardizedAssessmentScreen` with 4 real interactive evaluation stages across Peripheral Vision, Executive Rule Switching, Chronometric Typing, and Shuffled Reading Comprehension.
4. **Live Per-Key Typing Telemetry**: Connected `TypeLaboratoryScreen` keystroke capture to real per-character hit/error accuracy and mean Inter-Keystroke Interval (`IKI ms`) heatmaps.

### Optical Color Calibration & Accessibility (`:core:designsystem`)
1. Implemented **NEXUS CORE v5.0** WCAG 2.2 AA/AAA palettes (`#09090B` Obsidian Dark & `#F4EFE6` Warm Editorial Ivory) and `NexusColorMath.optimalOnColor` guaranteeing `5.38:1`–`9.43:1` contrast on every filled button across both themes.
2. Built the 20-glyph `NexusVectorIcon` system, multi-line `PsychometricQuestionOptionCard`, RTL-aware `CustomSlider` (`LayoutDirection.Rtl` support), TalkBack chart `contentDescription` summaries, and `>= 48dp` touch targets across all laboratories.

## v4.0.0 — Flagship Cinematic Scientific Luxury & 6-Layer Transformation (2026-12-01)

### Design System & Brand Identity (`:core:designsystem`, `:app`)
1. Implemented **NEXUS CORE v4.0** dual material systems: **OBSIDIAN** (`#0C0B0A` + Champagne Gold `#D8B572`) and **WARM EDITORIAL IVORY** (`#F5F0E6` + Espresso Ink `#1E1A17` + Burnished Champagne `#B5853B`).
2. Built the 6-layer spatial architecture (`EnvironmentalBackdrop` with API 33+ AGSL `RuntimeShader` and API 26–32 Canvas fallback, `SpatialPanel`, `AdaptiveGlassSurface`, `DynamicLightingSurface`, `PrecisionButton`, `CinematicNavigationBar`, `LaboratoryHeader`, `AnimatedStatusIndicator`, `CustomSlider`, `ContextualControlPanel`, `ExerciseTimer`, `AdaptiveBottomSheet`, `CustomDialog`, `LoadingSequence`, `EmptyStateIllustration`, `AnimatedAchievement`, and `InteractiveTimeline`).
3. Enforced automatic VSYNC timing quarantine (`isChronometricQuarantined = true`) across all active psychometric routes and full `RenderingTier.CHRONOMETRIC_PURE` reduced-motion support.
4. Upgraded adaptive launcher icons (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, and Android 13+ `ic_launcher_monochrome.xml`) to the HADAF Concentric Focal Aperture & Champagne Gold Prism mark.

### Screen-by-Screen Transformation (`:feature:*`)
1. **HOME Command Center (`:feature:home`)**: Redesigned with floating glass header, one-tap Obsidian/Ivory & FA/EN switches, strictly real readiness KPIs (removed synthetic `42%` empty fallback), recommended next protocol spotlight, 2x2 laboratory Bento grid with protocol monograph inspector sheet, and honest zero-session empty state.
2. **ANALYTICS Performance Intelligence (`:feature:analytics`)**: Added touch-scrubbable `InteractiveDataChart` trajectories, 28-day `ConsistencyMatrixChart`, real `QUEST+` `DifficultyHistoryChart`, `LaboratoryComparisonBars`, and localized empty states.
3. **QUEST, Regimen Planner & Monograph Library (`:feature:library`)**: Built 3-tab observatory with `AnimatedAchievement` crests, 4 laboratory expeditions, `CustomSlider` weekly regimen synthesizer, `InteractiveTimeline`, and searchable 31-protocol scientific library with zero raw English leakage in Persian mode.
4. **PROFILE & Sovereign Vault (`:feature:settings`)**: Added persistent observer identity & focus-lab editor (`updateProfileIdentity`), continuous typography scale & acoustic/haptic `CustomSlider` mixers, reduced-motion tier selector, `AES-256-GCM` vault inspector, and `CustomDialog` purge confirmation.
5. **VISION, TYPE, READ & BRAIN Laboratories + Standardized Battery**: Upgraded all 4 studio overviews and briefing decks to `LaboratoryProtocolDeck` and `LaboratoryBriefingDeck` while preserving 100% of all **31 verified protocols**, ORP RSVP, Anti-Skimming Guardrail, Persian ZWNJ normalization, and distinct cognitive arenas.

### Verification & Documentation
1. Expanded `:core:designsystem` unit tests (`DesignSystemMathTest`) to verify WCAG AAA contrast (`> 12:1`), 4-lab pigment distinctness, and bilingual Persian/English formatting across all 39 protocols.
2. Rewrote `/docs` technical specifications in **ASD-STE100 Simplified Technical English**.
