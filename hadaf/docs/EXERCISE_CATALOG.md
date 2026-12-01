# Exercise catalog

Nineteen exercises in four laboratories. Each row names what the task asks of the user, what the
application measures, and the evidence level attached to the claim.

## VISION

| Id | Task | Measured | Level |
| --- | --- | --- | --- |
| `vision.search` | find a target among distractors of varying set size | median RT per set size, error rate, search slope | E1 task, E4 broad attention |
| `vision.peripheral` | detect a target at eccentricity while fixating centre | detection rate, RT, eccentricity threshold | E1 task, E4 reading speed |
| `vision.change` | spot a change between two alternating frames | accuracy, RT, change-blindness rate | E1 task |
| `vision.track` | track several moving dots among identical ones | tracking span, accuracy, RT | E1 task, E3 working memory |
| `vision.flanker` | respond to a central target while ignoring flankers | RT cost of incongruent flankers, accuracy | E1 task, E2 selective attention |

## TYPE

| Id | Task | Measured | Level |
| --- | --- | --- | --- |
| `type.timed` | type a passage for a fixed time | net WPM, accuracy, CPM | E1 task |
| `type.accuracy` | type a passage with errors counted, no time pressure | accuracy, corrected errors | E1 task |
| `type.drill.home` | reach the home row without looking | per-key latency, error rate | E1 task |
| `type.drill.top` | reach the top row | per-key latency, error rate | E1 task |
| `type.drill.bottom` | reach the bottom row | per-key latency, error rate | E1 task |
| `type.drill.numbers` | type digits and symbols | per-key latency, error rate | E1 task |
| `type.drill.persian` | Persian-specific joins, half-space, yeh and kaf | per-key latency, error rate, half-space accuracy | E1 task |

## READ

| Id | Task | Measured | Level |
| --- | --- | --- | --- |
| `read.timed` | read a short text, then answer comprehension questions | words per minute, comprehension percent | E1 task |
| `read.skim` | find a stated fact quickly | time to answer, accuracy | E1 task, E3 general reading |
| `read.recall` | read, then reconstruct key points from memory | key-point recall ratio | E1 task |
| `read.proofread` | find planted errors in a passage | detection rate, false positives | E1 task |

## BRAIN

| Id | Task | Measured | Level |
| --- | --- | --- | --- |
| `brain.nback` | match the item n steps back | accuracy, d′, criterion, RT | E1 task, E3 working memory |
| `brain.span` | remember items while solving a distractor task | span, accuracy | E1 task, E3 working memory |
| `brain.rotation` | decide whether two figures are the same object rotated | accuracy, RT | E1 task |
| `brain.switch` | alternate between two classification rules | switch cost, accuracy | E1 task, E2 executive control |
| `brain.sequence` | continue a numeric or spatial sequence | accuracy, RT | E1 task |

## Catalog rules

- An exercise id is stable. It appears in the database, in backup files, and in the analytics URLs.
- `baselineSet()` is the four-session baseline: visual search, timed typing, controlled reading, and
  n-back.
- Every exercise card shows the level of its claim, never a stronger one.
- The instruction text describes the task, not a promised benefit.
