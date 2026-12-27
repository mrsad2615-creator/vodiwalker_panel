# HADAF (هدف) — Scientific Limitations & Ethical Disclosures

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Mandatory Disclosures

HADAF enforces transparent scientific boundaries across all user interfaces and documentation:

1. **No General Intelligence (`g`) or "Brain Age" Claims:** Improvements in `d'`, `Net WPM`, `ERR`, or `Cowan's K` measure task-specific perceptual-motor learning and bounded near-transfer efficiency. In accordance with Simons et al. (2016) and Sala & Gobet (2019), HADAF does not compute pseudoscientific "Brain Age" or "Cognitive IQ" scores.
2. **Not a Medical or Diagnostic Device:** HADAF is a cognitive skill measurement and training instrument. It does not diagnose, treat, mitigate, or prevent ADHD, dyslexia, mild cognitive impairment (MCI), Alzheimer's disease, concussions, or ophthalmic disorders.
3. **Touchscreen Input Latency Floor:** Capacitive touchscreen digitizers on consumer Android hardware introduce `12 ms – 35 ms` of hardware scanout and touch-controller latency. While `SystemClock.elapsedRealtimeNanos()` and VSYNC onset anchoring eliminate OS wall-clock drift and layout jitter, absolute RT medians remain bound to the host device's digitizer scan rate (`60 Hz`–`240 Hz`). Therefore, longitudinal comparisons are valid **within the same device** rather than across heterogeneous hardware models.
4. **No Camera-Based Eye-Tracking Claims:** LAB 3 (`READ`) controls visual pacing via spotlight windowing and script-aware Optimal Recognition Point (`ORP`) alignment. HADAF never claims front-camera gaze tracking on standard touchscreens.
5. **Practice Effects vs. True Transfer:** Repeated exposure to a stimulus structure accelerates strategy acquisition. HADAF mitigates item-memorization artifacts by quarantining `BASELINE_ASSESSMENT` and `INDEPENDENT_ASSESSMENT` PRNG seeds away from `ADAPTIVE_TRAINING`, but strategy familiarity remains an inherent property of behavioral testing.
