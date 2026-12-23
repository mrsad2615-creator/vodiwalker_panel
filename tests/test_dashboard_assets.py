"""Regression checks for the versioned VodiWalker dashboard shell and assets."""

import csv
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import tempfile
import unittest
from collections import deque
from pathlib import Path
from unittest.mock import AsyncMock, patch

# Keep test imports isolated from a real deployment's data volume and credentials.
_TEST_DATA = tempfile.TemporaryDirectory(prefix="vodiwalker-panel-tests-")
os.environ.pop("RAILWAY_VOLUME_MOUNT_PATH", None)
os.environ.pop("TELEGRAM_BOT_TOKEN", None)
os.environ.pop("TELEGRAM_ADMIN_IDS", None)
os.environ["DATA_DIR"] = _TEST_DATA.name
os.environ["SECRET_KEY"] = "unit-test-only-secret"
os.environ["ADMIN_PASSWORD"] = "unit-test-only-admin-password"
os.environ["CORS_ALLOWED_ORIGINS"] = "https://console.example.test"

import httpx
from starlette.requests import Request

import main
import pages
import telegram_bot


def _legacy_hash(password: str) -> str:
    return hashlib.sha256((password + main.SECRET_KEY).encode("utf-8")).hexdigest()


def _request_scope(
    *,
    host: str = "internal.example.test:8000",
    scheme: str = "http",
    client_ip: str = "198.51.100.20",
    extra_headers: dict[str, str] | None = None,
) -> Request:
    headers = [(b"host", host.encode("ascii"))]
    for name, value in (extra_headers or {}).items():
        headers.append((name.lower().encode("ascii"), value.encode("ascii")))
    return Request(
        {
            "type": "http",
            "http_version": "1.1",
            "method": "GET",
            "scheme": scheme,
            "path": "/",
            "raw_path": b"/",
            "query_string": b"",
            "headers": headers,
            "server": ("internal.example.test", 8000),
            "client": (client_ip, 45678),
        }
    )


class ForwardedHeaderTrustTests(unittest.IsolatedAsyncioTestCase):
    async def test_untrusted_client_cannot_choose_forwarded_origin_or_transport_security(self):
        request = _request_scope(
            extra_headers={
                "x-forwarded-proto": "https",
                "x-forwarded-host": "attacker.example.test",
            }
        )
        with (
            patch.object(main, "TRUSTED_PROXY_NETWORKS", ()),
            patch.dict(main.CONFIG, {"public_base_url": ""}),
            patch.dict(os.environ, {"RAILWAY_PUBLIC_DOMAIN": ""}),
        ):
            self.assertIsNone(main._trusted_forwarded_header(request, "x-forwarded-proto"))
            self.assertEqual(main._request_origin(request), "http://internal.example.test:8000")
            self.assertEqual(main.get_host(request), "internal.example.test")

            cookie_response = main.Response()
            main.set_auth_cookie(cookie_response, request, "session-token")
            self.assertNotIn("; secure", cookie_response.headers["set-cookie"].lower())

            async def endpoint(_request):
                return main.Response("ok")

            response = await main.secure_response_middleware(request, endpoint)
            self.assertNotIn("strict-transport-security", response.headers)

    async def test_explicitly_trusted_proxy_headers_control_canonical_origin_and_security(self):
        request = _request_scope(
            client_ip="10.20.30.40",
            extra_headers={
                "x-forwarded-proto": "https",
                "x-forwarded-host": "panel.example.test",
            },
        )
        with (
            patch.object(main, "TRUSTED_PROXY_NETWORKS", (main.ipaddress.ip_network("10.0.0.0/8"),)),
            patch.dict(main.CONFIG, {"public_base_url": ""}),
            patch.dict(os.environ, {"RAILWAY_PUBLIC_DOMAIN": ""}),
        ):
            self.assertTrue(main._request_is_from_trusted_proxy(request))
            self.assertEqual(main._request_origin(request), "https://panel.example.test")
            self.assertEqual(main.get_host(request), "panel.example.test")

            cookie_response = main.Response()
            main.set_auth_cookie(cookie_response, request, "session-token")
            self.assertIn("; secure", cookie_response.headers["set-cookie"].lower())

            async def endpoint(_request):
                return main.Response("ok")

            response = await main.secure_response_middleware(request, endpoint)
            self.assertIn("strict-transport-security", response.headers)

    async def test_railway_canonical_domain_keeps_https_security_without_proxy_trust(self):
        request = _request_scope(extra_headers={"x-forwarded-proto": "http"})
        with (
            patch.object(main, "TRUSTED_PROXY_NETWORKS", ()),
            patch.dict(main.CONFIG, {"public_base_url": ""}),
            patch.dict(os.environ, {"RAILWAY_PUBLIC_DOMAIN": "panel.example.test"}),
        ):
            self.assertEqual(main._request_origin(request), "http://internal.example.test:8000")
            self.assertEqual(main.get_host(request), "panel.example.test")

            cookie_response = main.Response()
            main.set_auth_cookie(cookie_response, request, "session-token")
            self.assertIn("; secure", cookie_response.headers["set-cookie"].lower())

            async def endpoint(_request):
                return main.Response("ok")

            response = await main.secure_response_middleware(request, endpoint)
            self.assertIn("strict-transport-security", response.headers)

    async def test_client_ip_headers_are_ignored_or_walked_from_the_trusted_edge(self):
        request = _request_scope(extra_headers={"x-forwarded-for": "203.0.113.99"})
        with patch.object(main, "TRUSTED_PROXY_NETWORKS", ()):
            self.assertEqual(main.client_ip(request), "198.51.100.20")

        trusted_request = _request_scope(
            client_ip="10.20.30.40",
            extra_headers={
                "x-forwarded-for": "198.51.100.250, 203.0.113.44, 10.1.1.7",
                "x-real-ip": "192.0.2.22",
            },
        )
        with patch.object(main, "TRUSTED_PROXY_NETWORKS", (main.ipaddress.ip_network("10.0.0.0/8"),)):
            self.assertEqual(main.client_ip(trusted_request), "203.0.113.44")


class DashboardAssetTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.client = httpx.AsyncClient(
            transport=httpx.ASGITransport(app=main.app),
            base_url="http://panel.test",
        )

    async def asyncTearDown(self):
        await self.client.aclose()

    def _set_session(self, token: str):
        self.client.cookies.set(main.SESSION_COOKIE, token)

    async def test_fingerprinted_stylesheet_is_served_same_origin(self):
        self.assertRegex(pages.PREMIUM_CSS_URL, r"^/static/vodiwalker-premium\.css\?v=[a-f0-9]{12}$")
        self.assertIn(f'href="{pages.PREMIUM_CSS_URL}"', pages.LOGIN_HTML)
        self.assertIn(f'href="{pages.PREMIUM_CSS_URL}"', pages.DASHBOARD_HTML)
        self.assertNotIn("{PREMIUM_CSS_URL}", pages.LOGIN_HTML + pages.DASHBOARD_HTML)

        response = await self.client.get(pages.PREMIUM_CSS_URL)
        self.assertEqual(response.status_code, 200)
        self.assertIn("text/css", response.headers.get("content-type", ""))
        self.assertIn("ETag", response.headers)
        self.assertIn("immutable", response.headers.get("cache-control", ""))
        self.assertIn("body.vodiwalker-dashboard", response.text)
        self.assertIn("prefers-reduced-motion", response.text)

    async def test_subscription_qr_assets_are_local_and_do_not_expose_links(self):
        for asset_url in (pages.QR_CODE_JS_URL, pages.QR_CODE_UTF8_JS_URL):
            self.assertRegex(
                asset_url,
                r"^/static/vendor/qrcode-generator(?:-utf8)?-1\.4\.4\.js\?v=[a-f0-9]{12}$",
            )
            asset = await self.client.get(asset_url)
            self.assertEqual(asset.status_code, 200)
            self.assertIn("javascript", asset.headers.get("content-type", ""))
            self.assertIn("immutable", asset.headers.get("cache-control", ""))
            self.assertIn("Kazuhiko Arase", asset.text)

        self.assertIn(f'src="{pages.QR_CODE_JS_URL}"', pages.DASHBOARD_HTML)
        self.assertIn(f'src="{pages.QR_CODE_UTF8_JS_URL}"', pages.DASHBOARD_HTML)
        self.assertIn(f'<script src="{pages.QR_CODE_JS_URL}">', main.PUBLIC_SUB_HTML)
        self.assertIn(f'<script src="{pages.QR_CODE_UTF8_JS_URL}">', main.PUBLIC_SUB_HTML)
        self.assertIn("localQrSvg", pages.DASHBOARD_HTML)
        self.assertNotIn("api.qrserver.com", pages.DASHBOARD_HTML + main.PUBLIC_SUB_HTML)
        self.assertNotIn("cdn.jsdelivr.net/npm/qrcode-generator", pages.DASHBOARD_HTML + main.PUBLIC_SUB_HTML)
        self.assertNotIn("__QR_CODE_", pages.DASHBOARD_HTML + main.PUBLIC_SUB_HTML)

        with patch.object(main, "SUBS", {"qr-test-id": {"uuid_key": "local-qr-key"}}):
            group_page = await self.client.get("/p/local-qr-key")
        self.assertEqual(group_page.status_code, 200)
        self.assertIn(f'<script src="{pages.QR_CODE_JS_URL}">', group_page.text)

        with patch.dict(
            main.LINKS,
            {
                "local-qr-test": {
                    "active": True,
                    "label": "QR test",
                    "protocol": "vless",
                    "expires_at": "",
                    "used_bytes": 0,
                    "limit_bytes": 0,
                },
            },
        ):
            page = await self.client.get("/subscription/local-qr-test")
            info_page = await self.client.get("/info/local-qr-test")

        for rendered_page in (page, info_page):
            self.assertEqual(rendered_page.status_code, 200)
            self.assertIn(f'src="{pages.QR_CODE_JS_URL}"', rendered_page.text)
            self.assertIn(f'src="{pages.QR_CODE_UTF8_JS_URL}"', rendered_page.text)
            self.assertNotIn("api.qrserver.com", rendered_page.text)
            self.assertNotIn("__QR_CODE_", rendered_page.text)
        self.assertIn("renderSubscriptionQr(SUB_URL)", page.text)
        self.assertIn("qrFor(VLESS)", info_page.text)

        node = shutil.which("node")
        if node:
            html_pages = {
                "dashboard": pages.DASHBOARD_HTML,
                "group subscription": group_page.text,
                "subscription portal": page.text,
                "client info": info_page.text,
            }
            for page_name, html in html_pages.items():
                scripts = re.findall(r"<script\b[^>]*>(.*?)</script\s*>", html, flags=re.IGNORECASE | re.DOTALL)
                for script_index, script in enumerate(scripts):
                    if not script.strip():
                        continue
                    with tempfile.NamedTemporaryFile(mode="w", suffix=".js", encoding="utf-8") as source:
                        source.write(script)
                        source.flush()
                        checked = subprocess.run(
                            [node, "--check", source.name],
                            capture_output=True,
                            text=True,
                            timeout=10,
                            check=False,
                        )
                    self.assertEqual(
                        checked.returncode,
                        0,
                        f"Invalid inline JavaScript in {page_name} script {script_index}: {checked.stderr}",
                    )

    async def test_security_headers_csrf_and_exact_cors_allowlist(self):
        page = await self.client.get("/login")
        self.assertEqual(page.headers.get("cache-control"), "no-store")
        self.assertEqual(page.headers.get("x-content-type-options"), "nosniff")
        self.assertEqual(page.headers.get("referrer-policy"), "no-referrer")
        self.assertEqual(len(page.headers.get("x-request-id", "")), 24)

        token = await main.create_session("owner", "owner")
        self._set_session(token)
        blocked = await self.client.post(
            "/api/logout",
            headers={"Origin": "https://evil.example.test"},
        )
        self.assertEqual(blocked.status_code, 403)
        self.assertTrue(await main.is_valid_session(token))

        same_origin = await self.client.post(
            "/api/logout",
            headers={"Origin": "http://panel.test"},
        )
        self.assertEqual(same_origin.status_code, 200)
        self.assertFalse(await main.is_valid_session(token))

        preflight = await self.client.options(
            "/api/logout",
            headers={
                "Origin": "https://console.example.test",
                "Access-Control-Request-Method": "POST",
                "Access-Control-Request-Headers": "content-type",
            },
        )
        self.assertEqual(preflight.status_code, 200)
        self.assertEqual(
            preflight.headers.get("access-control-allow-origin"),
            "https://console.example.test",
        )
        self.assertEqual(preflight.headers.get("access-control-allow-credentials"), "true")

        external_token = await main.create_session("owner", "owner")
        self._set_session(external_token)
        allowed = await self.client.post(
            "/api/logout",
            headers={"Origin": "https://console.example.test"},
        )
        self.assertEqual(allowed.status_code, 200)
        self.assertEqual(
            allowed.headers.get("access-control-allow-origin"),
            "https://console.example.test",
        )

    async def test_health_separates_liveness_from_readiness(self):
        with patch.object(main, "APP_READY", False), patch.object(main, "http_client", None):
            live = await self.client.get("/health/live")
            not_ready = await self.client.get("/health/ready")
        self.assertEqual(live.status_code, 200)
        self.assertEqual(live.json()["status"], "alive")
        self.assertEqual(not_ready.status_code, 503)

        with patch.object(main, "APP_READY", True), patch.object(main, "http_client", object()):
            ready = await self.client.get("/health/ready")
        self.assertEqual(ready.status_code, 200)
        self.assertEqual(ready.json()["status"], "ready")

    async def test_global_errors_are_redacted_from_api_and_error_feed(self):
        scope = {
            "type": "http",
            "asgi": {"version": "3.0"},
            "http_version": "1.1",
            "method": "GET",
            "scheme": "https",
            "path": "/api/private-test",
            "raw_path": b"/api/private-test",
            "query_string": b"pw=query-secret",
            "headers": [(b"host", b"panel.test")],
            "server": ("panel.test", 443),
            "client": ("127.0.0.1", 12345),
        }
        request = Request(scope)
        with (
            patch.object(main, "stats", dict(main.stats)),
            patch.object(main, "error_logs", deque(maxlen=100)),
            patch.object(main.logger, "exception"),
        ):
            response = await main.global_exception_handler(
                request,
                RuntimeError("private-exception-secret"),
            )
            body = json.loads(response.body)
            self.assertEqual(response.status_code, 500)
            self.assertEqual(body["error"], "Internal server error")
            response_text = response.body.decode("utf-8")
            self.assertNotIn("private-exception-secret", response_text)
            self.assertNotIn("query-secret", response_text)
            self.assertNotIn("private-exception-secret", main.error_logs[-1]["error"])
            self.assertNotIn("query-secret", json.dumps(main.error_logs[-1]))
            self.assertEqual(body["request_id"], response.headers["x-request-id"])

    async def test_csv_export_quotes_cells_and_neutralizes_spreadsheet_formulas(self):
        token = await main.create_session("owner", "owner")
        self._set_session(token)
        dangerous_label = '=HYPERLINK("https://attacker.test","open"),line\nnext'
        link = {
            "label": dangerous_label,
            "protocol": "vless-ws",
            "used_bytes": 123,
            "limit_bytes": 456,
            "expires_at": "2026-12-31",
            "created_at": "2026-12-01",
        }
        with patch.object(main, "LINKS", {"uid-1": link}):
            response = await self.client.get("/api/reports/export.csv")

        self.assertEqual(response.status_code, 200)
        self.assertIn("attachment; filename=vodiwalker-links-report.csv", response.headers["content-disposition"])
        self.assertEqual(response.headers.get("cache-control"), "no-store")
        rows = list(csv.reader(io.StringIO(response.text.removeprefix("\ufeff"))))
        self.assertEqual(len(rows), 2)
        self.assertEqual(rows[0][0], "uid")
        self.assertEqual(len(rows[1]), 7)
        self.assertEqual(rows[1][1], "'" + dangerous_label)

    def test_command_search_escapes_persian_format_marks(self):
        marker = r"replace(/[\u200c\u200f]/g,'')"
        self.assertEqual(pages.DASHBOARD_HTML.count(marker), 2)
        self.assertNotIn("\u200f", pages.DASHBOARD_HTML)

    def test_bootstrap_password_policy_rejects_missing_and_placeholder_values(self):
        for password in (None, "", "admin", "change-me-now", "short"):
            with self.subTest(password=password):
                self.assertFalse(main._is_acceptable_bootstrap_password(password))
        self.assertTrue(
            main._is_acceptable_bootstrap_password("unit-test-only-admin-password")
        )

    def test_password_hash_parser_accepts_legacy_and_pbkdf2_formats(self):
        current_hash = main.hash_password("parser-test-password")
        self.assertTrue(main._is_valid_password_hash("a" * 64))
        self.assertTrue(main._is_valid_password_hash(current_hash))
        invalid_values = (
            None,
            "",
            "not-a-hash",
            "g" * 64,
            "a" * 63,
            "pbkdf2_sha256$bad$salt$digest",
            "pbkdf2_sha512$600000$" + "0" * 32 + "$" + "0" * 64,
            "pbkdf2_sha256$5000001$" + "0" * 32 + "$" + "0" * 64,
            "pbkdf2_sha256$1$" + "0" * 32 + "$" + "0" * 64,
            "pbkdf2_sha256$1$00$" + "0" * 64,
            "pbkdf2_sha256$1$" + "0" * 32 + "$00",
            "pbkdf2_sha256$" + "9" * 100 + "$" + "0" * 32 + "$" + "0" * 64,
            "x" * 257,
        )
        for value in invalid_values:
            with self.subTest(value=value):
                self.assertFalse(main._is_valid_password_hash(value))
                self.assertFalse(main.verify_password("parser-test-password", value))

    def test_password_hashes_are_salted_and_legacy_hashes_verify(self):
        password = "same-password"
        first = main.hash_password(password)
        second = main.hash_password(password)
        legacy_hash = _legacy_hash(password)
        self.assertNotEqual(first, second)
        self.assertTrue(main.verify_password(password, first))
        self.assertFalse(main.verify_password("wrong-password", first))
        self.assertFalse(main.password_hash_needs_rehash(first))
        self.assertTrue(main.verify_password(password, legacy_hash))
        self.assertFalse(main.verify_password("wrong-password", legacy_hash))
        self.assertTrue(main.password_hash_needs_rehash(legacy_hash))

    async def test_fresh_startup_fails_closed_without_a_strong_admin_password(self):
        with (
            patch.object(main, "ADMIN_PASSWORD", ""),
            patch.object(main, "_OWNER_PASSWORD_LOADED_FROM_STATE", False),
            patch.object(main, "load_state", new=AsyncMock()),
            patch.object(main, "http_client", None),
        ):
            with self.assertRaisesRegex(RuntimeError, "ADMIN_PASSWORD"):
                await main.startup()
            self.assertIsNone(main.http_client)

    async def test_persisted_legacy_owner_hash_restarts_and_upgrades_on_login(self):
        with tempfile.TemporaryDirectory(prefix="vodiwalker-owner-state-") as directory:
            state_file = Path(directory) / "vodiwalker_state.json"
            password = "saved-owner-password"
            saved_hash = _legacy_hash(password)
            state_file.write_text(json.dumps({"password_hash": saved_hash}), encoding="utf-8")
            with (
                patch.object(main, "DATA_DIR", Path(directory)),
                patch.object(main, "DATA_FILE", state_file),
                patch.object(main, "ADMIN_PASSWORD", ""),
                patch.object(main, "_OWNER_PASSWORD_LOADED_FROM_STATE", False),
                patch.object(main, "AUTH", dict(main.AUTH)),
                patch.object(main, "LINKS", {}),
                patch.object(main, "SUBS", {}),
                patch.object(main, "CATEGORIES", {}),
                patch.object(main, "ADMINS", {}),
                patch.object(main, "ADMIN_REQUESTS", {}),
                patch.object(main, "DAILY_STATS", {}),
                patch.object(main, "BOT_TEXTS", {}),
                patch.object(main, "CONFIG", dict(main.CONFIG)),
                patch.object(main, "SESSIONS", {}),
                patch.object(main, "save_state", new=AsyncMock()) as save_state,
                patch.object(telegram_bot, "configure"),
            ):
                await main.load_state()
                self.assertEqual(main.AUTH["password_hash"], saved_hash)
                self.assertTrue(main._OWNER_PASSWORD_LOADED_FROM_STATE)
                main._require_admin_password_setup()

                response = await self.client.post(
                    "/api/login",
                    json={"username": "owner", "password": password},
                )
                self.assertEqual(response.status_code, 200)
                save_state.assert_awaited_once()
                self.assertTrue(main.AUTH["password_hash"].startswith("pbkdf2_sha256$"))
                self.assertTrue(main.verify_password(password, main.AUTH["password_hash"]))

    async def test_persisted_pbkdf2_owner_hash_restarts_without_admin_password_env(self):
        with tempfile.TemporaryDirectory(prefix="vodiwalker-owner-pbkdf-state-") as directory:
            state_file = Path(directory) / "vodiwalker_state.json"
            password = "saved-pbkdf-owner-password"
            saved_hash = main.hash_password(password)
            state_file.write_text(json.dumps({"password_hash": saved_hash}), encoding="utf-8")
            with (
                patch.object(main, "DATA_DIR", Path(directory)),
                patch.object(main, "DATA_FILE", state_file),
                patch.object(main, "ADMIN_PASSWORD", ""),
                patch.object(main, "_OWNER_PASSWORD_LOADED_FROM_STATE", False),
                patch.object(main, "AUTH", dict(main.AUTH)),
                patch.object(main, "LINKS", {}),
                patch.object(main, "SUBS", {}),
                patch.object(main, "CATEGORIES", {}),
                patch.object(main, "ADMINS", {}),
                patch.object(main, "ADMIN_REQUESTS", {}),
                patch.object(main, "DAILY_STATS", {}),
                patch.object(main, "BOT_TEXTS", {}),
                patch.object(main, "CONFIG", dict(main.CONFIG)),
                patch.object(main, "SESSIONS", {}),
                patch.object(main, "save_state", new=AsyncMock()) as save_state,
                patch.object(telegram_bot, "configure"),
            ):
                await main.load_state()
                self.assertEqual(main.AUTH["password_hash"], saved_hash)
                self.assertTrue(main._OWNER_PASSWORD_LOADED_FROM_STATE)
                main._require_admin_password_setup()
                response = await self.client.post(
                    "/api/login",
                    json={"username": "owner", "password": password},
                )
                self.assertEqual(response.status_code, 200)
                self.assertEqual(main.AUTH["password_hash"], saved_hash)
                save_state.assert_not_awaited()

    async def test_invalid_persisted_owner_hash_does_not_satisfy_startup_guard(self):
        with tempfile.TemporaryDirectory(prefix="vodiwalker-invalid-owner-state-") as directory:
            state_file = Path(directory) / "vodiwalker_state.json"
            invalid_hash = "pbkdf2_sha256$5000001$" + "0" * 32 + "$" + "0" * 64
            state_file.write_text(json.dumps({"password_hash": invalid_hash}), encoding="utf-8")
            with (
                patch.object(main, "DATA_DIR", Path(directory)),
                patch.object(main, "DATA_FILE", state_file),
                patch.object(main, "ADMIN_PASSWORD", ""),
                patch.object(main, "_OWNER_PASSWORD_LOADED_FROM_STATE", False),
                patch.object(main, "AUTH", dict(main.AUTH)),
                patch.object(main, "LINKS", {}),
                patch.object(main, "SUBS", {}),
                patch.object(main, "CATEGORIES", {}),
                patch.object(main, "ADMINS", {}),
                patch.object(main, "ADMIN_REQUESTS", {}),
                patch.object(main, "DAILY_STATS", {}),
                patch.object(main, "BOT_TEXTS", {}),
                patch.object(main, "CONFIG", dict(main.CONFIG)),
                patch.object(telegram_bot, "configure"),
            ):
                with self.assertLogs(main.logger, level="WARNING"):
                    await main.load_state()
                self.assertFalse(main._OWNER_PASSWORD_LOADED_FROM_STATE)
                self.assertNotEqual(main.AUTH["password_hash"], invalid_hash)
                with self.assertRaisesRegex(RuntimeError, "ADMIN_PASSWORD"):
                    main._require_admin_password_setup()

    async def test_legacy_subadmin_login_upgrades_only_the_subadmin_hash(self):
        password = "legacy-subadmin-password"
        owner_hash = main.AUTH["password_hash"]
        admin_record = {
            "username": "helper",
            "password_hash": _legacy_hash(password),
            "role": "admin",
            "permissions": ["dashboard"],
            "active": True,
        }
        with (
            patch.object(main, "AUTH", {"username": "owner", "password_hash": owner_hash}),
            patch.object(main, "ADMINS", {"helper-id": admin_record}),
            patch.object(main, "save_state", new=AsyncMock()) as save_state,
        ):
            response = await self.client.post(
                "/api/login",
                json={"username": "helper", "password": password},
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["admin"]["id"], "helper-id")
        self.assertTrue(admin_record["password_hash"].startswith("pbkdf2_sha256$"))
        self.assertTrue(main.verify_password(password, admin_record["password_hash"]))
        self.assertEqual(main.AUTH["password_hash"], owner_hash)
        save_state.assert_awaited_once()

    async def test_change_password_accepts_legacy_owner_and_subadmin_hashes(self):
        owner_old_password = "legacy-owner-change-password"
        admin_old_password = "legacy-admin-change-password"
        owner_record = {
            "username": "helper",
            "password_hash": _legacy_hash(admin_old_password),
            "role": "admin",
            "permissions": ["dashboard"],
            "active": True,
        }
        owner_hash = _legacy_hash(owner_old_password)
        auth_record = {"username": "owner", "password_hash": owner_hash}
        owner_new_password = "owner-new-password-2026"
        admin_new_password = "admin-new-password-2026"
        with (
            patch.object(main, "AUTH", auth_record),
            patch.object(main, "ADMINS", {"helper-id": owner_record}),
            patch.object(main, "SESSIONS", {}),
            patch.object(main, "save_state", new=AsyncMock()) as save_state,
        ):
            owner_session = await main.create_session("owner", "owner")
            self._set_session(owner_session)
            owner_response = await self.client.post(
                "/api/change-password",
                json={
                    "current_password": owner_old_password,
                    "new_password": owner_new_password,
                    "repeat_password": owner_new_password,
                },
            )
            admin_session = await main.create_session("helper-id", "admin")
            self._set_session(admin_session)
            admin_response = await self.client.post(
                "/api/change-password",
                json={
                    "current_password": admin_old_password,
                    "new_password": admin_new_password,
                    "repeat_password": admin_new_password,
                },
            )

        self.assertEqual(owner_response.status_code, 200)
        self.assertEqual(admin_response.status_code, 200)
        self.assertTrue(main.verify_password(owner_new_password, auth_record["password_hash"]))
        self.assertTrue(main.verify_password(admin_new_password, owner_record["password_hash"]))
        self.assertFalse(main.verify_password(owner_old_password, auth_record["password_hash"]))
        self.assertFalse(main.verify_password(admin_old_password, owner_record["password_hash"]))
        self.assertEqual(save_state.await_count, 2)

    async def test_invalid_subadmin_and_subscription_hashes_fail_closed(self):
        admin_record = {
            "username": "broken-admin",
            "password_hash": "",
            "role": "admin",
            "active": True,
        }
        subscription = {
            "name": "Broken group",
            "uuid_key": "invalid-group-key",
            "password_hash": "",
            "link_ids": [],
        }
        with (
            patch.object(main, "ADMINS", {"broken-id": admin_record}),
            patch.object(main, "SUBS", {"broken-sub": subscription}),
            patch.object(main, "LINKS", {}),
            patch.object(main, "save_state", new=AsyncMock()) as save_state,
        ):
            login = await self.client.post(
                "/api/login",
                json={"username": "broken-admin", "password": "any-password"},
            )
            raw_subscription = await self.client.get("/sub-group/invalid-group-key")
            public_subscription = await self.client.get("/api/public/sub/invalid-group-key")

        self.assertEqual(login.status_code, 401)
        self.assertEqual(raw_subscription.status_code, 403)
        self.assertEqual(public_subscription.status_code, 200)
        self.assertTrue(public_subscription.json()["locked"])
        save_state.assert_not_awaited()

    async def test_legacy_group_subscription_password_upgrades_on_both_public_paths(self):
        password = "legacy-group-password"
        raw_sub = {
            "name": "Raw group",
            "uuid_key": "legacy-raw-key",
            "password_hash": _legacy_hash(password),
            "link_ids": [],
        }
        public_sub = {
            "name": "Public group",
            "uuid_key": "legacy-public-key",
            "password_hash": _legacy_hash(password),
            "link_ids": [],
        }
        with (
            patch.object(main, "SUBS", {"raw-id": raw_sub, "public-id": public_sub}),
            patch.object(main, "LINKS", {}),
            patch.object(main, "save_state", new=AsyncMock()) as save_state,
        ):
            rejected = await self.client.get(
                "/sub-group/legacy-raw-key",
                params={"pw": "wrong-password"},
            )
            raw = await self.client.get(
                "/sub-group/legacy-raw-key",
                params={"pw": password},
            )
            public = await self.client.get(
                "/api/public/sub/legacy-public-key",
                params={"pw": password},
            )

        self.assertEqual(rejected.status_code, 403)
        self.assertEqual(raw.status_code, 200)
        self.assertEqual(public.status_code, 200)
        self.assertFalse(public.json()["locked"])
        self.assertTrue(raw_sub["password_hash"].startswith("pbkdf2_sha256$"))
        self.assertTrue(public_sub["password_hash"].startswith("pbkdf2_sha256$"))
        self.assertTrue(main.verify_password(password, raw_sub["password_hash"]))
        self.assertTrue(main.verify_password(password, public_sub["password_hash"]))
        self.assertEqual(save_state.await_count, 2)

    async def test_owner_session_permissions_are_available_to_the_dashboard(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        response = await self.client.get("/api/me")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data["authenticated"])
        self.assertIn("dashboard", data["admin"]["permissions"])
        self.assertIn("settings", data["admin"]["permissions"])

    async def test_settings_never_echo_bot_token(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        snapshot = {
            "bot_token": "test-token-must-not-leave-server",
            "admin_ids": "12345",
            "running": False,
        }
        with patch.object(main, "_bot_settings_snapshot", return_value=snapshot):
            response = await self.client.get("/api/settings")

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data["bot_token_configured"])
        self.assertNotIn("bot_token", data)
        self.assertNotIn("test-token-must-not-leave-server", response.text)

    async def test_empty_bot_token_update_preserves_the_existing_credential(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        snapshot = {
            "bot_token": "test-token-must-not-leave-server",
            "admin_ids": "12345",
            "running": False,
        }
        with (
            patch.object(telegram_bot, "current_config", return_value=snapshot),
            patch.object(telegram_bot, "configure") as configure,
            patch.object(telegram_bot, "is_running", return_value=False),
            patch.object(main, "save_state", new=AsyncMock()),
            patch.object(main, "log_activity"),
        ):
            response = await self.client.post(
                "/api/settings",
                json={"bot_token": "   ", "bot_admin_ids": "12345,67890"},
            )

        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.json()["bot_token_configured"])
        self.assertNotIn("bot_token", response.json())
        configure.assert_called_once_with(token=None, admin_ids_raw="12345,67890")

    async def test_replacement_token_is_applied_without_echoing_it(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        state = {"bot_token": "old-secret", "admin_ids": "12345", "running": False}

        def configure(token=None, admin_ids_raw=None):
            if token is not None:
                state["bot_token"] = token
            if admin_ids_raw is not None:
                state["admin_ids"] = admin_ids_raw

        with (
            patch.object(telegram_bot, "current_config", side_effect=lambda: state.copy()),
            patch.object(telegram_bot, "configure", side_effect=configure),
            patch.object(telegram_bot, "is_running", return_value=False),
            patch.object(main, "save_state", new=AsyncMock()),
            patch.object(main, "log_activity"),
        ):
            response = await self.client.post(
                "/api/settings",
                json={"bot_token": "replacement-secret"},
            )

        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.json()["bot_token_configured"])
        self.assertNotIn("bot_token", response.json())
        self.assertNotIn("replacement-secret", response.text)
        self.assertEqual(state["bot_token"], "replacement-secret")

    async def test_bot_token_is_cleared_only_by_explicit_clear_request(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        state = {
            "bot_token": "test-token-must-not-leave-server",
            "admin_ids": "12345",
            "running": False,
        }

        def configure(token=None, admin_ids_raw=None):
            if token is not None:
                state["bot_token"] = token
            if admin_ids_raw is not None:
                state["admin_ids"] = admin_ids_raw

        with (
            patch.object(telegram_bot, "current_config", side_effect=lambda: state.copy()),
            patch.object(telegram_bot, "configure", side_effect=configure) as configure_mock,
            patch.object(telegram_bot, "is_running", return_value=False),
            patch.object(main, "save_state", new=AsyncMock()),
            patch.object(main, "log_activity"),
        ):
            response = await self.client.post(
                "/api/settings",
                json={"clear_bot_token": True},
            )

        self.assertEqual(response.status_code, 200)
        self.assertFalse(response.json()["bot_token_configured"])
        self.assertNotIn("bot_token", response.json())
        self.assertNotIn("test-token-must-not-leave-server", response.text)
        configure_mock.assert_called_once_with(token="", admin_ids_raw=None)
        self.assertEqual(state["bot_token"], "")

    async def test_diagnostics_and_bot_controls_do_not_disclose_bot_token(self):
        session = await main.create_session("owner", "owner")
        self._set_session(session)
        snapshot = {
            "bot_token": "test-token-must-not-leave-server",
            "admin_ids": "12345,67890",
            "running": False,
        }
        with (
            patch.object(main, "_bot_settings_snapshot", return_value=snapshot),
            patch.object(telegram_bot, "current_config", return_value=snapshot),
            patch.object(telegram_bot, "start_bot", new=AsyncMock()),
            patch.object(telegram_bot, "stop_bot", new=AsyncMock()),
        ):
            diagnostics = await self.client.get("/api/system/diagnostics")
            started = await self.client.post(
                "/api/settings/bot/start"
            )
            stopped = await self.client.post(
                "/api/settings/bot/stop"
            )

        for response in (diagnostics, started, stopped):
            self.assertEqual(response.status_code, 200)
            self.assertNotIn("test-token-must-not-leave-server", response.text)
            self.assertNotIn('"bot_token"', response.text)

    async def test_static_assets_and_dashboard_are_public_and_protected_as_expected(self):
        self.assertEqual((await self.client.get("/login")).status_code, 200)
        dashboard = await self.client.get("/dashboard", follow_redirects=False)
        self.assertEqual(dashboard.status_code, 307)
        self.assertEqual(dashboard.headers.get("location"), "/login")


if __name__ == "__main__":
    unittest.main()
