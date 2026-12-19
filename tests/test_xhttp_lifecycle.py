import asyncio
import importlib.util
import logging
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import patch


def _load_xhttp_module():
    main_stub = types.ModuleType("main")
    main_stub.LINKS = {"test-uuid": {"active": True}}
    main_stub.LINKS_LOCK = asyncio.Lock()
    main_stub.stats = {"total_bytes": 0, "total_requests": 0, "total_errors": 0}
    main_stub.hourly_traffic = {}
    main_stub.connections = {}
    main_stub.error_logs = []
    main_stub.logger = logging.getLogger("xhttp-tests")
    main_stub.is_link_allowed = lambda link: bool(link and link.get("active", True))
    main_stub.is_ip_allowed = lambda _link, _uuid, _ip: True
    main_stub.trusted_client_ip = lambda peer_ip, _headers, unknown="unknown": peer_ip or unknown

    async def save_state():
        return None

    main_stub.save_state = save_state

    relay_stub = types.ModuleType("relay_vless")
    relay_stub.parse_vless_header = None

    async def check_and_use(_uuid, _size):
        return True

    relay_stub.check_and_use = check_and_use

    speed_stub = types.ModuleType("speed_limit")

    async def throttle(_uuid, _size):
        return None

    speed_stub.throttle = throttle

    fastapi_stub = types.ModuleType("fastapi")

    class APIRouter:
        def get(self, *_args, **_kwargs):
            return lambda handler: handler

        def post(self, *_args, **_kwargs):
            return lambda handler: handler

    class Request:
        pass

    class HTTPException(Exception):
        def __init__(self, status_code, detail):
            super().__init__(detail)
            self.status_code = status_code
            self.detail = detail

    fastapi_stub.APIRouter = APIRouter
    fastapi_stub.Request = Request
    fastapi_stub.HTTPException = HTTPException
    responses_stub = types.ModuleType("fastapi.responses")

    class StreamingResponse:
        pass

    responses_stub.StreamingResponse = StreamingResponse

    path = Path(__file__).resolve().parents[1] / "xhttp_siz10.py"
    spec = importlib.util.spec_from_file_location("_xhttp_under_test", path)
    module = importlib.util.module_from_spec(spec)
    with patch.dict(
        sys.modules,
        {
            "main": main_stub,
            "relay_vless": relay_stub,
            "speed_limit": speed_stub,
            "fastapi": fastapi_stub,
            "fastapi.responses": responses_stub,
        },
    ):
        spec.loader.exec_module(module)
    return module


xhttp = _load_xhttp_module()


class _Writer:
    def __init__(self):
        self.closed = False

    def close(self):
        self.closed = True

    async def wait_closed(self):
        return None


class XhttpLifecycleTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        async with xhttp.XHTTP_LOCK:
            xhttp.xhttp_sessions.clear()

    async def _session(self, session_id):
        return await xhttp._get_or_create_session(
            "test-uuid", "stream-up", session_id, "127.0.0.1"
        )

    async def test_downlink_queue_has_an_explicit_two_megabyte_per_session_cap(self):
        session = await self._session("bounded-queue")
        self.assertEqual(16, session["down_q"].maxsize)
        self.assertLessEqual(
            session["down_q"].maxsize * xhttp.XHTTP_BUF,
            xhttp.DOWNLINK_QUEUE_BYTES,
        )

    async def test_byte_limited_links_use_exact_per_chunk_quota_checks(self):
        xhttp.LINKS["test-uuid"]["limit_bytes"] = 100
        self.assertTrue(await xhttp._has_byte_limit("test-uuid"))
        seen = []

        async def record_check(_uuid, size):
            seen.append(size)
            return True

        original_check_and_use = xhttp.check_and_use
        xhttp.check_and_use = record_check
        try:
            gate = xhttp._QuotaGate("test-uuid", strict=True)
            self.assertTrue(await gate.add(37))
            self.assertTrue(await gate.flush())
            self.assertEqual([37], seen)
            self.assertEqual(0, gate.pending)
        finally:
            xhttp.check_and_use = original_check_and_use
            xhttp.LINKS["test-uuid"].pop("limit_bytes", None)

    async def test_downstream_disconnect_allows_a_brief_reconnect_before_teardown(self):
        session_id = "disconnect"
        key = xhttp._skey("test-uuid", session_id)
        session = await self._session(session_id)
        writer = _Writer()
        session["writer"] = writer
        session["tcp_open"] = True
        self.assertTrue(await xhttp._attach_downlink("test-uuid", session_id, session))
        cancelled = asyncio.Event()

        async def blocked_pump():
            try:
                await asyncio.Event().wait()
            finally:
                cancelled.set()

        pump = asyncio.create_task(blocked_pump())
        session["downlink_task"] = pump
        body = xhttp._downstream_gen("test-uuid", session_id, session)
        next_chunk = asyncio.create_task(body.__anext__())
        await asyncio.sleep(0)
        session["down_q"].put_nowait(b"response")
        self.assertEqual(b"response", await next_chunk)
        await body.aclose()

        self.assertIn(key, xhttp.xhttp_sessions)
        self.assertFalse(session["downlink_attached"])
        self.assertFalse(writer.closed)
        self.assertFalse(pump.done())
        self.assertTrue(await xhttp._attach_downlink("test-uuid", session_id, session))

        resumed_body = xhttp._downstream_gen("test-uuid", session_id, session)
        resumed_chunk = asyncio.create_task(resumed_body.__anext__())
        await asyncio.sleep(0)
        session["down_q"].put_nowait(b"resumed")
        self.assertEqual(b"resumed", await resumed_chunk)
        await resumed_body.aclose()

        await xhttp._teardown(key)
        self.assertNotIn(key, xhttp.xhttp_sessions)
        self.assertTrue(writer.closed)
        self.assertTrue(pump.done())
        self.assertTrue(cancelled.is_set())

    async def test_reaper_expires_disconnected_sessions_after_reconnect_grace(self):
        session_id = "orphaned"
        key = xhttp._skey("test-uuid", session_id)
        session = await self._session(session_id)
        session["tcp_open"] = True
        session["downlink_attached"] = False
        now = xhttp.time.time()
        session["downlink_detached_at"] = now - xhttp.DOWNLINK_RECONNECT_GRACE - 1
        uploader = asyncio.create_task(asyncio.Event().wait())
        session["uplink_tasks"].add(uploader)

        try:
            async with xhttp.XHTTP_LOCK:
                stale = xhttp._stale_session_keys(now)
            self.assertNotIn(key, stale)

            session["last_seen"] = now - xhttp.SESSION_IDLE_TIMEOUT - 1
            async with xhttp.XHTTP_LOCK:
                stale = xhttp._stale_session_keys(now)
            self.assertIn(key, stale)
        finally:
            uploader.cancel()
            await asyncio.gather(uploader, return_exceptions=True)

    async def test_downlink_pump_can_teardown_its_own_session_without_self_cancellation(self):
        session_id = "self-teardown"
        key = xhttp._skey("test-uuid", session_id)
        session = await self._session(session_id)
        writer = _Writer()
        session["writer"] = writer
        reader = asyncio.StreamReader()
        reader.feed_eof()

        pump = asyncio.create_task(
            xhttp._pump_tcp_to_queue(
                session_id, "test-uuid", reader, session["down_q"], None
            )
        )
        session["downlink_task"] = pump
        await asyncio.wait_for(pump, timeout=1.0)

        self.assertNotIn(key, xhttp.xhttp_sessions)
        self.assertTrue(writer.closed)
        self.assertEqual([None], list(session["down_q"]._queue))

    async def test_reaper_task_can_be_restarted_after_its_event_loop_task_ends(self):
        xhttp.ensure_reaper()
        first = xhttp._reaper_task
        first.cancel()
        await asyncio.gather(first, return_exceptions=True)

        xhttp.ensure_reaper()
        second = xhttp._reaper_task
        self.assertIsNot(first, second)

        second.cancel()
        await asyncio.gather(second, return_exceptions=True)
        xhttp._reaper_task = None


if __name__ == "__main__":
    unittest.main()
