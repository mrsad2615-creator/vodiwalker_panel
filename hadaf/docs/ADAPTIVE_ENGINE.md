# Adaptive engine

The engine chooses the difficulty of the next session. It is a small deterministic rule set. There is
no model, no learned weights, and no randomness in the decision. Given the same evidence and the same
current level, it always returns the same level and the same rule id.

## Inputs

`SessionEvidence` carries: exercise id, difficulty, accuracy, median response time, valid trials,
excluded trials, completion ratio, and start time. Evidence older than the current level is ignored,
because a level change invalidates the comparison.

## Rules, in evaluation order

| Rule | Condition | Result |
| --- | --- | --- |
| R0 insufficient data | fewer than two sessions at this level, or any session with fewer than 10 valid trials | hold |
| R5 fatigue | latest exclusion rate > 25 % and completion < 80 % | level − 1, suggest rest |
| R4 struggle | latest accuracy < 60 % | level − 1 |
| R2 mastery | the two most recent sessions both: accuracy ≥ 85 %, exclusion ≤ 25 %, completion ≥ 80 %, ≥ 10 valid trials | level + 1 |
| R6 unstable | exactly one of the last two sessions qualifies | hold |
| R1 learning | neither qualifies, and both are above 60 % | hold |

The order matters: fatigue is checked before accuracy, because a session that was abandoned for
external reasons must not be read as a drop in ability.

## Invariants

- The level moves by at most one step per decision.
- The level stays inside `1..maxLevel`.
- Every decision stores its `ruleId`, an English summary, a Persian summary, and a confidence value.
- A decision with insufficient data changes nothing and is still stored, so the history shows that the
  engine looked and declined to act.

## Worked examples

**Raise.** Level 2. Sessions, newest first: accuracy 92 % (20 valid, 1 excluded, completed), accuracy
90 % (identical). Both qualify, so R2 applies, level becomes 3, rule `R2-raise-mastery`, confidence
high.

**Hold after one good session.** Level 2. Newest 95 %, previous 75 %. Only one qualifies, so R6
applies and the level stays at 2. This is the rule that stops a lucky session from inflating the
difficulty.

**Lower.** Level 2. Newest accuracy 45 %. R4 applies before R2 is considered, level becomes 1.

**Rest.** Level 3. Newest session: 6 valid trials, 8 excluded, completion 50 %. R5 applies, level
becomes 2, and the decision carries a rest suggestion.

**Speed is not a gate.** A session with a 180 ms median response time and 70 % accuracy holds. Speed
alone never advances a user, because a speed-first rule rewards guessing.

## Where the decision is applied

`TrialRunner` reads the last decision before the first stimulus and uses its level. The decided level
is shown in the session header, and the full explanation is available on the results screen under
"why this level".

## What the engine does not do

- It does not predict performance.
- It does not schedule future sessions, apart from the rest suggestion.
- It does not adapt within a session. The level is fixed for the whole run, so every trial in one
  session is comparable.
