# Verified Laboratory Protocol Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Module:** `:domain:psychometrics` (`ExerciseId`, `HadafScientificCatalog`, `LaboratoryTrialGenerators`)

---

## 1. Protocol Count Verification

HADAF v4.0.0 implements **31 playable psychometric protocols** across four laboratories (`7 + 9 + 7 + 8 = 31`).

> **NOTE:** In LAB 04 (`BRAIN`), protocol `BRAIN_INHIBITORY_CONTROL` unifies three classical conflict-inhibition paradigms (**Go/No-Go**, **Eriksen Flanker**, and **Stroop Color-Word**) inside one adaptive protocol (`ExerciseId.entries.size == 31`).

---

## 2. LAB 01 — VISION (7 Protocols)

1. **`VISION_VISUAL_SEARCH`** — Treisman Conjunction Visual Search (`45°` target orientation among distractors).
2. **`VISION_MOT`** — Pylyshyn Multiple Object Tracking (memorize and track moving target spheres).
3. **`VISION_DISCRIMINATION`** — Fine Orientation & Gabor Tilt Discrimination (`±°` threshold comparison).
4. **`VISION_PERIPHERAL_UFOV`** — Useful Field of View (central fixation lock + 8-meridian peripheral target localization).
5. **`VISION_PATTERN_RECOGNITION`** — Rapid Visual Matrix Pattern Completion (`3x3` rule induction).
6. **`VISION_ATTENTION_SWITCHING`** — Posner Endogenous/Exogenous Spatial Cueing (valid vs. invalid cue RT cost).
7. **`VISION_SEQUENCE_RECALL`** — Corsi Visuospatial Block Tapping (forward and reverse spatial span).

---

## 3. LAB 02 — TYPE (9 Protocols)

1. **`TYPE_PRECISION_ACCURACY`** — Zero-Error Precision Typing (strict line reset on error).
2. **`TYPE_CHRONOMETRIC_SPRINT`** — Timed Net-WPM & Inter-Key Interval (`IKI`) Sprint.
3. **`TYPE_WEAK_DIGRAPH`** — Adaptive Slowest-Digraph Transition Remediation.
4. **`TYPE_METRONOMIC_RHYTHM`** — Paced Isochronous Cadence Typing (variance minimization).
5. **`TYPE_BLIND_MASKED`** — Masked Proprioceptive Touch-Typing.
6. **`TYPE_LEXICAL_FLUENCY`** — High-Frequency Bilingual Lexical Burst Typing.
7. **`TYPE_SYNTACTIC_ORTHOGRAPHY`** — Persian Half-Space (`ZWNJ` / `\u200C`) and Punctuation Mastery.
8. **`TYPE_ERROR_RECOVERY`** — Controlled Backspace Error-Detection and Clean Recovery.
9. **`TYPE_CUSTOM_CORPUS`** — User-Supplied Sovereign Offline Text Practice.

---

## 4. LAB 03 — READ (7 Protocols)

1. **`READ_PACED_CONTROLLED`** — Guided Saccadic Word-Window Spotlight Reading.
2. **`READ_DEEP_COMPREHENSION`** — Analytical & Inferential Comprehension Verification.
3. **`READ_IMMEDIATE_DELAYED_RECALL`** — Passage Reading with Delayed Keyword Cued Recall.
4. **`READ_DISTRACTOR_RESILIENT`** — Focal Reading under Peripheral Visual Distractor Load.
5. **`READ_RSVP_ORP`** — Rapid Serial Visual Presentation with Optimal Recognition Point (`ORP`) Focal Highlighting.
6. **`READ_ADAPTIVE_PACE`** — Live User-Governed `+ / −` WPM Pacing with Comprehension Gate.
7. **`READ_LONG_TERM_RETENTION`** — Multi-Concept Relational Retention Verification.

> **CAUTION:** Every LAB 03 session enforces the **Anti-Skimming Guardrail** (`Effective Reading Rate = Raw WPM × Comprehension`). If comprehension falls below `70%`, `QUEST+` blocks WPM progression.

---

## 5. LAB 04 — BRAIN (8 Protocols)

1. **`BRAIN_DUAL_N_BACK`** — Simultaneous `3x3` Visuospatial + Symbolic Dual N-Back (`N = 1..4`).
2. **`BRAIN_INHIBITORY_CONTROL`** — Unified Response Inhibition & Conflict Control (**Go/No-Go** no-tap trials, **Eriksen Flanker** `<< > <<` trials, and **Stroop** ink-color conflict trials).
3. **`BRAIN_TASK_SWITCHING`** — Monsell Executive Rule Switching (Parity `Even/Odd` vs. Magnitude `<5 / >5` switch cost).
4. **`BRAIN_SEQUENCE_SPAN`** — Forward & Reverse Working-Memory Digit/Symbol Span (Cowan's $K$).
5. **`BRAIN_DEDUCTIVE_RELATIONAL`** — Categorical & Relational Deductive Syllogism Verification.
6. **`BRAIN_FLUID_PATTERN`** — Quantitative Rule Induction & Progression Completion.
7. **`BRAIN_MENTAL_ARITHMETIC`** — Chained Multi-Step Mental Arithmetic under Time Pressure.
8. **`BRAIN_SUSTAINED_DIVIDED`** — Conjunction Sustained & Divided Vigilance (`◈` + Even Digit target detection).

## LAB 05 — MEMORY (8 protocols)

Five laboratories, 39 protocols. MEMORY is deliberately not a second BRAIN: BRAIN measures holding
and manipulating what is live, MEMORY measures what survives — after a delay, across a binding, as
an intention, or without awareness.

| # | Protocol | Construct | Primary metric | Scoring rule | Source |
|---|---|---|---|---|---|
| 1 | Verbal Forward Span | Verbal short-term | Span (items) | WAIS staircase: two trials per level, discontinue on two failures, span = highest passed level | Miller (1956); Wechsler (2008) |
| 2 | Verbal Backward Span | Verbal working memory | Span (items) | Same staircase, separate distribution; never pooled with forward | Baddeley (2012) |
| 3 | Paired Associates | Associative binding | Recall proportion | Proportion of cued pairs produced; list length never multiplies into the score | Nairne (2002) |
| 4 | Delayed Free Recall | Episodic recall | Recall proportion + serial-position curve | Intrusions subtracted, primacy/middle/recency binned separately | Murdock (1962) |
| 5 | Prospective Memory | Prospective intention | Calibrated hit | A hit counts only with ≤1 false alarm across the filler stream | Einstein & McDaniel (1990) |
| 6 | Implicit Sequence Learning | Implicit learning | RT index | (random − structured) / random, with its own standard error | Nissen & Bullemer (1987) |
| 7 | Pattern Memory | Visuospatial short-term | Accuracy | Hits minus misses minus intrusions over the rebuilt grid | Baddeley (2012) |
| 8 | Running Memory Updating | Updating | Accuracy | Probe-in-window decisions over a fixed window | Baddeley (2012) |

**Reporting boundary.** Only the two span protocols have a published reference distribution
(Wechsler 2008); they are the only two that show a standard score, and the caveat "external sample,
not a local norm" is printed next to it. Every other MEMORY metric is a raw score against the stage
bar.

**Overlap with BRAIN.** Running updating is the one construct that sits near the dual N-back. The
report never pools them, and the catalogue says so in the protocol's own limitation line.
