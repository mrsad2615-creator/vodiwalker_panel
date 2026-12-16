"""VodiWalker design system (v2).

The panel used to carry two independent, hand-written CSS bundles (login page and
dashboard) with slightly different tokens and no accessibility guarantees.  This
module is the single source of truth for the *cross-page* design contract:

* a resolved, contrast-checked token set for both themes (dark / light),
* a shared CSS layer (focus rings, motion, typography, surfaces, tables, forms,
  scrollbars, print) that is injected into every page,
* a machine-checkable contrast contract (:data:`CONTRAST_CONTRACT`) that the test
  suite and ``tools/design_audit.py`` enforce.

Pages keep their own layout CSS; this layer only supplies tokens plus the
behavioural / accessibility rules that must never drift between pages.

Design decisions worth knowing:

1. ``--sub2`` (the "tertiary text" colour) failed WCAG AA in both themes
   (3.26:1 on dark, 2.58:1 on light).  It is re-mapped here to 5.58:1 / 5.93:1.
2. Solid accent buttons paint white text.  The brand purple ``#9455ff`` only
   reaches 4.2:1 with white, so solid fills use ``--accent-solid`` (#8442ef,
   5.24:1) while ``--accent`` stays the vivid brand hue for text, icon and glow
   usage where it is *not* behind white text.
3. Light mode set ``--bg`` and ``--panel`` to the same white, which erased the
   surface hierarchy.  ``--bg`` becomes a soft slate so cards can lift.
4. Every interactive element gets a visible ``:focus-visible`` ring; motion is
   disabled for users who ask for it; contrast can be raised automatically.
"""

from __future__ import annotations

import re
from typing import Iterable

__all__ = [
    "DESIGN_SYSTEM_VERSION",
    "STYLE_ID",
    "DARK",
    "LIGHT",
    "SHARED",
    "CONTRAST_CONTRACT",
    "apply_design_system",
    "contrast_ratio",
    "relative_luminance",
    "tokens_css",
    "shared_css",
    "design_system_css",
]

DESIGN_SYSTEM_VERSION = "2.0.0"
STYLE_ID = "vw-ds"

# ---------------------------------------------------------------------------
# Tokens
# ---------------------------------------------------------------------------

#: Tokens that are identical in both themes (geometry, motion, typography).
SHARED: dict[str, str] = {
    # type scale
    "--vw-font-ui": "'Vazirmatn', 'Estedad', 'IBM Plex Sans Arabic', system-ui, -apple-system, 'Segoe UI', sans-serif",
    "--vw-font-mono": "'JetBrains Mono', ui-monospace, SFMono-Regular, Menlo, monospace",
    "--vw-fs-2xs": "10px",
    "--vw-fs-xs": "11px",
    "--vw-fs-sm": "12.5px",
    "--vw-fs-md": "14px",
    "--vw-fs-lg": "17px",
    "--vw-fs-xl": "22px",
    "--vw-fs-2xl": "30px",
    "--vw-lh-tight": "1.25",
    "--vw-lh-base": "1.7",
    # spacing scale (4px grid)
    "--vw-space-1": "4px",
    "--vw-space-2": "8px",
    "--vw-space-3": "12px",
    "--vw-space-4": "16px",
    "--vw-space-5": "20px",
    "--vw-space-6": "24px",
    "--vw-space-8": "32px",
    "--vw-space-10": "40px",
    # radii
    "--vw-radius-xs": "8px",
    "--vw-radius-sm": "10px",
    "--vw-radius-md": "14px",
    "--vw-radius-lg": "18px",
    "--vw-radius-xl": "24px",
    "--vw-radius-pill": "999px",
    # motion
    "--vw-ease": "cubic-bezier(.22, .61, .36, 1)",
    "--vw-ease-out": "cubic-bezier(.16, 1, .3, 1)",
    "--vw-dur-fast": "120ms",
    "--vw-dur-base": "180ms",
    "--vw-dur-slow": "280ms",
    # interaction
    "--vw-ring-width": "2px",
    "--vw-ring-offset": "2px",
    "--vw-tap-min": "38px",
}

DARK: dict[str, str] = {
    "--vw-scheme": "dark",
    "--vw-bg": "#0b0e14",
    "--vw-bg-elev": "#0d1119",
    "--vw-panel": "#111623",
    "--vw-panel-2": "#161c2b",
    "--vw-panel-3": "#1b2333",
    "--vw-line": "#212838",
    "--vw-line-2": "#2a3348",
    "--vw-line-strong": "#3a4560",
    "--vw-text": "#e7ebf3",
    "--vw-text-strong": "#f6f8fc",
    "--vw-sub": "#8792a8",
    # was #5b6478 (3.26:1) — AA fix
    "--vw-sub-2": "#7f8aa3",
    "--vw-accent": "#9455ff",
    "--vw-accent-strong": "#7b3ff0",
    # solid fill that carries white text (5.24:1) — was --accent (4.2:1)
    "--vw-accent-solid": "#8442ef",
    "--vw-accent-ink": "#ffffff",
    "--vw-accent-text": "#b39dff",
    "--vw-accent-soft": "rgba(148, 85, 255, .14)",
    "--vw-accent-glow": "rgba(148, 85, 255, .38)",
    "--vw-good": "#22c58b",
    "--vw-warn": "#f5a524",
    "--vw-bad": "#f24955",
    "--vw-info": "#39d6ff",
    "--vw-focus": "#c4b5fd",
    "--vw-overlay": "rgba(5, 7, 13, .66)",
    "--vw-surface-hi": "rgba(255, 255, 255, .035)",
    "--vw-surface-lo": "rgba(255, 255, 255, .012)",
    "--vw-shadow-sm": "0 2px 8px rgba(0, 0, 0, .22)",
    "--vw-shadow-md": "0 10px 28px rgba(0, 0, 0, .32)",
    "--vw-shadow-lg": "0 26px 64px -18px rgba(0, 0, 0, .65)",
    "--vw-scroll-thumb": "#2a3348",
}

LIGHT: dict[str, str] = {
    "--vw-scheme": "light",
    # was #ffffff (identical to --panel: no surface hierarchy)
    "--vw-bg": "#f5f6fa",
    "--vw-bg-elev": "#ffffff",
    "--vw-panel": "#ffffff",
    "--vw-panel-2": "#eef1f8",
    "--vw-panel-3": "#e8ecf5",
    "--vw-line": "#e3e6ef",
    "--vw-line-2": "#cfd5e4",
    "--vw-line-strong": "#b6bed2",
    "--vw-text": "#171a26",
    "--vw-text-strong": "#0b0d15",
    "--vw-sub": "#4f5870",
    # was #98a1b8 (2.58:1) — AA fix
    "--vw-sub-2": "#5b6478",
    "--vw-accent": "#7c3aed",
    "--vw-accent-strong": "#6425d6",
    "--vw-accent-solid": "#6d28d9",
    "--vw-accent-ink": "#ffffff",
    "--vw-accent-text": "#6425d6",
    "--vw-accent-soft": "rgba(124, 58, 237, .10)",
    "--vw-accent-glow": "rgba(124, 58, 237, .28)",
    # were #17a673 / #c9820a / #e0324a — all below 4.5:1 on white
    "--vw-good": "#0e7f59",
    "--vw-warn": "#9a6a04",
    "--vw-bad": "#d92532",
    "--vw-info": "#0e7490",
    "--vw-focus": "#6d28d9",
    "--vw-overlay": "rgba(23, 26, 38, .38)",
    "--vw-surface-hi": "#ffffff",
    "--vw-surface-lo": "#fbfcff",
    "--vw-shadow-sm": "0 1px 2px rgba(23, 26, 38, .06), 0 2px 8px rgba(23, 26, 38, .05)",
    "--vw-shadow-md": "0 10px 26px -8px rgba(23, 26, 38, .14)",
    "--vw-shadow-lg": "0 24px 56px -20px rgba(23, 26, 38, .22)",
    "--vw-scroll-thumb": "#cfd5e4",
}

#: (label, foreground token, background token, minimum ratio, usage)
#: ``usage`` is ``"text"`` (AA 4.5:1) or ``"ui"`` (AA 3:1 for large text,
#: icons, borders and graphical objects).
CONTRAST_CONTRACT: tuple[tuple[str, str, str, float, str], ...] = (
    ("text / bg", "--vw-text", "--vw-bg", 4.5, "text"),
    ("text / panel", "--vw-text", "--vw-panel", 4.5, "text"),
    ("text / panel-2", "--vw-text", "--vw-panel-2", 4.5, "text"),
    ("sub / bg", "--vw-sub", "--vw-bg", 4.5, "text"),
    ("sub / panel", "--vw-sub", "--vw-panel", 4.5, "text"),
    ("sub-2 / bg", "--vw-sub-2", "--vw-bg", 4.5, "text"),
    ("sub-2 / panel-2", "--vw-sub-2", "--vw-panel-2", 4.5, "text"),
    ("accent text / bg", "--vw-accent-text", "--vw-bg", 4.5, "text"),
    ("accent text / panel", "--vw-accent-text", "--vw-panel", 4.5, "text"),
    ("accent ink / accent solid", "--vw-accent-ink", "--vw-accent-solid", 4.5, "text"),
    ("good / panel", "--vw-good", "--vw-panel", 4.5, "text"),
    ("warn / panel", "--vw-warn", "--vw-panel", 4.5, "text"),
    ("bad / panel", "--vw-bad", "--vw-panel", 4.5, "text"),
    ("info / panel", "--vw-info", "--vw-panel", 4.5, "text"),
    ("line-2 / bg", "--vw-line-2", "--vw-bg", 1.2, "ui"),
    ("line-2 / panel", "--vw-line-2", "--vw-panel", 1.2, "ui"),
)


# ---------------------------------------------------------------------------
# Colour maths
# ---------------------------------------------------------------------------


def _normalise_hex(value: str) -> str:
    value = value.strip()
    if not value.startswith("#"):
        raise ValueError(f"expected a hex colour, got {value!r}")
    body = value[1:]
    if len(body) == 3:
        body = "".join(ch * 2 for ch in body)
    if len(body) != 6:
        raise ValueError(f"unsupported hex colour: {value!r}")
    int(body, 16)  # validate
    return "#" + body.lower()


def relative_luminance(color: str) -> float:
    """WCAG 2.1 relative luminance of a ``#rrggbb`` colour."""

    body = _normalise_hex(color)[1:]
    channels = [int(body[i : i + 2], 16) / 255.0 for i in (0, 2, 4)]
    linear = [
        c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels
    ]
    return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]


def contrast_ratio(foreground: str, background: str) -> float:
    """WCAG 2.1 contrast ratio (1.0 – 21.0) for two ``#rrggbb`` colours."""

    a = relative_luminance(foreground)
    b = relative_luminance(background)
    hi, lo = max(a, b), min(a, b)
    return round((hi + 0.05) / (lo + 0.05), 2)


# ---------------------------------------------------------------------------
# CSS emission
# ---------------------------------------------------------------------------


def _declarations(mapping: dict[str, str], *, indent: str = "  ") -> str:
    return "\n".join(f"{indent}{name}: {value};" for name, value in mapping.items())


def tokens_css() -> str:
    """Return the ``:root`` / theme override blocks for the shared tokens."""

    return (
        "/* --- design tokens (theme.py) --- */\n"
        ":root {\n" + _declarations(SHARED) + "\n}\n"
        ":root,\n[data-theme='dark'] {\n" + _declarations(DARK) + "\n}\n"
        "[data-theme='light'] {\n" + _declarations(LIGHT) + "\n}\n"
        "/* Map the legacy page tokens onto the design system so both pages\n"
        "   inherit the contrast fixes without touching their layout CSS. */\n"
        ":root {\n"
        "  --accent-solid: var(--vw-accent-solid);\n"
        "  --accent-ink: var(--vw-accent-ink);\n"
        "  --focus-ring: var(--vw-focus);\n"
        "}\n"
        "html[data-vw-page] {\n"
        "  --sub2: var(--vw-sub-2);\n"
        "  --ring: var(--focus-ring);\n"
        "}\n"
        "/* Login keeps its violet-tinted tertiary text, but at an AA ratio\n"
        "   (5.83:1 on #08050f) instead of the previous 3.29:1. */\n"
        "html[data-vw-page='login'] {\n"
        "  --sub2: #8d85a8;\n"
        "}\n"
        "html[data-vw-page='dashboard'] {\n"
        "  /* legacy hooks referenced by the dashboard template */\n"
        "  --font-ui: var(--vw-font-ui);\n"
        "  --ui-glow: var(--vw-accent-glow);\n"
        "  --bg: var(--vw-bg);\n"
        "  --panel: var(--vw-panel);\n"
        "  --panel2: var(--vw-panel-2);\n"
        "  --line: var(--vw-line);\n"
        "  --line2: var(--vw-line-2);\n"
        "  --text: var(--vw-text);\n"
        "  --sub: var(--vw-sub);\n"
        "  --sub2: var(--vw-sub-2);\n"
        "  --good: var(--vw-good);\n"
        "  --warn: var(--vw-warn);\n"
        "  --bad: var(--vw-bad);\n"
        "  --shadow-sm: var(--vw-shadow-sm);\n"
        "  --shadow-md: var(--vw-shadow-md);\n"
        "}\n"
    )


def shared_css() -> str:
    """Behavioural + visual polish shared by every page.

    Everything here is additive: it never changes a layout rule that the page
    templates own, it only adds states (focus, hover, disabled), typography
    defaults, surface tokens and accessibility affordances.
    """

    return """
/* --- base / typography --- */
html {
  -webkit-text-size-adjust: 100%;
  text-size-adjust: 100%;
  scroll-behavior: smooth;
}
body {
  font-family: var(--vw-font-ui);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  text-rendering: optimizeLegibility;
  line-height: var(--vw-lh-base);
}
h1, h2, h3, .pg-head h1 { text-wrap: balance; }
p, small, .pg-head p { text-wrap: pretty; }
code, pre, .mono, kbd, samp, [dir='ltr'] { font-variant-ligatures: none; }
:where(.rc-head b, .connection-number, .traffic-foot b, .health-row b, .conn-foot b,
       .stat b, .kv b, td, th, .mono, code) {
  font-variant-numeric: tabular-nums;
  font-feature-settings: 'tnum' 1, 'cv01' 1;
}
::selection { background: var(--vw-accent-soft); color: var(--vw-text-strong); }

/* --- focus visibility (keyboard first) --- */
:where(a, button, input, select, textarea, summary, [tabindex]):focus-visible {
  outline: var(--vw-ring-width) solid var(--vw-focus);
  outline-offset: var(--vw-ring-offset);
  border-radius: inherit;
  z-index: 3;
}
:where(a, button, input, select, textarea):focus:not(:focus-visible) { outline: none; }
:where(input, select, textarea):focus-visible {
  border-color: var(--vw-focus) !important;
  box-shadow: 0 0 0 3px var(--vw-accent-soft);
}
button, [role='button'], .tab, .sidebar-overlay { -webkit-tap-highlight-color: transparent; }
:where(button, [role='button'], .btn, .tab, .icon-btn) { touch-action: manipulation; }
:where(button:disabled, .btn:disabled, [aria-disabled='true']) {
  cursor: not-allowed;
  filter: saturate(.7);
}

/* --- skip link (screen reader / keyboard) --- */
.vw-skip {
  position: fixed;
  top: 8px;
  inset-inline-start: 8px;
  z-index: 9999;
  padding: 10px 16px;
  border-radius: var(--vw-radius-sm);
  background: var(--vw-accent-solid);
  color: var(--vw-accent-ink);
  font: 700 13px/1.2 var(--vw-font-ui);
  text-decoration: none;
  transform: translateY(-160%);
  transition: transform var(--vw-dur-base) var(--vw-ease-out);
}
.vw-skip:focus-visible { transform: translateY(0); }

/* --- surfaces --- */
:where(.card, .resource-card, .mini-panel, .diag-item, .client-row, .preview-window) {
  border-color: var(--vw-line);
}
[data-theme='light'] :where(.card, .resource-card, .mini-panel, .diag-item,
  .client-row, .client-create, .inbound-strip > div, .diag-item, .preview-window,
  .appearance-field, .appearance-toggle, .client-hero) {
  background-image: linear-gradient(180deg, var(--vw-surface-hi), var(--vw-surface-lo));
  box-shadow: var(--vw-shadow-sm);
}
/* Light mode completion: the templates express their surfaces as translucent
   white overlays, which vanish on a white page.  Re-express the same surfaces
   with the light token set so the hierarchy survives. */
[data-theme='light'] :where(.card, .stat-card, .ib-card, .resource-card, .mini-panel,
  .tpl-preview, .appearance-card, .preview-window) {
  background-image: linear-gradient(180deg, var(--vw-surface-hi), var(--vw-surface-lo));
  border-color: var(--vw-line);
}
[data-theme='light'] :where(.ib-quickstats > div, .ib-section, .ib-opt, .ib-opt .ib-opt-icon,
  .message-row, .client-row, .diag-item, .inbound-strip > div, .areq-row,
  .admins-summary .sum, .command-points span, .preview-side div, .pv-cards span,
  .appearance-field, .appearance-toggle, .client-create) {
  background: var(--vw-panel-2);
  border-color: var(--vw-line);
}
[data-theme='light'] :where(.message-row:hover, .tab:hover) {
  background: var(--vw-accent-soft);
}
[data-theme='light'] :where(.tab .bd) { background: var(--vw-line-2); color: var(--vw-text); }
[data-theme='light'] :where(.tab.on .bd) {
  background: var(--vw-accent-solid);
  color: var(--vw-accent-ink);
}
[data-theme='light'] :where(.rc-head i, .panel-head small, .diag-item small, .conn-foot) {
  color: var(--vw-sub-2);
}

/* --- forms --- */
:where(input, select, textarea)::placeholder { color: var(--vw-sub-2); opacity: 1; }
:where(input, select, textarea):disabled { opacity: .6; }
:where(input:-webkit-autofill, input:-webkit-autofill:hover, input:-webkit-autofill:focus) {
  -webkit-text-fill-color: var(--vw-text);
  box-shadow: inset 0 0 0 1000px var(--vw-panel-2);
  caret-color: var(--vw-text);
  transition: background-color 9999s ease-out 0s;
}

/* --- primary buttons: white ink needs a compliant fill --- */
.btn.primary {
  background: var(--vw-accent-solid);
  border-color: var(--vw-accent-solid);
  color: var(--vw-accent-ink);
  box-shadow: 0 8px 20px -12px var(--vw-accent-glow);
}
.btn.primary:hover { background: var(--vw-accent-strong); border-color: var(--vw-accent-strong); }
.btn.primary:active { transform: translateY(1px); }
.btn-main {
  background: linear-gradient(90deg, var(--vw-accent-strong), var(--vw-accent-solid));
  color: var(--vw-accent-ink);
}
.btn-main:hover { filter: brightness(1.06); }

/* --- tables --- */
:where(table) { border-collapse: separate; border-spacing: 0; }
:where(tbody tr):hover { background: var(--vw-accent-soft); }
:where(thead th) {
  color: var(--vw-sub);
  font-weight: 700;
  letter-spacing: .02em;
  text-transform: none;
}

/* --- overlays --- */
:where(.sidebar-overlay, .drawer-backdrop, .modal-backdrop) {
  background: var(--vw-overlay);
  backdrop-filter: blur(7px) saturate(1.1);
}

/* --- scrollbars --- */
* { scrollbar-width: thin; scrollbar-color: var(--vw-scroll-thumb) transparent; }
::-webkit-scrollbar { width: 10px; height: 10px; }
::-webkit-scrollbar-track { background: transparent; }
::-webkit-scrollbar-thumb {
  background: var(--vw-scroll-thumb);
  border: 2px solid transparent;
  border-radius: var(--vw-radius-pill);
  background-clip: content-box;
}
::-webkit-scrollbar-thumb:hover { background: var(--vw-line-strong); background-clip: content-box; }

/* --- optical size floor ------------------------------------------------
   Persian micro-labels were set at 8–9px in several cards, which is below a
   comfortable reading size for the Arabic script (its diacritic-free letter
   forms need more vertical space than Latin).  Raise the floor to ~11px and
   let the intrinsic scale keep the hierarchy. */
html[data-vw-page] .rc-sub,
html[data-vw-page] .panel-head small,
html[data-vw-page] .diag-item small,
html[data-vw-page] .diag-item span,
html[data-vw-page] .client-main small,
html[data-vw-page] .client-tags span,
html[data-vw-page] .traffic-foot small,
html[data-vw-page] .connection-label,
html[data-vw-page] .conn-foot,
html[data-vw-page] .empty-client,
html[data-vw-page] .health-row,
html[data-vw-page] .security-strip span,
html[data-vw-page] .areg-hint,
html[data-vw-page] .areg-badge,
html[data-vw-page] .login-status,
html[data-vw-page] .foot {
  font-size: clamp(10px, .68rem, 12px);
  line-height: 1.65;
}
html[data-vw-page] :where(.panel-head small, .client-main small) {
  letter-spacing: 0;
}

/* --- touch ergonomics --------------------------------------------------- */
@media (pointer: coarse) {
  .vw-skip { min-height: 44px; display: inline-flex; align-items: center; }
  :where(.icon-btn, .btn.sm, .endpoint-btn, .tab) { min-height: 36px; }
  :where(.toggle-eye, .areg-close) { min-width: 36px; min-height: 36px; }
}

/* --- accessibility preferences --- */
@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after {
    animation-duration: .001ms !important;
    animation-iteration-count: 1 !important;
    transition-duration: .001ms !important;
    scroll-behavior: auto !important;
  }
  .vw-skip { transition: none; }
}
@media (prefers-contrast: more) {
  :root, [data-theme='dark'] { --vw-line: #46536f; --vw-line-2: #5a688a; --vw-sub-2: #a8b2c8; }
  [data-theme='light'] { --vw-line: #b6bed2; --vw-line-2: #98a2ba; --vw-sub-2: #3f4759; }
  :where(.card, .btn, input, select, .tab) { border-width: 1.5px; }
}
@media (forced-colors: active) {
  :where(.btn, .card, .tab) { border: 1px solid CanvasText; }
  .vw-skip { border: 2px solid CanvasText; }
}

/* --- print: reports should be readable on paper --- */
@media print {
  :where(.sidebar, .topbar, .toolbar, .toast-wrap, #toastWrap, .sidebar-overlay) {
    display: none !important;
  }
  body, html { background: #fff !important; color: #000 !important; }
  .body-wrap { overflow: visible !important; padding: 0 !important; }
  :where(.card, .panel, .mini-panel) { box-shadow: none !important; border: 1px solid #ccc !important; }
}
""".strip()


def design_system_css() -> str:
    return tokens_css() + "\n" + shared_css() + "\n"


# ---------------------------------------------------------------------------
# Injection
# ---------------------------------------------------------------------------

_HTML_TAG = re.compile(r"<html\b([^>]*)>", re.IGNORECASE)


def _tag_with_page(html: str, page: str) -> str:
    """Ensure ``data-vw-page`` is present on the ``<html>`` tag (idempotent)."""

    match = _HTML_TAG.search(html)
    if not match:
        return html
    attrs = match.group(1)
    if "data-vw-page" in attrs:
        return html
    replacement = f'<html{attrs} data-vw-page="{page}">'
    return html[: match.start()] + replacement + html[match.end() :]


def apply_design_system(html: str, *, page: str) -> str:
    """Inject the shared design-system layer into a rendered HTML page.

    Idempotent: calling it twice on the same document is a no-op.  The style
    block is placed at the end of ``<head>`` so that it wins the cascade over
    the page's own ``:root`` declarations while the page keeps ownership of its
    layout rules.
    """

    if not isinstance(html, str) or not html.strip():
        raise ValueError("apply_design_system() expects a non-empty HTML string")
    html = _tag_with_page(html, page)
    if f'id="{STYLE_ID}"' in html:
        return html
    block = (
        f'<style id="{STYLE_ID}" data-version="{DESIGN_SYSTEM_VERSION}">\n'
        f"{design_system_css()}"
        "</style>\n"
    )
    if "</head>" in html:
        return html.replace("</head>", block + "</head>", 1)
    if "<body" in html:
        return html.replace("<body", block + "<body", 1)
    return block + html


def resolved_tokens(theme: str = "dark") -> dict[str, str]:
    """Return the effective token map for a theme (shared + theme specific)."""

    if theme not in {"dark", "light"}:
        raise ValueError("theme must be 'dark' or 'light'")
    tokens = dict(SHARED)
    tokens.update(DARK if theme == "dark" else LIGHT)
    return tokens


def contract_results(theme: str = "dark") -> Iterable[tuple[str, float, float, bool]]:
    """Yield ``(label, ratio, minimum, passed)`` for the contrast contract."""

    tokens = resolved_tokens(theme)
    for label, fg, bg, minimum, _usage in CONTRAST_CONTRACT:
        ratio = contrast_ratio(tokens[fg], tokens[bg])
        yield label, ratio, minimum, ratio >= minimum
