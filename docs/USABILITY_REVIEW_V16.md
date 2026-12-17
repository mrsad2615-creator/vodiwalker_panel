# Usability review v16 — what each section should actually do

**Kind of document:** expert heuristic evaluation, not user testing.
**Method:** every screen was read against five lenses, and each finding carries a severity on
Nielsen's 0–4 scale (0 not a problem · 1 cosmetic · 2 minor · 3 major · 4 catastrophe).

| Lens | What it asks | Source |
| --- | --- | --- |
| Nielsen's 10 heuristics | Is state visible, is language the user's, can they get out, is memory spared? | NN/g, *10 Usability Heuristics* (1994, rev. 2024) |
| Self-determination theory | Does the app support **autonomy** (my goals), **competence** (calibrated feedback), **relatedness**? | Deci & Ryan 2000; Stancu et al. 2022 (DCE, N=719); Front. Psychol. 2025 feature-richness study |
| Dashboard hierarchy | Can one number be named in five seconds? Is secondary data behind a click? | Few, *Information Dashboard Design* (2006); Toptal 2025 |
| Uncertainty | Is measurement uncertainty shown, or does a point read as a fact? | Wilke, *Fundamentals of Data Visualization*; Hullman; EU DataViz guide |
| Accessibility | 24 dp targets, focus visible, not obscured, nothing by colour alone | WCAG 2.2 (2.5.8, 2.4.11–13, 1.4.1); Deque, native-mobile reading |
| Onboarding | First real win inside 60 s, progressive disclosure, empty states that teach | Eleken 2026; UserOnboarding.academy; Height/Slack patterns |

**Limitation, stated up front.** This is one expert's reading of the code and of three preview
renders; there are no users in the loop and no running build on this machine. Research on heuristic
evaluation finds roughly a third of flagged items are not real problems when validated
(UXtweak 2025). Everything below is therefore a **hypothesis with a severity**, to be confirmed by
five think-aloud sessions or, failing that, by instrumenting the flows.

---

## 1. The one-sentence diagnosis

> The instrument is more honest and deeper than its competitors, but **the app never answers "what do
> I do in the next sixty seconds?"** — five screens answer *data* questions, and the person holding
> the phone is asking a *decision* question.

Everything in wave 1 and 2 follows from that sentence. It is also the reason the previous rounds felt
like adding rooms to a house with no front door.

---

## 2. Section-by-section

### 2.1 Home (`HomeNexusHubScreen`)

**Now:** command header (greeting + protocol count + theme switch) → readiness bento → 36-stage orbit
panel → "The Stage" entry → five laboratory cards → assessment + daily plan → recent sessions →
honesty footer. Twelve-plus scroll stops, all styled with equal weight.

**What a user needs here:** *what is today's one thing, and why that one?* — then everything else.

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| H1 | No single focal number or action. The header is greeting + brand; the first *actionable* thing is below a bento. Fails Few's five-second test. | 3 | One "today" card, top-left, that names **one** protocol, its stage, and a 60-second promise ("۲ دقیقه · مرحلهٔ تثبیت ۲"). |
| H2 | The 36-stage orbit and the readiness bento both claim "the most important number". | 3 | The orbit becomes the *path* tab's hero; home keeps a one-line path summary ("۷ از ۳۶ · فاز تثبیت"). |
| H3 | Five laboratory cards are navigation, not information — they occupy the most expensive real estate. | 2 | Collapse to a 2-line rail ("آزمایشگاهها") with the focus laboratory expanded. |
| H4 | Recent sessions are listed with outcome but not *why* — tapping does nothing. | 3 | Row → session detail (wave 2). |
| H5 | No "come back" mechanism: no reminder, no anchor to a chosen time. | 3 | Local-only reminder, opt-in, anchored to a window chosen in onboarding. |

### 2.2 Laboratories (vision / type / read / brain / memory)

**Now:** overview → briefing (stage rail, difficulty, practice/scored) → countdown → arena → telemetry
(outcome + adaptation card + `StageAdvanceBar`). This is the strongest flow in the app.

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| L1 | The briefing screen explains the *stage* but not *what to do with the body* — no cue about posture, distance, or "stop if you feel unwell", which matters for a visual/search task. | 2 | One-line pre-flight, one line of safety, both dismissible after three runs. |
| L2 | Practice and scored runs look alike until the outcome card. | 3 | Persistent chip in the arena: «تمرین — چیزی قفل نمیشود». |
| L3 | The arena has no visible progress ("trial 4 of 20") in some laboratories. | 2 | A 40 px progress line, no numbers. |
| L4 | Abort is a gesture/back; no explicit «توقف» with confirmation of what happens to the data. | 3 | Visible stop + consequence sentence ("این جلسه ذخیره نمیشود"). |
| L5 | Telemetry ends with the advance bar (good) but the *adaptation* card asks the person to govern an algorithm — autonomy theatre for a non-expert. | 2 | Keep inspect/accept, move override behind "چرا این سطح؟". |
| L6 | Memory's span is a level, not a percentage, but the screen still prints a % bar above it. | 2 | Bar replaced by a span ladder for span protocols. |

### 2.3 Analytics (`PerformanceCenterScreen`)

**Now:** archive count → domain filter → battery CTA → peak/mean/median tiles → composite trajectory →
accuracy distribution → RT distribution → balance radar → benchmark → ledger.

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| A1 | **Fixed this round:** the radar was hard-wired to four domains, so the fifth laboratory was computed and then silently dropped; domains with no sessions were painted at a 12 % floor. | 4 → fixed | Five axes from `LaboratoryId.entries`; absent = hollow marker at the centre; caption names the labs with no data. |
| A2 | Tiles show point estimates with no n and no uncertainty. A 78 % on 12 trials and a 78 % on 120 trials look identical. | 3 | Each tile carries n and a range; below six sessions print "دادهٔ کافی نیست" instead of a number (the report deck already has `Strength.ABSENT`). |
| A3 | The trend chart has no band, so a slope inside its own error reads as a rise. | 3 | Band from the existing `LongitudinalTrend` maths; a slope inside the band prints neutral (already implemented in the report). |
| A4 | The ledger is read-only and untappable — the "why" of an anomaly is unreachable. | 3 | Tap a row → detail: stage, bar, trials, quality gate, adaptation decision. |
| A5 | Composite trajectory mixes laboratories without saying so. | 2 | Label per point or restrict to one domain at a time. |

### 2.4 Assessment (`StandardizedAssessmentScreen`)

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| S1 | The battery's relationship to the training ladders is unexplained — is a battery score a stage clear? | 3 | One paragraph + explicit "این باتری هیچ مرحلهای را باز نمیکند". |
| S2 | Result screen reuses training vocabulary (pass/fail) for a norm-referenced battery. | 3 | Separate vocabulary: «نمرهٔ استاندارد · صدک · دامنهٔ اطمینان», never «پاس شد». |
| S3 | No way to compare two battery sittings over time. | 2 | Small comparison table once two sittings exist. |

### 2.5 Library & planner (`ScientificLibraryAndPlannerScreen`, 4 tabs)

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| P1 | Quest missions list "5 sessions per laboratory" as a fixed target that nobody chose. | 2 | Target comes from the plan or from onboarding's goal preset. |
| P2 | **Fixed earlier:** path map discarded its protocol when launching a laboratory. | 4 → fixed | Route arg + start panel (v15.1). |
| P3 | Weekly planner sets days but never shows *what happens if I miss a day*. | 2 | Recovery rule stated once ("یک روز از دست رفته، مسیر را قفل نمیکند"). |
| P4 | The scientific corpus is a long list with no search, no filter by evidence tier, no "read this next". | 3 | Search + tier chips + "next 10 minutes of reading" suggestion. |
| P5 | Four tabs, no persistent context: switching tabs resets the selected laboratory. | 2 | Hoist `selectedFocus` above the tab switch. |

### 2.6 Settings (`DataSovereigntySettingsScreen`)

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| T1 | Eleven panels in one scroll; the air-gap claim, the vault, the export and the wipe all look equally urgent. | 3 | Three groups: «داده» (vault/export/wipe), «ظاهر و دسترسپذیری», «درباره و محدودیتها». |
| T2 | No search. A person looking for "reduced motion" scrolls past the vault. | 2 | Search field over panel titles and row labels. |
| T3 | No import path: you can export CSV but not restore a vault on a new device (backup manager exists in the database module). | 3 | Restore flow, or state plainly that export is one-way. |
| T4 | Destructive wipe is one panel among many; its confirmation is not described in this review's reading of the code. | 3 | Two-step, typed confirmation, explicit list of what is deleted. |

### 2.7 The Stage (`SpatialShowcaseScreen`)

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| G1 | It is the most beautiful screen and the least connected: demo values, no route back into a real session. | 2 | End the tour with "این مرحله را واقعاً اجرا کن" → lab at the real frontier stage. |
| G2 | Auto-tour is on by default with no memory of being switched off. | 2 | Remember the choice; respect reduced motion (already does). |

### 2.8 Cross-cutting

| # | Finding | Sev | Fix |
| --- | --- | --- | --- |
| X1 | Touch targets: several 36 dp controls (back chips, deck dots, chips) are below the 48 dp Android guideline and only just above WCAG 2.2's 24 dp floor. | 3 | Enforce 48 dp *touch* bounds with padding while keeping 36 dp visuals. |
| X2 | The card deck now takes keys; nothing else in the app has a key or D-pad path. | 3 | Global focus order + visible focus ring (WCAG 2.4.11/2.4.13) on every interactive surface. |
| X3 | Colour is sometimes the only carrier (mint vs crimson verdicts; radar dots). | 2 | Glyph or word beside every colour verdict (the report deck already does `✓ / ◎ / ·`). |
| X4 | No haptic confirmation on trial commit, despite haptics being a stored preference. | 2 | Wire `SynestheticAudioHaptics` to commit/reject events. |
| X5 | No localisation of numbers in some tables (Persian digits missing in several injected strings). | 2 | Route all numerals through `NexusFormat`. |
| X6 | Empty, loading and error states exist for the home and the ledger but not consistently elsewhere. | 2 | One `EmptyStateDeck` component: what belongs here, why it is empty, one action. |

---

## 3. What the research says about the obvious temptation

The three biggest cognitive-training apps all do the same four things, and the app currently does
none of them: **streaks, XP/levels, daily quests, social comparison.** The evidence on each is
mixed-to-negative for a *measurement* product:

- **Streaks** work as an early habit mechanic, then become loss aversion: users end up protecting the
  number rather than training, and they need freezes and repairs to survive (Lifecycle Architect 2026;
  Ludaxis 2026). For an instrument whose value is the honesty of its measurements, an incentive to
  "do something, anything, before midnight" is an incentive to pollute the data.
- **Feature richness saturates.** A 2025 *Frontiers in Psychology* study found a **medium**-feature
  fitness app beat both the low- and the **high**-feature versions (+38 % vs low, and +19 % over
  high): past a threshold, added mechanics tax attention and weaken perceived competence.
- **Social comparison is the one SDT need this app cannot meet honestly** — it is air-gapped by
  design.
- **Rewards must be calibrated to real behaviour.** Badges that fire on participation ("opened the
  app") degrade into noise within weeks (Hamari 2017).

**Therefore the branch we take:** mastery signals instead of engagement signals. Locked stages that
open by *measured* accuracy, a stage ladder as the identity ("من در تثبیت هستم"), and one honest
milestone per 2–4 weeks (a gate cleared, a battery sitting compared). This is what
`StageAdvanceBar` already does; the work is to make it the visual language of the whole app.

### Anti-features (explicitly refused)

| Refused | Why |
| --- | --- |
| XP, coins, leagues, leaderboards | Compliance metrics damage autonomy (SDT); social comparison is impossible offline and dishonest for a measurement tool. |
| Streak with loss aversion | Creates a nightly incentive to record noise. If a streak ever appears, it must count *scored sessions at the frontier*, not opens. |
| "Brain age" or a single IQ-like number | The composite already refuses to be an IQ score; a brain age would undo that in one line of copy. |
| Auto-adaptation without telling the person | The grey-box card exists precisely so this cannot happen. |
| Progress bars that advance on opening a screen | Documented noise (Hamari 2017); the app already refuses it. |

---

## 4. Waves

**Wave 0 — done this round.** The radar now draws every laboratory, absent domains are absent, the
caption names them.

**Wave 1 — "today" (the front door).** One `TodayCard` with one protocol + stage + 60-second promise;
home recomposed to 5-second hierarchy; reminder (opt-in, local, anchored); practice/scored chip in the
arena; visible stop with consequence. *Acceptance:* a stranger can name today's action in five
seconds; the app can be used for a week without opening any other tab.

**Wave 2 — "why" (the drill-down).** Session detail screen; tiles carry n and a range; trend band from
`LongitudinalTrend`; ledger rows tappable; battery vocabulary separated from training vocabulary.
*Acceptance:* every number on screen can be traced, in at most two taps, to the trials that produced
it.

**Wave 3 — "mine" (autonomy and access).** Onboarding captures a *reason* and a time window as three
presets; plan derives from them; settings grouped and searchable; 48 dp touch bounds; focus ring
everywhere; import/restore or an explicit one-way statement.

---

## 5. Open questions for the owner

These change the order of the waves, so they are asked rather than assumed:

1. **Who is the primary user** — a working adult protecting attention, a student preparing for an
   exam, a clinician/researcher using it as an instrument, or cognitive rehabilitation? The home
   hierarchy and the tone of every sentence depend on it.
2. **Wave order** — today-front-door, drill-down, or autonomy/access first?
3. **Gamification stance** — keep the refusal (mastery only), allow a light streak with forgiveness,
   or open it up?
4. **Reminders** — is a local notification acceptable in an air-gapped app?
