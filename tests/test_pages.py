"""Guards for the two HTML documents that make up the panel UI."""

from __future__ import annotations

import re

import pytest

import pages
import theme


LOGIN = pages.LOGIN_HTML
DASHBOARD = pages.DASHBOARD_HTML


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_document_is_well_formed_enough(name, html):
    assert html.lstrip().startswith("<!DOCTYPE html>")
    assert html.count("<html") == 1
    assert html.count("</html>") == 1
    assert html.count("<body") == 1
    assert html.count("</body>") == 1
    assert html.count("<head") == 1
    assert html.count("</head>") == 1


@pytest.mark.parametrize("name,html,page", [("login", LOGIN, "login"), ("dashboard", DASHBOARD, "dashboard")])
def test_design_system_is_injected_once(name, html, page):
    assert html.count(f'id="{theme.STYLE_ID}"') == 1
    assert f'data-vw-page="{page}"' in html


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_style_and_script_tags_are_balanced(name, html):
    assert html.count("<style") == html.count("</style>")
    assert html.count("<script") == html.count("</script>")


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_design_system_block_comes_last(name, html):
    """Later :root declarations would silently win over the shared tokens."""

    last_style_open = html.rfind("<style")
    ds_style = html.index(f'id="{theme.STYLE_ID}"')
    assert ds_style > html.rfind("<style", 0, ds_style - 1), "design-system block is not the last <style>"
    assert abs(ds_style - last_style_open) < 64


def test_dashboard_has_a_skip_link_and_landmark():
    assert '<a class="vw-skip" href="#vw-main">' in DASHBOARD
    assert 'id="vw-main"' in DASHBOARD
    # the skip target must be reachable by keyboard
    assert re.search(r'id="vw-main"[^>]*tabindex="-1"', DASHBOARD)


def test_dashboard_toasts_are_announced():
    assert 'id="toastWrap"' in DASHBOARD
    assert re.search(r'id="toastWrap"[^>]*aria-live="polite"', DASHBOARD)
    assert re.search(r'id="toastWrap"[^>]*role="status"', DASHBOARD)


def test_theme_toggle_has_an_accessible_name():
    assert 'aria-label="تغییر پوسته / Toggle theme"' in DASHBOARD


def test_login_page_keeps_its_brand_tokens():
    """The login page is a hero screen; the shared layer must not flatten it."""

    assert "--bg:#08050f" in LOGIN
    assert "radial-gradient" in LOGIN


def _i18n_dicts(source: str, marker: str) -> tuple[str, str]:
    """Extract the fa/en blocks of a JS dictionary and return their key sets."""

    start = source.index(marker)
    block_start = source.index("{", start)
    depth = 0
    end = block_start
    for end in range(block_start, len(source)):
        char = source[end]
        if char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 0:
                break
    block = source[block_start : end + 1]

    def keys_for(lang: str) -> str:
        match = re.search(rf"\b{lang}\s*:\s*\{{", block)
        assert match, f"{lang} dictionary missing"
        depth = 0
        for index in range(match.end() - 1, len(block)):
            char = block[index]
            if char == "{":
                depth += 1
            elif char == "}":
                depth -= 1
                if depth == 0:
                    return block[match.end() - 1 : index + 1]
        raise AssertionError("unbalanced dictionary")

    return keys_for("fa"), keys_for("en")


def _keys(block: str) -> set[str]:
    return set(re.findall(r"[{,]\s*([A-Za-z0-9_]+)\s*:", block))


@pytest.mark.parametrize(
    "source,marker,label",
    [(LOGIN, "var I18N =", "login"), (DASHBOARD, "var DASH_I18N =", "dashboard")],
)
def test_translation_dictionaries_have_parity(source, marker, label):
    fa, en = _i18n_dicts(source, marker)
    fa_keys, en_keys = _keys(fa), _keys(en)
    assert fa_keys, f"{label}: no keys found"
    assert fa_keys == en_keys, f"{label}: missing en={sorted(fa_keys - en_keys)} missing fa={sorted(en_keys - fa_keys)}"


@pytest.mark.parametrize(
    "source,marker,label",
    [(LOGIN, "var I18N =", "login"), (DASHBOARD, "var DASH_I18N =", "dashboard")],
)
def test_persian_copy_uses_persian_digits(source, marker, label):
    fa, _en = _i18n_dicts(source, marker)
    offenders = [
        value
        for value in re.findall(r"(?<!\w)[A-Za-z0-9_]+\s*:\s*(['\"])(.*?)\1", fa)
        for value in [value[1]]
        if re.search(r"[0-9]", value)
    ]
    assert offenders == [], f"{label}: ASCII digits in Persian copy: {offenders}"


@pytest.mark.parametrize(
    "source,marker,label",
    [(LOGIN, "var I18N =", "login"), (DASHBOARD, "var DASH_I18N =", "dashboard")],
)
def test_every_i18n_key_in_markup_exists(source, marker, label):
    fa, en = _i18n_dicts(source, marker)
    known = _keys(fa) | _keys(en)
    used = set(re.findall(r"data-i18n(?:-placeholder)?=\"([^\"]+)\"", source))
    missing = sorted(used - known)
    assert missing == [], f"{label}: markup keys without translations: {missing}"


DYNAMIC_IDS = {"mBase", "mNetwork", "mSecurity"}  # created at runtime by the link drawer


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_ids_are_unique(name, html):
    """Duplicate ids silently break getElementById and label/for wiring."""

    ids = re.findall(r'id="([A-Za-z0-9_-]+)"', html)
    duplicates = {value for value in ids if ids.count(value) > 1}
    assert duplicates == set(), f"{name}: duplicate ids {sorted(duplicates)}"


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_every_getelementbyid_target_exists(name, html):
    markup_ids = set(re.findall(r'id="([A-Za-z0-9_-]+)"', html))
    referenced = set(re.findall(r"getElementById\(\s*['\"]([A-Za-z0-9_-]+)['\"]\s*\)", html))
    missing = sorted(referenced - markup_ids - DYNAMIC_IDS)
    assert missing == [], f"{name}: JS looks up ids that do not exist: {missing}"


@pytest.mark.parametrize("name,html", [("login", LOGIN), ("dashboard", DASHBOARD)])
def test_no_unclosed_html_comments(name, html):
    assert html.count("<!--") == html.count("-->"), f"{name}: unbalanced HTML comments"
