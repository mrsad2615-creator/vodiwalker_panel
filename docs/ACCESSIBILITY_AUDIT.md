# HADAF (هدف) — Accessibility & Bilingual Ergonomics Audit

**Document Standard:** ASD-STE100 Simplified Technical English  
**Standard Evaluated:** WCAG 2.2 Level AA / AAA & Android Accessibility Guidelines

## 1. Mathematical Contrast Verification (WCAG 2.2 AAA >= 7.0:1)

Relative luminance contrast ratios computed directly from `NexusPalette` (`NexusTheme.kt`):

| Surface / Foreground Pair | Hex Codes | Computed Ratio | WCAG 2.2 Threshold | Status |
| :--- | :--- | :--- | :--- | :--- |
| Obsidian Primary Ink on Obsidian Canvas | `#F7F5FF` on `#090911` | **`18.38 : 1`** | `7.0 : 1` (AAA) | **PASS** |
| Obsidian Primary Ink on Deep Violet Card | `#F7F5FF` on `#171326` | **`16.81 : 1`** | `7.0 : 1` (AAA) | **PASS** |
| Champagne Gold Accent on Obsidian Canvas | `#D8B66E` on `#090911` | **`10.23 : 1`** | `7.0 : 1` (AAA) | **PASS** |
| Deep Espresso Ink on Warm Ivory Canvas | `#1A1412` on `#F1E8D6` | **`14.97 : 1`** | `7.0 : 1` (AAA) | **PASS** |
| Deep Espresso Ink on Elevated Parchment | `#1A1412` on `#F9F4EA` | **`16.62 : 1`** | `7.0 : 1` (AAA) | **PASS** |

## 2. Motor & Touch Target Ergonomics (`>= 48dp x 48dp`)

- `NexusActionButton` enforces `Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)` with explicit `Role.Button` semantics.
- `NexusSpecularCard` interactive cards enforce `Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)`.
- `NexusFloatingNavigationBar` tabs enforce `Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)` with `Role.Tab` semantics.
- `TypeLaboratoryScreen` provides a dedicated **1-tap Persian ZWNJ (`U+200C`, نیم‌فاصله) bar** (`>= 48dp` height) so users on mobile soft keyboards that bury ZWNJ under multi-layer shift menus face zero motor penalty.

## 3. Bilingual RTL/LTR Mirroring, Font Scaling & Reduced Motion

- **Instant RTL/LTR Mirroring:** `HadafNexusTheme` binds `LocalLayoutDirection` (`LayoutDirection.Rtl` for `AppLanguage.FA`, `LayoutDirection.Ltr` for `AppLanguage.EN`) without Activity restarts.
- **Calibrated Font Scaling (`0.90x`–`1.30x`):** Controlled via `Density(fontScale = ...)` in `HadafNexusTheme` with `includeFontPadding = false` preventing vertical Persian ascender/descender clipping.
- **Vestibular & Reduced Motion Safety:** Selecting `RenderingTier.CHRONOMETRIC_PURE` suspends 3D lattice rotation and procedural AGSL shaders globally while preserving 100% of cognitive measurement fidelity.
