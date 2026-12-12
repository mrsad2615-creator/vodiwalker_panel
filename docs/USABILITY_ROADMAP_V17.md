# Roadmap v17 — every section measured, in the order the owner asked for

Input: the v16.0 usability review (`docs/USABILITY_REVIEW_V16.md`) and the owner's four answers.
The answers change the thesis of the product from *"measure yourself"* to *"reach your goal, and be
measured honestly while you do it"*:

1. Primary user: «فقط میخوام به هدفهام برسم» — goal attainment, not a persona.
2. Wave order: «همه بخشها باید سنجیده بشن» — no single-section wave; every surface gets a
   measurement and a verdict.
3. Gamification: approved, with the engineering guardrails in `Momentum`.
4. Reminders: approved, local, opt-in, window chosen by the person.

## What the owner's answers supersede

The v16.0 review refused XP, leagues and streaks on evidence grounds (SDT compliance metrics,
feature-richness saturation, Hamari on participation badges). Those findings still explain the *design*
of what shipped — badges mark real milestones, XP is paid per event, the league is personal — but they
are no longer policy. The document keeps them as rationale; this roadmap keeps the guardrails.

Two guardrails are non-negotiable because they protect the measurement, not the owner's preference:

- **XP is paid for events, never magnitudes** (`Momentum.awardFor`). An accuracy that pays is not an
  accuracy.
- **Practice pays nothing, by definition** (`Momentum.XP_PRACTICE = 0`).

## Sections, their measurement, and their verdict

A verdict is one of: **shipped** (built and tested this wave), **instrumented** (the events exist;
the read-out needs a week of data), or **open** (known gap, named, not hidden).

| Section | Measurement (see `docs/UX_INSTRUMENTATION.md`) | v16.1 verdict |
| --- | --- | --- |
| **Home** | median time home → first trial; sessions started from the today-card | **shipped** — `TodayCard` prints the chosen protocol, its stage, its length, a 60-second promise and the reason; week pace, XP, badges and the personal league sit directly under it. |
| **Arena** | completion rate; practice vs scored split; early stops | **shipped** — the HUD prints «جلسهٔ سنجیده» or «تمرین آزاد … صفر امتیاز» *before* the run, and the memory arena now has the 48 dp stop the other four already had. |
| **Journey (36-stage path)** | taps per open | **shipped** — `journey_opened` fires when the map tab opens and when its start button launches the named protocol; the analytics reading prints the count with its n. |
| **Analytics** | opens per week; which report version was seen | **shipped** — plus the new «سنجهٔ بخشها» card, which is the read-out for every section: one number, its n, and "too few" below six. |
| **Assessment** | completion of the baseline | **shipped** — the today-card offers the calibration *instead of* a protocol until the baseline exists (an accuracy with no reference score is a number without a denominator), and both events are recorded and read back in analytics. |
| **Library / planner** | search-to-open; zero-result searches | **shipped** — every protocol open records whether it followed a search, and how long the query was. |
| **Settings** | opened → changed; reminder on/off and window edits | **shipped** — reminder panel (hours, weekdays, off by default), measurement-log switch, both local. |
| **Reminder delivery** | sessions after a fire vs days without | **shipped** — `AlarmManager` arms exactly one local alarm; the receiver re-asks the policy at fire time, posts at most one notification, records the delivery only if it was really posted, and re-arms. The settings screen prints the next allowed moment or the reason there is none. |

## Why the reminder is arithmetic rather than an alarm

`ReminderPolicy.next` scans forward day by day and returns the next *allowed* moment, or nothing. It
refuses when the week is already complete (reminding someone who has finished teaches them to ignore
reminders), when the day is a rest day (the plan says rest), when the window has already passed today,
when a timed trial is on screen (a banner over a chronometric task is a distractor with a measurable
cost), and beyond six reminders a week. The returned date is shown to the person, because a date is
more useful than a boolean.

## Why the league is personal, and says so

There is no server (the manifest holds no network permission), so a social league is impossible
without lying. `Momentum.personalLeague` compares this week's XP with the **median** of at least three
previous weeks — median because one heroic week should not make every ordinary week look like failure.
The card prints «بدون سرور، بدون بازیکن دیگر» / "No server, no other players", and a quiet week is
described as quiet, not as failure (tested: no guilt words in either language).

## Ordered next steps (v17)

1. ~~Read-out for the sections~~ — shipped in v16.2 as the analytics «سنجهٔ بخشها» card.
2. ~~XP receipt per session~~ — shipped in v16.2: the post-session bar prints `scored session +20 ·
   open stage +8 · stage cleared +30 · gate +60 — total`, generated from the same call that pays it.
3. ~~Reminder delivery~~ — shipped in v16.2: one alarm, one notification, re-armed, re-checked.
4. ~~Assessment loop~~ — shipped in v16.3, including its measurement.
5. **Badge audit after four weeks**: Hamari's finding is that badges decay into noise. The strip now
   shows the newest three rather than the first three, so an old badge has to keep earning its place
   against newer ones; a badge that has not been *earned* by anyone in four weeks still gets deleted.
6. ~~Onboarding measurement~~ — shipped in v16.3: seen and finished are both recorded, so the funnel
   has data from the next first-run onward.
7. **A shortcut for the fourth-minute stop**: the early-stop elapsed time will say whether protocols
   are too long. Do not act on it before there are six stops to look at.

## Explicit non-goals

- No cloud sync, no accounts, no telemetry upload — the air gap is the product.
- No streaks as loss aversion: `activeDayStreak` stays a count of days trained, never a thing that can
  be "lost", and no freeze/repair mechanic.
- No leaderboards, no brain-age, no composite "IQ" — the ladder is the only map of ability.
