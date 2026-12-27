# HADAF (هدف) — Brand Identity Specification

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Brand Essence and Naming

- **Bilingual Title:** **HADAF • هدف** (*Target, Focal Point, Purposeful Mastery*).
- **Archetype:** Precision Scientific Instrument — comparable to a calibrated optical chronometer rather than a casual arcade game.
- **Voice and Tone:** Empirical, calm, transparent, non-coercive, and respectful of user autonomy in both formal contemporary Persian (`فارسی معیار علمی`) and concise technical English.

## 2. Adaptive Vector Emblem (`ic_launcher`)

The application launcher icon (`app/src/main/res/drawable/ic_launcher_foreground.xml` and `ic_launcher_background.xml`) encodes the four laboratories and central focal target geometrically:
- **Outer Obsidian Shield (`#090911`) & Deep Violet Octagonal Facet (`#171326`):** Represents local air-gapped data sovereignty.
- **Orthogonal Electric Violet Diamond (`#7546F5`) & Soft Lavender Calibration Frame (`#B99AFF`):** Represents the four cognitive-motor laboratories (`VISION`, `TYPE`, `READ`, `BRAIN`).
- **Central Champagne Gold Reticle (`#D8B66E`):** Represents the foveal Optimal Recognition Point (ORP) and purposeful attentional focus (`هدف`).

## 3. Synesthetic Audio and Haptic Signature

`SynestheticFeedbackController` (`core/designsystem/synesthetics/SynestheticAudioHaptics.kt`) synthesizes sample-accurate 16-bit 44.1 kHz PCM waveforms procedurally in memory (zero external `.mp3`/`.ogg` bloat):
- **VISION Lock:** 880 Hz crystalline harmonic ping (`45 ms` exponential decay) + `VibrationEffect.EFFECT_CLICK`.
- **TYPE Keystroke:** Band-limited mechanical switch transient (`18 ms`) + `VibrationEffect.EFFECT_TICK`.
- **READ Pacing:** Warm 528 Hz low-pass pulse (`35 ms`).
- **BRAIN Executive Action:** Dual-harmonic 660/990 Hz confirmation (`50 ms`).
- **Mastery & Guardrail:** Ascending fifth interval on verified mastery; damped low-frequency 190 Hz thud on inhibitory commission error. All channels are independently mutable in Settings.
