# HADAF (هدف) — Complete 31-Exercise Protocol Catalog

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. LAB 1 — VISION (7 Playable Protocols)

| # | Exercise ID | Protocol Name | Stimulus Scaling Across Levels 1–10 | Primary Psychometric Output |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `vision_visual_search` | Feature & Conjunction Search | Set size scales `9 -> 36`; transitions from pop-out orientation to dual-feature conjunction (`orientation x hue`). | Sensitivity `d'`, RT-by-set-size search slope (`ms/item`). |
| 2 | `vision_mot` | Multiple Object Tracking (MOT) | Elastic colliding discs (`2 -> 5` targets among `6 -> 12` total bodies); tracking velocity scales linearly. | Tracked object capacity (`K_mot`), accuracy `%`. |
| 3 | `vision_discrimination` | Orientation & Contrast Discrimination | Angular tilt delta narrows `16.4° -> 2.0°`; Michelson contrast attenuates `1.00 -> 0.25`. | Just-noticeable difference (`JND`) accuracy, `d'`. |
| 4 | `vision_peripheral_ufov` | Peripheral UFOV Detection | Dual central symbol match + 8-sector peripheral flash (`7.8° -> 24.0°` radial eccentricity); exposure `750ms -> 90ms`. | Eccentricity-weighted UFOV accuracy, `RT`. |
| 5 | `vision_pattern_recognition` | Spatial Matrix Induction | Grid expands `3x3 -> 4x4` modular arithmetic spatial progression with `4` forced-choice candidates. | Rule-induction accuracy `%`, median `RT`. |
| 6 | `vision_attention_switching` | Posner Endogenous/Exogenous Cueing | `75%` valid / `25%` invalid cues; SOA narrows `360ms -> 160ms`. | Disengagement cost (`RT_invalid - RT_valid` ms). |
| 7 | `vision_sequence_recall` | Corsi-Block Sequence Recall | `9`-node spatial lattice; span scales `3 -> 8`; levels `6–10` enforce backward recall. | Visuospatial span capacity (`K`), sequence accuracy. |

## 2. LAB 2 — TYPE (9 Playable Protocols)

| # | Exercise ID | Protocol Name | Motor-Cognitive Constraint | Primary Psychometric Output |
| :--- | :--- | :--- | :--- | :--- |
| 8 | `type_precision_accuracy` | Zero-Error Precision Training | Instant line reset upon any unnormalized character mismatch (`zeroErrorResetEnabled = true`). | Keystroke Efficiency (`0.0–1.0`), Accuracy `%`. |
| 9 | `type_chronometric_sprint` | 60s Chronometric Timed Sprint | Monotonic clock starts strictly on first keystroke; full bilingual prose. | Net WPM, Gross WPM, CPM. |
| 10 | `type_weak_digraph` | Algorithmic Weak-Digraph Drill | Synthesizes custom practice text oversampling the user's `5` slowest historical character bigrams. | Target digraph latency (`ms`). |
| 11 | `type_metronomic_rhythm` | Metronomic Cadence Stabilization | Visual/tactile pulse (`274ms -> 130ms` target `IKI`) training low variance over raw burst speed. | Inter-Keystroke Interval `CV` (`SD_IKI / Mean_IKI`). |
| 12 | `type_blind_masked` | Proprioceptive Blind/Masked Typing | Input echo replaced with `•` bullets (`maskedBlindEcho = true`) eliminating visual keyboard reliance. | Blind Net WPM, Uncorrected Error Rate. |
| 13 | `type_lexical_fluency` | High-Frequency Lexical Burst | Rapid motor chunking of high-frequency Persian and English lexical stems. | Lexical CPM, Median `IKI` (`ms`). |
| 14 | `type_syntactic_orthography` | Persian ZWNJ & Orthography Arena | Enforces exact Zero-Width Non-Joiner (`U+200C`, نیم‌فاصله) in `می‌`, `‌ها`, `‌تر` + punctuation. | ZWNJ Fidelity (`%`), Net WPM. |
| 15 | `type_error_recovery` | Error-Detection & Backspace Recovery | Measures latency from erroneous keystroke onset to corrective backspace execution. | Error Recovery Rate (`%`), Mean Recovery Latency (`ms`). |
| 16 | `type_custom_corpus` | Local Custom Corpus Engine | Offline user-supplied Persian/English text with automatic `ي`/`ك` -> `ی`/`ک` and ZWNJ normalization. | Net WPM, Per-Key Latency Heatmap. |

## 3. LAB 3 — READ (7 Playable Protocols)

| # | Exercise ID | Protocol Name | Oculomotor / Memory Mechanic | Primary Psychometric Output |
| :--- | :--- | :--- | :--- | :--- |
| 17 | `read_paced_controlled` | Spotlight Paced Reading | Moving `6`-word luminous window suppressing unproductive regressive fixations (`180 -> 522 WPM`). | Effective Reading Rate (`ERR`). |
| 18 | `read_deep_comprehension` | Analytical Inference Reading | Untimed/self-paced prose followed by `MAIN_IDEA`, `INFERENCE`, and `DETAIL_VERIFICATION` items. | Comprehension Accuracy (`%`), `ERR`. |
| 19 | `read_immediate_delayed_recall` | Consolidation Buffer Recall | Enforces a `5s` post-passage semantic buffer followed by free keyword synthesis + quiz. | Free-Recall Keyword Accuracy (`%`). |
| 20 | `read_distractor_resilient` | Distractor-Shielded Reading | Injects peripheral symbolic foil streams (`420ms` duty cycle) testing top-down attentional shielding. | Distractor-Resilient `ERR`. |
| 21 | `read_rsvp_orp` | RSVP with Script-Aware ORP | Rapid Serial Visual Presentation anchoring the Champagne Gold Optimal Recognition Point (`~35%` word offset, RTL/LTR aware) with `1.6x` sentence-boundary pause. | Verified RSVP `ERR` (`<60%` flagged invalid). |
| 22 | `read_adaptive_pace` | Live User-Modulated Pace Control | Real-time `+/- 30 WPM` pace steppers calibrating maximal sustainable comprehension frontier. | Peak Sustainable `ERR`. |
| 23 | `read_long_term_retention` | Extended Consolidation Retention | Extended `8s` consolidation interval + lexical & inferential synthesis check. | Delayed Retention Accuracy (`%`). |

## 4. LAB 4 — BRAIN (8 Playable Protocols)

| # | Exercise ID | Protocol Name | Executive Control Paradigm | Primary Psychometric Output |
| :--- | :--- | :--- | :--- | :--- |
| 24 | `brain_dual_n_back` | Dual Spatial-Symbolic N-Back | Simultaneous `3x3` spatial locus + Greek/symbolic glyph (`N = 1 -> 4`). | Working Memory Capacity `K`, `d'`. |
| 25 | `brain_inhibitory_control` | Go/No-Go & Eriksen Flanker | Congruent (`← ← ← ← ←`), Incongruent (`→ → ← → →`), and `■` No-Go stop trials (`1,450ms` hold). | Flanker Congruence Cost (`ms`), Commission Errors. |
| 26 | `brain_task_switching` | Monsell Rule-Set Switching | `SINGLE` baseline block followed by alternating `REPEAT` / `SWITCH` between `PARITY` and `MAGNITUDE`. | Switch Cost (`ms`), Mixing Cost (`ms`). |
| 27 | `brain_sequence_span` | Forward & Backward Sequence Span | Serial token stream (`4 -> 9` items) requiring exact forward or reversed reconstruction. | Cowan's `K` Capacity, Span Length. |
| 28 | `brain_deductive_relational` | Transitive & Syllogistic Reasoning | Bilingual formal premises (`A > B`, `All X are Y`) testing deductive validity vs. formal fallacies. | Deductive Inverse Efficiency (`IES`). |
| 29 | `brain_fluid_pattern` | Second-Order Sequence Induction | Polynomial difference sequences (`x_k = x_{k-1} + d + (k-1)*a`) under chronometric budget. | Rule-Induction Accuracy (`%`), `IES`. |
| 30 | `brain_mental_arithmetic` | Chained Operational WM | Multi-step parenthesized arithmetic `((a + b) * c) - d` holding intermediate results in WM. | Operational `IES` (`ms`). |
| 31 | `brain_sustained_divided` | Conjunction Vigilance | Continuous dual-attribute monitoring (`Shape == ◈ AND Number % 2 == 0`). | Vigilance Sensitivity `d'`, Omission Errors. |
