# UX instrumentation — how each section is judged

Owner's rule for v16.1: **«همه بخشها باید سنجیده بشن»** — every section must be measured. This
document is the contract: one section, one question, one number, one place it is stored. A section
that cannot answer its question is a section that has not shipped, whatever it looks like.

## Where the numbers live

- Table `ux_events` (schema v4, `core/database/.../entity/HadafEntities.kt`): `event_id`,
  `profile_id`, `event_name`, `section`, `epoch_day`, `numeric_value`, `created_at_epoch_ms`.
- Vocabulary: `UxInstrumentation.Event` — a closed enum. An event name that is not in the enum is
  refused by the DAO caller, so a typo cannot invent a metric. Tested (`UxInstrumentationTest`).
- Retention: rows older than 90 days may be pruned (`pruneUxEventsBefore`). The log is a diagnostic,
  not an archive.
- **Nothing leaves the device.** The manifest holds no `INTERNET` permission (asserted on the settings
  screen), so there is no path for this table to travel except the clipboard.

### What is deliberately not logged

No keystrokes, no typed text, no passage text, no mouse traces, no per-trial reaction times inside the
log (those live in the append-only scientific ledger, where they belong), no identifier that leaves
this app. A log fine enough to reconstruct a session is surveillance wearing a lab coat.

## Section by section

| Section | The question it must answer | Events | The number (and its honest limit) |
| --- | --- | --- | --- |
| **Onboarding** | Does a new person reach their first measured session without help? | `onboarding_step`, `onboarding_finished` | Completion rate to `onboarding_finished`; steps dropped on. Limit: no cohort yet — with one local profile this is a self-check, not a funnel. |
| **Home** | Does home answer "what do I do now"? | `home_shown`, `today_action_tapped`, `time_to_first_trial` | **Median seconds from home visible to first trial started.** Target: under 60 s. Secondary: share of sessions started from the today-card rather than from a laboratory. |
| **Arena (all five laboratories)** | Can a run be finished, and is it obvious whether it counted? | `session_started`, `session_finished`, `session_as_practice`, `session_stopped_early` | Completion rate = finished ÷ started, and the **median elapsed time before an early stop** — a stop at four seconds and a stop at four minutes are different findings. Practice runs are counted separately because they are not measurements. |
| **Journey (36-stage path)** | Does the path lead to a start, or just to admiration? | `journey_opened` | Taps per open; the ratio is the only honest way to tell a map from a poster. |
| **Analytics** | Is a claim on this screen reproducible from the data? | `analytics_opened`, `report_viewed` | Opens per week, and which report version was on screen when a person looked — a number whose presentation is unknown is not comparable to last month's. |
| **Library / planner** | Can a protocol be found without knowing its name? | `library_searched`, `library_protocol_opened` | Search-to-open rate; zero-result searches are the actionable half. |
| **Settings** | Do changes get made, and is the reminder actually chosen by the person? | `settings_opened`, `theme_toggled`, `font_scale_changed`, `haptics_toggled`, `reminder_toggled`, `reminder_window_changed` | Settings opened → any control changed. Reminder: how many people turned it on, and how many then edited the window (an edited window is the evidence the default was wrong). |
| **Reminder delivery** | Does reminding help, or is it noise? | `reminder_fired` | Sessions begun within the window after a fire, against days with no reminder. **No claim is made until both arms have at least six days** — the same gate `SessionReport` uses. |

## Reading rules

1. **Small n is printed, not rounded away.** Below six observations the screen says how many there
   are instead of drawing a trend (`GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND`).
2. **A missing value is not a zero.** "No data" is drawn as `—` with the ring pulled to the centre
   (v16.0 radar contract), never as 0 %.
3. **Practice never enters a measurement.** `session_as_practice` is a separate event, and the
   dashboard arithmetic excludes those sessions by `isPractice`.
4. **One number per section.** A section with five KPIs has chosen none.

## Status

**v16.1** shipped the table, the vocabulary, the DAO aggregates, the on/off switch, and the schema.

**v16.2** turned the plumbing into measurements that actually exist:

- `UxRecorder` (`core/database/analytics/`) is the only writer, and it refuses to write when the
  switch is off.
- Emissions now exist for every section: `home_shown` / `today_action_tapped` (home), `session_started`
  at the end of every countdown, `session_finished` / `session_as_practice` on the single commit path
  shared by all five laboratories, `journey_opened` / `library_searched` / `library_protocol_opened`
  (path map + library, with the search length as the value), `analytics_opened` / `settings_opened`,
  `reminder_toggled` / `reminder_window_changed`, and `reminder_fired` **only when a notification was
  really posted**.
- `time_to_first_trial` is measured in-process: home records the moment it is shown, the first arena
  of that visit records the delta. If the process restarted, the measurement is skipped rather than
  invented.
- `UxReporter` reads the log back as one number per section and the analytics screen prints each one
  with its `n`, refusing a verdict below six observations.

Everything above is verified by `tools/android-check/run.sh` (symbols, enums, delimiters, named
arguments) — not by a compiler, because there is no Android SDK on this box. That limitation is the
reason the checker exists, and it is stated here rather than hidden.

**Honesty note:** with no server and one local profile, every number in this document is a
*self-measurement*. It can tell a single person whether their own week got easier to start. It cannot
produce a cohort comparison, and nothing here should be quoted as one.

## Status v16.3

The last two sections that had a vocabulary but no data now have both:

- **Assessment** — `assessment_opened` when the battery screen appears, `assessment_finished` when a
  battery is committed (value 1 = baseline, 0 = independent re-test), and a read-out row in analytics.
- **Onboarding** — `onboarding_step` (value 0 = the screen was seen) and `onboarding_finished`. The
  difference between the two counts is the only funnel this product has, and it is now a fact.
- **Early stops** — `session_stopped_early` carries the elapsed milliseconds of the run. A stop after
  four seconds and a stop after four minutes are different findings, and only one of them is about a
  protocol being too long.
- **Reminder lift, both arms** — `UxReporter` now computes *sessions per reminded day ÷ sessions per
  quiet day* from the log itself, and refuses to mark it claimable until each arm has six days. It is
  printed as ×1.00-style ratio, never as an effect size, because a window the person chose is not a
  randomised trial.
