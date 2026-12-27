# HADAF (هدف) — Psychometric & Chronometric Measurement Specification

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Hardware Chronometry (`:core:chronometry`)

- **Monotonic Timebase:** All stimulus onsets and user responses record `SystemClock.elapsedRealtimeNanos()`. Wall-clock `System.currentTimeMillis()` is restricted strictly to human-readable session audit dates and is never used in latency subtraction.
- **VSYNC Onset Anchoring:** Visual arenas capture stimulus onset inside `withFrameNanos { frameTimeNanos -> ... }` / `Choreographer.FrameCallback`, eliminating Compose layout-queue scheduling latency from reaction-time calculation:
  $$\text{RT}_{\text{ms}} = \frac{t_{\text{input, nanos}} - t_{\text{vsync\_onset, nanos}}}{10^6}$$

## 2. Non-Destructive Outlier Classification (`SignalDetectionMath`)

Raw `TrialEvent` rows are never deleted or overwritten. Each trial receives an `OutlierFlag`:
1. **Anticipatory Fast-Guess (`ANTICIPATORY_SUB_100MS`):** $\text{RT}_{\text{ms}} < 100.0\text{ ms}$ (physiologically below human simple visual-motor conduction latency).
2. **Attentional Lapse (`LAPSE_OVER_3SD`):** Because classical sample $z$-scores suffer from masking in small trial blocks ($z_{\max} = (N-1)/\sqrt{N} < 3.0$ for $N \le 10$ per Shiffler, 1988), HADAF computes the **Robust Median Absolute Deviation (MAD)** estimator (Leys et al., 2013):
   $$\hat{\sigma}_{\text{MAD}} = 1.4826 \times \text{median}\left(|x_i - \text{median}(X)|\right)$$
   Any trial exceeding $\text{median}(X) + 3.0 \cdot \max(\hat{\sigma}_{\text{MAD}}, 15\text{ ms})$ (and $> 1000\text{ ms}$) is flagged `LAPSE_OVER_3SD`.

## 3. Signal Detection Theory & Executive Metrics

- **Log-Linear Sensitivity $d'$ and Bias $\beta$ (Hautus, 1995):**
  $$H_{\text{adj}} = \frac{\text{Hits} + 0.5}{N_{\text{signal}} + 1.0}, \qquad FA_{\text{adj}} = \frac{\text{FalseAlarms} + 0.5}{N_{\text{noise}} + 1.0}$$
  $$d' = \Phi^{-1}(H_{\text{adj}}) - \Phi^{-1}(FA_{\text{adj}}), \qquad \beta = \exp\!\left(\frac{\Phi^{-1}(FA_{\text{adj}})^2 - \Phi^{-1}(H_{\text{adj}})^2}{2}\right)$$
  where $\Phi^{-1}$ is evaluated via Acklam's rational quantile approximation (relative error $< 1.15 \times 10^{-9}$).
- **Inverse Efficiency Score (`IES`):** $\text{IES} = \frac{\text{Median RT}_{\text{correct}}}{\max(\text{Accuracy}, 0.10)}$.
- **Cowan's Working Memory Capacity $K$ (Cowan, 2001):** $K = \max\!\left(0, \; S \cdot (H - FA)\right)$.
- **Switch Cost & Congruence Cost:** $\text{SwitchCost} = \text{MedianRT}_{\text{SWITCH}} - \text{MedianRT}_{\text{REPEAT}}$; $\text{CongruenceCost} = \text{MedianRT}_{\text{INCONGRUENT}} - \text{MedianRT}_{\text{CONGRUENT}}$.

## 4. Typing & Reading Psychometrics

- **Standardized Typing Throughput:**
  $$\text{Gross WPM} = \frac{N_{\text{chars}} / 5}{T_{\text{minutes}}}, \qquad \text{Net WPM} = \max\!\left(0, \; \text{Gross WPM} - \frac{E_{\text{uncorrected}}}{T_{\text{minutes}}}\right)$$
- **Effective Reading Rate & Anti-Skimming Guardrail:**
  $$\text{ERR} = \text{Raw WPM} \times \text{ComprehensionAccuracy}$$
  If $\text{ComprehensionAccuracy} < 0.60$, status is forced to `SKIMMING_INVALID` and `isPersonalRecordEligible = false`.

## 5. Hybrid Staircase + Bayesian QUEST Adaptive Engine

`BayesianAdaptiveEngine` maintains a 41-point discrete posterior grid over threshold $\theta \in [1.0, 10.0]$ updated via a Weibull psychometric likelihood function (Watson & Pelli, 1983) fused with a Transformed 3-Down/1-Up Staircase (`79.4%` convergence target; Levitt, 1971), modulated by circadian window, inter-session decay, and RT dispersion fatigue penalties.
