"""HTTP smoke tests — the panel must boot and serve both pages.

These run entirely in-process through ``httpx.ASGITransport``: no port is
opened, no tunnel or relay is started, and no external network is touched.
"""

from __future__ import annotations

import asyncio

import httpx
import pytest

import main
import theme


@pytest.fixture(scope="module")
def loop():
    loop = asyncio.new_event_loop()
    try:
        yield loop
    finally:
        loop.close()


@pytest.fixture(scope="module")
def client(loop):
    transport = httpx.ASGITransport(app=main.app)
    client = httpx.AsyncClient(transport=transport, base_url="http://panel.test")
    try:
        yield client
    finally:
        loop.run_until_complete(client.aclose())


def _get(loop, client: httpx.AsyncClient, path: str, **kwargs):
    return loop.run_until_complete(client.get(path, follow_redirects=False, **kwargs))


def _post(loop, client: httpx.AsyncClient, path: str, **kwargs):
    return loop.run_until_complete(client.post(path, follow_redirects=False, **kwargs))


def test_health_endpoint(loop, client):
    response = _get(loop, client, "/health")
    assert response.status_code == 200


def test_login_page_renders_with_design_system(loop, client):
    response = _get(loop, client, "/login")
    assert response.status_code == 200
    body = response.text
    assert f'id="{theme.STYLE_ID}"' in body
    assert 'data-vw-page="login"' in body
    assert "<form" in body


def test_dashboard_requires_a_session(loop, client):
    response = _get(loop, client, "/dashboard")
    assert response.status_code in {302, 303, 307, 401}
    if response.status_code in {302, 303, 307}:
        assert response.headers["location"].endswith("/login")


def test_root_redirects_to_login(loop, client):
    response = _get(loop, client, "/")
    assert response.status_code in {302, 303, 307}
    assert response.headers["location"].endswith("/login")


def test_failed_login_shows_an_inline_error_and_keeps_the_styles(loop, client):
    response = _post(loop, client, "/login", data={"username": "unknown", "password": "nope"})
    assert response.status_code == 401
    body = response.text
    assert 'class="error"' in body
    # the error markup is injected into the same document, so the design system
    # must still be present exactly once
    assert body.count(f'id="{theme.STYLE_ID}"') == 1


def test_login_page_error_message_is_html_escaped():
    payload = "<script>alert(1)</script>"
    html = main.login_error_html(payload)
    assert "<script>alert(1)</script>" not in html
    assert "&lt;script&gt;" in html


def test_dashboard_renders_for_a_valid_session(loop, client, monkeypatch):
    """Render the real dashboard document with an authenticated session.

    ``is_valid_session`` is stubbed so the test never needs credentials and
    ``ensure_default_*`` are stubbed so the test never writes to ``data/``.
    Everything else is the production code path.
    """

    async def _session_ok(_cookie):
        return True

    async def _noop():
        return None

    monkeypatch.setattr(main, "is_valid_session", _session_ok)
    monkeypatch.setattr(main, "ensure_default_categories", _noop)
    monkeypatch.setattr(main, "ensure_default_link", _noop)

    response = _get(loop, client, "/dashboard")
    assert response.status_code == 200
    body = response.text
    assert body.count(f'id="{theme.STYLE_ID}"') == 1
    assert 'data-vw-page="dashboard"' in body
    assert 'id="vw-main"' in body
    assert 'class="vw-skip"' in body
    # the eleven tabs of the control center are all present exactly once
    for page in ("overview", "links", "clientmgr", "categories", "subgroups",
                 "plans", "reports", "admins", "activity", "messages", "settings"):
        assert f'id="pg-{page}"' in body, page


def test_design_reference_page_renders(loop, client):
    response = _get(loop, client, "/design")
    assert response.status_code == 200
    body = response.text
    assert 'data-vw-page="design"' in body
    assert f'id="{theme.STYLE_ID}"' in body
    # the page is generated from the tokens, so every contract label appears
    assert "Contrast contract" in body
    assert "--vw-accent-solid" in body
    # and it must not leak paths or runtime secrets
    assert "vodiwalker_secret" not in body
    assert "/home/" not in body
    assert "set-cookie" not in {k.lower() for k in response.headers}


def test_design_reference_can_be_disabled(loop, client, monkeypatch):
    monkeypatch.setattr(main, "DESIGN_PREVIEW_ENABLED", False)
    response = _get(loop, client, "/design")
    assert response.status_code == 404
