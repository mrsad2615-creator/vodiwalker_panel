# Measurement methodology

Every metric in HADAF is defined here with four things: its formula, its unit, the minimum number of
samples it is allowed to be computed from, and the limitation a reader must keep in mind. The registry
`domain/metrics` is the single source of truth; this document explains it.

## Timing

All latencies are measured with `SystemClock.elapsedRealtimeNanos()`. This clock counts from boot and
does not jump when the wall clock is corrected by the network or by the user.

- `presentedAtMicros` is written after the stimulus frame is committed, not before it is built.
- `respondedAtMicros` is written in the gesture handler, before any recomposition.
- Paused time is subtracted from any latency that spans the pause.
- A latency shorter than `PHYSICAL_FLOOR_MICROS = 100_000` is impossible for a human response and is
  recorded as invalid rather than discarded.

**Limitation.** No frame-timing instrumentation (FrameMetrics) is used, so the presentation timestamp
carries the error of one frame, roughly 8–16 ms on a 60–120 Hz display. HADAF therefore reports
millisecond values and never claims laboratory-grade precision.

## Accuracy and signal detection

| Metric | Formula | Unit | Minimum | Limitation |
| --- | --- | --- | --- | --- |
| Accuracy | valid correct / valid trials × 100 | percent | 1 | noisy below 10 trials |
| d′ | z(H) − z(F), Hautus correction when H = 1 or F = 0 | standard deviation units | 20 | needs both targets present and absent |
| Criterion c | −0.5 · (z(H) + z(F)) | standard deviation units | 20 | a strategy measure, not an ability measure |

The inverse normal CDF uses Acklam's rational approximation, whose relative error is below 1.15e-9
across the unit interval. The correction replaces a perfect hit rate of 1.0 with
(hits + 0.5) / (signal + 1) and a zero false-alarm rate with (fa + 0.5) / (noise + 1).

## Speed

| Metric | Formula | Unit | Minimum | Limitation |
| --- | --- | --- | --- | --- |
| Median response time | median of valid latencies | ms | 5 | the mean is not used, because one lapse dominates it |
| Search slope | ordinary least squares of median RT on set size | ms per item | 6 sessions, r² ≥ 0.30 | a slope from a narrow set-size range is unstable |

Regression is refused rather than reported when it has fewer than six points or an r² below 0.30.
`Regression.fit` returns null for a degenerate x range instead of dividing by zero.

## Consistency

| Metric | Formula | Unit | Minimum | Limitation |
| --- | --- | --- | --- | --- |
| CV | sample SD / mean × 100 | percent | 2 | a very small mean inflates it |
| MAD | median(&#124;x − median&#124;) | same as x | 3 | better than the SD when the tail is heavy |
| Outlier trimming | drop x where &#124;x − median&#124; > 3.5 · MAD | — | 4 | requires a non-zero MAD |

An exclusion rate above 20 %, counted over at least five events, is reported in the session summary
and feeds the fatigue rule of the adaptive engine.

## Typing

| Metric | Formula | Unit | Limitation |
| --- | --- | --- | --- |
| Gross WPM | (typed characters / 5) / minutes | words per minute | counts incorrect characters |
| Net WPM | (aligned matches / 5) / minutes | words per minute | the standard definition of net speed |
| CPM | typed characters / minutes | characters per minute | — |
| Accuracy | aligned matches / target length × 100 | percent | — |
| Corrected errors | deletions that follow an insertion | count | a proxy: the log cannot tell a correction from a change of mind |

`CHARS_PER_WORD = 5.0` is the conventional normalization and is stated in the UI. Comparison is
Unicode-normalized: Arabic yeh and kaf fold to Persian, Arabic-Indic digits fold to ASCII, tatweel and
invisible controls are removed. The zero-width non-joiner is **kept** in typing comparison, because a
missing half-space is a real typing error, while it folds to a space in content indexing.

## Reading

Speed is `word count / reading minutes`, where the word count is computed from the stored body at seed
time and the minutes come only from the `READING` phase. Comprehension is the fraction of correctly
answered questions. The two are reported side by side and never merged into one score, because a
composite would hide the trade-off that makes the pair informative.

## What is deliberately absent

- No single "brain score". A composite would require weights that the evidence does not supply.
- No percentile against a norm group, because HADAF has no normative sample.
- No improvement percentage on fewer than two comparable sessions.
- No zero for a metric that could not be computed.
