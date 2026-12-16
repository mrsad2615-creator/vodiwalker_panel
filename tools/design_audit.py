#!/usr/bin/env python3
"""Static audit for the VodiWalker panel's CSS and design tokens.

Checks (all offline, no browser required):

1. **Parse errors** – every ``<style>`` block must parse cleanly.
2. **Undefined custom properties** – every ``var(--x)`` must resolve to a
   declaration that exists in the page or in the shared design-system layer.
3. **Token drift** – the same custom property declared twice inside one style
   block with different values (a classic copy-paste regression).
4. **Contrast contract** – every foreground/background pair in
   :data:`theme.CONTRAST_CONTRACT` must meet its WCAG threshold in both themes,
   using the *effective* (design-system) values.
5. **Hygiene counters** – ``!important`` usage and duplicated selectors, as
   warnings rather than failures.

Usage::

    python tools/design_audit.py            # human report, non-zero on failure
    python tools/design_audit.py --json     # machine-readable
    python tools/design_audit.py --strict   # warnings become failures
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

import tinycss2  # noqa: E402

import design_preview  # noqa: E402
import pages  # noqa: E402
import theme  # noqa: E402

STYLE_BLOCK = re.compile(r"<style([^>]*)>(.*?)</style>", re.DOTALL | re.IGNORECASE)
CUSTOM_PROP = re.compile(r"^--[A-Za-z0-9_-]+$")
VAR_USE = re.compile(r"var\(\s*(--[A-Za-z0-9_-]+)\s*(,)?")
ULAMARK = re.compile(r"!important", re.IGNORECASE)


@dataclass
class Finding:
    level: str  # "error" | "warning" | "info"
    code: str
    message: str
    where: str = ""


@dataclass
class Report:
    findings: list[Finding] = field(default_factory=list)
    blocks: int = 0
    rules: int = 0
    custom_properties: int = 0
    var_usages: int = 0
    important_count: int = 0

    def add(self, level: str, code: str, message: str, where: str = "") -> None:
        self.findings.append(Finding(level, code, message, where))

    def errors(self) -> list[Finding]:
        return [f for f in self.findings if f.level == "error"]

    def warnings(self) -> list[Finding]:
        return [f for f in self.findings if f.level == "warning"]

    def as_dict(self) -> dict:
        return {
            "blocks": self.blocks,
            "rules": self.rules,
            "custom_properties": self.custom_properties,
            "var_usages": self.var_usages,
            "important": self.important_count,
            "errors": [f.__dict__ for f in self.errors()],
            "warnings": [f.__dict__ for f in self.warnings()],
            "contrast": [
                {
                    "theme": theme_name,
                    "label": label,
                    "ratio": ratio,
                    "minimum": minimum,
                    "passed": passed,
                    **context,
                }
                for theme_name in ("dark", "light")
                for label, ratio, minimum, passed, context in _contrast_rows(theme_name)
            ],
        }


def collect_sources() -> dict[str, str]:
    """Return ``{label: css}`` — one entry per ``<style>`` block.

    The injected design-system block is reported once, under ``theme.py``; the
    page entries therefore only contain the CSS the templates own.
    """

    sources: dict[str, str] = {"theme.py": theme.design_system_css()}
    for page_label, html in (
        ("pages.py:LOGIN_HTML", pages.LOGIN_HTML),
        ("pages.py:DASHBOARD_HTML", pages.DASHBOARD_HTML),
        ("design_preview.py", design_preview.render_design_preview()),
    ):
        blocks = STYLE_BLOCK.findall(html)
        if not blocks:
            raise SystemExit(f"no <style> block found in {page_label}")
        index = 0
        for attrs, css in blocks:
            if f'id="{theme.STYLE_ID}"' in attrs:
                continue  # analysed once, as theme.py
            index += 1
            sources[f"{page_label}#{index}"] = css
    return sources


def _contrast_rows(theme_name: str):
    tokens = theme.resolved_tokens(theme_name)
    for label, fg, bg, minimum, usage in theme.CONTRAST_CONTRACT:
        ratio = theme.contrast_ratio(tokens[fg], tokens[bg])
        yield label, ratio, minimum, ratio >= minimum, {
            "foreground": f"{fg}={tokens[fg]}",
            "background": f"{bg}={tokens[bg]}",
            "usage": usage,
        }


def audit() -> Report:
    report = Report()

    # ---- 1. the shared layer must actually be injected -------------------
    for label, html in (
        ("LOGIN_HTML", pages.LOGIN_HTML),
        ("DASHBOARD_HTML", pages.DASHBOARD_HTML),
    ):
        if f'id="{theme.STYLE_ID}"' not in html:
            report.add("error", "DS_MISSING", f"{label} does not include the design-system layer")
        elif html.count(f'id="{theme.STYLE_ID}"') > 1:
            report.add("error", "DS_DUPLICATE", f"{label} includes the design-system layer twice")

    # ---- 2. parse + collect declarations --------------------------------
    declared: set[str] = set()
    per_block_values: dict[tuple[str, str], str] = {}
    selector_counts: dict[str, int] = {}  # keyed by "source\u0000selector"

    for name, css in collect_sources().items():
        blocks = tinycss2.parse_stylesheet(css, skip_comments=True, skip_whitespace=True)
        report.blocks += 1
        for node in blocks:
            if node.type == "error":
                report.add(
                    "error",
                    "CSS_PARSE",
                    f"invalid CSS at line {node.source_line}: {node.message}",
                    name,
                )
                continue
            if node.type != "qualified-rule":
                continue
            report.rules += 1
            selector_text = tinycss2.serialize(node.prelude).strip()
            key_selector = f"{name}\u0000{selector_text}"
            selector_counts[key_selector] = selector_counts.get(key_selector, 0) + 1
            declarations = tinycss2.parse_declaration_list(
                node.content, skip_comments=True, skip_whitespace=True
            )
            for decl in declarations:
                if decl.type == "error":
                    report.add(
                        "error",
                        "CSS_DECL",
                        f"invalid declaration near {tinycss2.serialize(decl).strip()[:80]!r}",
                        name,
                    )
                    continue
                if decl.type != "declaration":
                    continue
                value_text = tinycss2.serialize(decl.value)
                if ULAMARK.search(value_text):
                    report.important_count += 1
                if not CUSTOM_PROP.match(decl.name):
                    continue
                report.custom_properties += 1
                declared.add(decl.name)
                key = (f"{name}\u0000{selector_text}", decl.name)
                value = value_text.strip()
                previous = per_block_values.get(key)
                if previous is not None and previous != value:
                    report.add(
                        "warning",
                        "TOKEN_DRIFT",
                        f"{decl.name} declared twice in one rule: {previous!r} then {value!r}",
                        f"{name} · {selector_text[:60]}",
                    )
                per_block_values.setdefault(key, value)

    # ---- 3. undefined custom properties --------------------------------
    for name, css in collect_sources().items():
        for match in VAR_USE.finditer(css):
            report.var_usages += 1
            prop = match.group(1)
            has_fallback = bool(match.group(2))
            if prop not in declared and not has_fallback:
                report.add(
                    "error",
                    "VAR_UNDEFINED",
                    f"var({prop}) is used but never declared",
                    name,
                )

    # ---- 4. contrast contract ------------------------------------------
    for theme_name in ("dark", "light"):
        for label, ratio, minimum, passed, context in _contrast_rows(theme_name):
            if not passed:
                report.add(
                    "error",
                    "CONTRAST",
                    f"[{theme_name}] {label}: {ratio}:1 < {minimum}:1 "
                    f"({context['foreground']} on {context['background']})",
                )

    # ---- 5. hygiene -----------------------------------------------------
    for selector, count in selector_counts.items():
        if count > 2 and selector and not selector.startswith("@"):
            report.add(
                "warning",
                "SELECTOR_REPEAT",
                f"selector declared {count}× in one stylesheet: {selector.split(chr(0))[-1][:70]}",
            )
    if report.important_count > 40:
        report.add(
            "warning",
            "IMPORTANT_INFLATION",
            f"{report.important_count} !important declarations — consider specificity instead",
        )
    return report


def _print_human(report: Report) -> None:
    print("VodiWalker design audit")
    print("=" * 60)
    print(
        f"sources={report.blocks}  rules={report.rules}  "
        f"custom-props={report.custom_properties}  var()={report.var_usages}  "
        f"!important={report.important_count}"
    )
    print()
    print("Contrast contract (WCAG 2.1 AA):")
    for theme_name in ("dark", "light"):
        for label, ratio, minimum, passed, context in _contrast_rows(theme_name):
            mark = "PASS" if passed else "FAIL"
            print(f"  [{mark}] {theme_name:5s} {label:24s} {ratio:6.2f} : 1  (min {minimum})")
    print()
    errors = report.errors()
    warnings = report.warnings()
    if errors:
        print(f"Errors ({len(errors)}):")
        for finding in errors:
            print(f"  ✗ [{finding.code}] {finding.message}" + (f"  ({finding.where})" if finding.where else ""))
    if warnings:
        print(f"Warnings ({len(warnings)}):")
        for finding in warnings:
            print(f"  ! [{finding.code}] {finding.message}" + (f"  ({finding.where})" if finding.where else ""))
    if not errors and not warnings:
        print("No findings. CSS and tokens are consistent. ✔")
    elif not errors:
        print("No errors. ✔")
    else:
        print(f"{len(errors)} error(s) must be fixed. ✗")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", action="store_true", help="emit JSON instead of text")
    parser.add_argument("--strict", action="store_true", help="treat warnings as failures")
    args = parser.parse_args(argv)

    report = audit()

    if args.json:
        print(json.dumps(report.as_dict(), ensure_ascii=False, indent=2))
    else:
        _print_human(report)

    if report.errors():
        return 1
    if args.strict and report.warnings():
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
