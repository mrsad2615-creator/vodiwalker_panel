# HADAF (هدف) — Research & Algorithmic Changelog

**Document Standard:** ASD-STE100 Simplified Technical English

## [1.0.0] — 2026-12-01 (Baseline Release)

### Psychometric & Mathematical Decisions
- **Adopted Robust MAD Outlier Estimator (`1.4826 * MAD`):** Replaced classical sample $\mu + 3\sigma$ outlier detection in `SignalDetectionMath` after mathematical proof (Shiffler, 1988) and unit-test verification showed that in short 9–12 trial blocks a single extreme attentional lapse (`3,200 ms`) inflates sample $\sigma$ enough to mask itself ($z_{\max} = 2.67 < 3.0$). Robust Median + MAD isolates single-trial lapses deterministically.
- **Adopted Hautus (1995) Log-Linear Correction:** Applied $+0.5 / (N + 1)$ proportion adjustment to all Hit and False Alarm rates so perfect `100%` or `0%` sessions yield finite, unbiased $d'$ and $\beta$ values.
- **Bilingual ORP Calibration (`ReadingPsychometricsEngine`):** Positioned focal recognition glyph slightly toward word onset (`~30–35%` index) while preserving Persian RTL cursive shaping via `prefixSegment + focalGlyph + suffixSegment` `AnnotatedString` spans rather than destructive character splitting.
- **Persian ZWNJ Morphological Normalizer (`PersianOrthographyNormalizer`):** Unified Arabic Yeh/Kaf (`ي`/`ك`) and Eastern/Persian numerals while preserving and explicitly scoring `U+200C` (`نیم‌فاصله`) in prefix/suffix boundaries (`می‌`, `نمی‌`, `‌ها`, `‌تر`, `‌ترین`).
- **20-Citation Bibliographic Audit:** Verified every DOI and PMID in `HadafScientificCatalog` against PubMed and Crossref, adding Kessels et al. (2000) (`PMID: 11296689`) for Corsi standardization and Stroop (1935) (`DOI: 10.1037/h0054651`) for color-word interference.
