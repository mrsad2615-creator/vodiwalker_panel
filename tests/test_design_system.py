"""Unit tests for the design system (theme.py)."""

from __future__ import annotations

import re

import pytest

import theme


def test_contrast_of_black_and_white_is_maximal():
    assert theme.contrast_ratio("#000000", "#ffffff") == 21.0
    assert theme.contrast_ratio("#ffffff", "#000000") == 21.0


def test_contrast_of_identical_colours_is_one():
    assert theme.contrast_ratio("#123456", "#123456") == 1.0


def test_hex_normalisation_accepts_short_form():
    assert theme.contrast_ratio("#fff", "#000") == 21.0


@pytest.mark.parametrize("bad", ["", "fff", "#12345", "#zzzzzz", "rgb(0,0,0)"])
def test_invalid_colour_is_rejected(bad):
    with pytest.raises(ValueError):
        theme.relative_luminance(bad)


@pytest.mark.parametrize("theme_name", ["dark", "light"])
def test_every_contract_pair_meets_its_threshold(theme_name):
    failures = [
        (label, ratio, minimum)
        for label, ratio, minimum, passed in theme.contract_results(theme_name)
        if not passed
    ]
    assert failures == [], f"{theme_name}: contrast regressions {failures}"


@pytest.mark.parametrize("theme_name", ["dark", "light"])
def test_text_pairs_are_above_wcag_aa(theme_name):
    tokens = theme.resolved_tokens(theme_name)
    for label, fg, bg, minimum, usage in theme.CONTRAST_CONTRACT:
        if usage != "text":
            continue
        assert minimum >= 4.5, f"{label} claims text usage but minimum {minimum}"
        ratio = theme.contrast_ratio(tokens[fg], tokens[bg])
        assert ratio >= 4.5, f"{theme_name}/{label} = {ratio}:1"


def test_resolved_tokens_rejects_unknown_theme():
    with pytest.raises(ValueError):
        theme.resolved_tokens("sepia")


def test_shared_and_theme_tokens_do_not_collide_silently():
    """A theme may only override a shared token deliberately (documented)."""

    overlap = set(theme.SHARED) & (set(theme.DARK) | set(theme.LIGHT))
    assert overlap == set(), f"unexpected overlap: {sorted(overlap)}"


def test_both_themes_declare_the_same_tokens():
    assert set(theme.DARK) == set(theme.LIGHT)


def test_all_tokens_are_css_custom_properties():
    for mapping in (theme.SHARED, theme.DARK, theme.LIGHT):
        for name in mapping:
            assert name.startswith("--"), name
            assert re.fullmatch(r"--[a-z0-9-]+", name), name


def test_apply_design_system_is_idempotent():
    html = "<html lang='fa'><head><title>x</title></head><body>hi</body></html>"
    once = theme.apply_design_system(html, page="login")
    twice = theme.apply_design_system(once, page="login")
    assert once == twice
    assert once.count(f'id="{theme.STYLE_ID}"') == 1


def test_apply_design_system_marks_the_page():
    html = "<html lang='fa' dir='rtl'><head></head><body></body></html>"
    out = theme.apply_design_system(html, page="dashboard")
    assert 'data-vw-page="dashboard"' in out
    assert out.count("<html") == 1


def test_apply_design_system_rejects_empty_input():
    with pytest.raises(ValueError):
        theme.apply_design_system("", page="login")


def test_apply_design_system_works_without_head():
    out = theme.apply_design_system("<body>only</body>", page="login")
    assert f'id="{theme.STYLE_ID}"' in out
    assert out.index("<style") < out.index("<body")


def test_style_block_is_emitted_after_page_css():
    """The shared layer must win the cascade over a page's own :root."""

    html = "<html><head><style>:root{--bg:#000}</style></head><body></body></html>"
    out = theme.apply_design_system(html, page="dashboard")
    assert out.index("--bg:#000") < out.index(f'id="{theme.STYLE_ID}"')


def test_design_system_css_declares_what_it_uses():
    css = theme.design_system_css()
    declared = set(re.findall(r"(--vw-[a-z0-9-]+)\s*:", css))
    used = set(re.findall(r"var\(\s*(--vw-[a-z0-9-]+)", css))
    assert used - declared == set(), f"undefined: {sorted(used - declared)}"


def test_accessibility_rules_are_present():
    css = theme.shared_css()
    for needle in (
        ":focus-visible",
        "prefers-reduced-motion",
        "prefers-contrast",
        "forced-colors",
        "@media print",
        "::selection",
        ".vw-skip",
    ):
        assert needle in css, needle
