# xhttp_siz10.py
# ══════════════════════════════════════════════════════════════════════════════
import asyncio
import secrets
import time
from datetime import datetime

from fastapi import APIRouter, Request, HTTPException
from fastapi.responses import StreamingResponse

from main import (
    LINKS,
    LINKS_LOCK,
    stats,
    hourly_traffic,
    connections,
    error_logs,
    logger,
    is_link_allowed,
    is_ip_allowed,
    save_state,
)
from relay_vless import parse_vless_header, check_and_use
from speed_limit import throttle
from relay_socket import tune_stream_writer

router = APIRouter()

# read(n) caps each queued item; the byte budget therefore bounds memory per XHTTP session.
XHTTP_BUF = 128 * 1024
DOWNLINK_QUEUE_BYTES = 2 * 1024 * 1024
DOWNLINK_QUEUE_MAX = max(1, DOWNLINK_QUEUE_BYTES // XHTTP_BUF)
SESSION_IDLE_TIMEOUT = 30
DOWNLINK_RECONNECT_GRACE = 30
REAPER_INTERVAL = 10
TCP_CONNECT_TIMEOUT = 10.0

# ── bounded adaptive stream tuning ────────────────────────────────────────────
# Keep application-side queues small; the kernel owns congestion control and TCP buffer auto-tuning.
FLOW_MIN_HW = 64 * 1024
FLOW_MAX_HW = 2 * 1024 * 1024
FLOW_START_HW = 256 * 1024
FLOW_FAST_DRAIN_MS = 2.0
FLOW_SLOW_DRAIN_MS = 25.0

# _QuotaGate: adaptive usage-accounting batches; exact limit checks remain atomic.
QUOTA_MIN_BATCH = 32 * 1024
QUOTA_MAX_BATCH = 1 * 1024 * 1024
QUOTA_START_BATCH = 64 * 1024
QUOTA_CHECK_INTERVAL = 0.2

PACKET_UP_HIGH_WATER = 512 * 1024

xhttp_sessions: dict = {}
XHTTP_LOCK = asyncio.Lock()

# حداکثر تعداد پکت‌های خارج-از-ترتیبِ بافرشده در هر سشن packet-up (دقیقاً مطابق
# رفتار مستندشده‌ی خود Xray-core: پیش‌فرض حداکثر ۳۰ پکت، بعد از آن سشن قطع
# می‌شه تا مصرف حافظه توسط کلاینت خراب/مخرب نامحدود نشه).
MAX_SEQ_BUF = 30


def _skey(uuid: str, session_id: str) -> str:
    """کلید داخلی سشن = uuid + session_id، نه فقط session_id خام.
    session_id رو خودِ کلاینت تصادفی می‌سازه؛ اگر فقط با session_id خام
    ایندکس بزنیم، دو uuid/کاربر متفاوت که (به‌ندرت) session_id یکسان تولید
    کنن می‌تونن به سشنِ همدیگه گیر بیفتن. با ترکیب uuid این امکان کاملاً حذف می‌شه."""
    return f"{uuid}:{session_id}"

FINGERPRINTS = {
    "chrome": {
        "content-type": "application/grpc",
        "cache-control": "no-cache, no-store",
        "x-accel-buffering": "no",
        "server": "cloudflare",
    },
    "plain": {
        "content-type": "application/octet-stream",
        "cache-control": "no-store",
        "x-accel-buffering": "no",
    },
}
DEFAULT_FINGERPRINT = "chrome"


def _resp_headers(fp: str) -> dict:
    return dict(FINGERPRINTS.get(fp, FINGERPRINTS[DEFAULT_FINGERPRINT]))


def _tune_socket(writer: asyncio.StreamWriter):
    """Enable low-latency writes and dead-peer detection without disabling kernel buffer auto-tuning."""
    tune_stream_writer(writer)


def _half_close(writer: asyncio.StreamWriter) -> None:
    """Signal end of the XHTTP upload while keeping the response direction open."""
    try:
        if writer.can_write_eof():
            writer.write_eof()
    except Exception:
        pass


class _QuotaGate:
    """
    For unlimited links it adapts accounting batches to reduce hot-path lock work. Links
    with a byte quota take the exact per-chunk path so a batch cannot cross the user's cap.
    """
    __slots__ = ("uuid", "strict", "pending", "last_check", "ok", "batch_bytes", "rate_ewma")

    def __init__(self, uuid: str, strict: bool = False):
        self.uuid = uuid
        self.strict = strict
        self.pending = 0
        self.last_check = time.monotonic()
        self.ok = True
        self.batch_bytes = QUOTA_START_BATCH
        self.rate_ewma = 0.0

    async def add(self, nbytes: int) -> bool:
        if not self.ok:
            return False
        if self.strict:
            self.ok = await check_and_use(self.uuid, nbytes)
            return self.ok
        self.pending += nbytes
        now = time.monotonic()
        elapsed = now - self.last_check
        if self.pending >= self.batch_bytes or elapsed >= QUOTA_CHECK_INTERVAL:
            flush, self.pending = self.pending, 0
            if elapsed > 0:
                inst_rate = flush / elapsed
                self.rate_ewma = inst_rate if self.rate_ewma == 0 else (0.7 * self.rate_ewma + 0.3 * inst_rate)
                target = int(self.rate_ewma * QUOTA_CHECK_INTERVAL)
                self.batch_bytes = max(QUOTA_MIN_BATCH, min(QUOTA_MAX_BATCH, target or QUOTA_MIN_BATCH))
            self.last_check = now
            self.ok = await check_and_use(self.uuid, flush)
            return self.ok
        return True

    async def flush(self) -> bool:
        if self.pending:
            flush, self.pending = self.pending, 0
            self.ok = self.ok and await check_and_use(self.uuid, flush)
        return self.ok


class _AdaptiveFlow:
    """Bound each stream's asyncio write queue while adapting when ``drain()`` runs.

    Fast drain calls cautiously raise the threshold up to a fixed ceiling; slow calls
    halve it toward a floor so transport backpressure is observed sooner. This is a
    bounded heuristic, not a network-calibrated congestion controller or throughput claim.
    """
    __slots__ = ("high_water", "last_drain_ms")

    def __init__(self):
        self.high_water = FLOW_START_HW
        self.last_drain_ms = 0.0

    def should_drain(self, buf_size: int) -> bool:
        return buf_size > self.high_water

    async def drain(self, writer: asyncio.StreamWriter):
        t0 = time.monotonic()
        await writer.drain()
        elapsed_ms = (time.monotonic() - t0) * 1000
        self.last_drain_ms = elapsed_ms
        if elapsed_ms < FLOW_FAST_DRAIN_MS:
            self.high_water = min(FLOW_MAX_HW, int(self.high_water * 1.5) + 65536)
        elif elapsed_ms > FLOW_SLOW_DRAIN_MS:
            self.high_water = max(FLOW_MIN_HW, self.high_water // 2)


def _req_client_ip(request: Request) -> str:
    fwd = request.headers.get("x-forwarded-for")
    if fwd:
        return fwd.split(",")[0].strip()
    real_ip = request.headers.get("x-real-ip")
    if real_ip:
        return real_ip.strip()
    return request.client.host if request.client else "نامشخص"


async def _open_tcp_from_header(first_chunk: bytes):
    command, address, port, payload = await parse_vless_header(first_chunk)
    reader, writer = await asyncio.wait_for(
        asyncio.open_connection(address, port), timeout=TCP_CONNECT_TIMEOUT
    )
    _tune_socket(writer)
    if payload:
        writer.write(payload)
        await writer.drain()
    return reader, writer, address, port


async def _check_link(uuid: str):
    async with LINKS_LOCK:
        link = LINKS.get(uuid)
    if not is_link_allowed(link):
        raise HTTPException(status_code=403, detail="not authorized")


async def _has_byte_limit(uuid: str) -> bool:
    async with LINKS_LOCK:
        link = LINKS.get(uuid)
        return bool(link and int(link.get("limit_bytes", 0) or 0) > 0)


async def _get_or_create_session(uuid: str, mode: str, session_id: str, ip: str = "نامشخص") -> dict:
    """Session بر اساس session_id که خودِ کلاینت در URL فرستاده، lazily ساخته می‌شه."""
    key = _skey(uuid, session_id)
    async with XHTTP_LOCK:
        sess = xhttp_sessions.get(key)
        if sess is not None:
            sess["last_seen"] = time.time()
            return sess

        async with LINKS_LOCK:
            link = LINKS.get(uuid)
        if not is_ip_allowed(link, uuid, ip):
            logger.warning(f"🚫 XHTTP[{mode}] rejected uuid={uuid[:8]} ip={ip} (ip limit reached)")
            raise HTTPException(status_code=403, detail="ip limit reached")

        conn_id = secrets.token_urlsafe(6)
        connections[conn_id] = {
            "uuid": uuid,
            "ip": ip,
            "connected_at": datetime.now().isoformat(),
            "bytes": 0,
            "transport": f"xhttp-{mode}",
        }
        sess = {
            "uuid": uuid, "mode": mode, "writer": None,
            "downlink_task": None, "uplink_tasks": set(),
            "down_q": asyncio.Queue(maxsize=DOWNLINK_QUEUE_MAX),
            "last_seen": time.time(),
            "conn_id": conn_id, "tcp_open": False, "closed": False, "uplink_started": False,
            "downlink_attached": False, "downlink_detached_at": time.time(),
            "seq_buf": {}, "next_seq": 0,
            "gate": None,  # لازی ساخته می‌شه: _QuotaGate تطبیقی مخصوص stream-up
            "flow": None,  # لازی ساخته می‌شه: _AdaptiveFlow مخصوص stream-up
        }
        xhttp_sessions[key] = sess
        logger.info(f"new XHTTP[{mode}] session [{session_id[:8]}] uuid={uuid[:8]} ip={ip}")
        return sess


async def _teardown(key: str):
    async with XHTTP_LOCK:
        sess = xhttp_sessions.pop(key, None)
        if sess is not None:
            sess["closed"] = True
            sess["tcp_open"] = False
    if not sess:
        return

    current = asyncio.current_task()
    session_tasks = list(sess.get("uplink_tasks", set())) + [sess.get("downlink_task")]
    tasks = [
        task for task in session_tasks
        if task is not None and task is not current and not task.done()
    ]
    for task in tasks:
        task.cancel()
    if tasks:
        await asyncio.gather(*tasks, return_exceptions=True)

    writer = sess.get("writer")
    if writer:
        try:
            writer.close()
            await asyncio.wait_for(writer.wait_closed(), timeout=1.0)
        except Exception:
            pass
    connections.pop(sess.get("conn_id"), None)

    # A full queue must not prevent the terminal marker from waking a waiting GET generator.
    dq = sess.get("down_q")
    if dq:
        while True:
            try:
                dq.get_nowait()
            except asyncio.QueueEmpty:
                break
        try:
            dq.put_nowait(None)
        except asyncio.QueueFull:
            pass
    logger.info(f"closed XHTTP[{sess.get('mode')}] [{key[-8:]}] total={len(xhttp_sessions)}")


def _stale_session_keys(now: float) -> list[str]:
    return [
        key for key, session in xhttp_sessions.items()
        if (
            now - session["last_seen"] > SESSION_IDLE_TIMEOUT
            and not session.get("tcp_open")
        ) or (
            not session.get("downlink_attached")
            and now - session.get("downlink_detached_at", session["last_seen"])
            > DOWNLINK_RECONNECT_GRACE
            and (
                not session.get("uplink_tasks")
                or now - session["last_seen"] > SESSION_IDLE_TIMEOUT
            )
        )
    ]


async def _reaper():
    while True:
        await asyncio.sleep(REAPER_INTERVAL)
        now = time.time()
        async with XHTTP_LOCK:
            stale = _stale_session_keys(now)
        for sid in stale:
            await _teardown(sid)


_reaper_task: asyncio.Task | None = None
_quota_flush_tasks: set[asyncio.Task] = set()


def _schedule_quota_flush(uuid: str, pending: int):
    if pending <= 0:
        return

    async def flush_pending():
        try:
            if await check_and_use(uuid, pending):
                asyncio.create_task(save_state())
            else:
                logger.warning(f"XHTTP quota flush denied uuid={uuid[:8]} bytes={pending}")
        except Exception as exc:
            logger.warning(f"XHTTP quota flush failed uuid={uuid[:8]} bytes={pending}: {exc!r}")

    task = asyncio.create_task(flush_pending(), name=f"xhttp-quota-flush-{uuid[:8]}")
    _quota_flush_tasks.add(task)
    task.add_done_callback(_quota_flush_tasks.discard)


def ensure_reaper():
    global _reaper_task
    if _reaper_task is None or _reaper_task.done():
        _reaper_task = asyncio.create_task(_reaper(), name="xhttp-session-reaper")


async def shutdown_xhttp():
    """Stop the session reaper and close every XHTTP stream during app shutdown."""
    global _reaper_task
    task, _reaper_task = _reaper_task, None
    if task is not None and task is not asyncio.current_task() and not task.done():
        task.cancel()
        await asyncio.gather(task, return_exceptions=True)
    async with XHTTP_LOCK:
        keys = list(xhttp_sessions)
    if keys:
        await asyncio.gather(*(_teardown(key) for key in keys), return_exceptions=True)
    if _quota_flush_tasks:
        await asyncio.gather(*list(_quota_flush_tasks), return_exceptions=True)


async def _pump_tcp_to_queue(
    session_id: str,
    uuid: str,
    reader: asyncio.StreamReader,
    down_q: asyncio.Queue,
    conn: dict | None,
):

    first = True
    gate = None
    try:
        gate = _QuotaGate(uuid, strict=await _has_byte_limit(uuid))
        while True:
            data = await reader.read(XHTTP_BUF)
            if not data:
                break
            if not await gate.add(len(data)):
                break
            await throttle(uuid, len(data))
            if conn:
                conn["bytes"] += len(data)
            payload = (b"\x00\x00" + data) if first else data
            first = False
            await down_q.put(payload)
    except asyncio.CancelledError:
        raise
    except Exception as exc:
        logger.debug(f"XHTTP downlink pump ended [{session_id[:8]}]: {exc!r}")
    finally:
        if gate is not None:
            pending = gate.pending
            gate.pending = 0
            if pending and not gate.strict:
                _schedule_quota_flush(uuid, pending)
        await _teardown(_skey(uuid, session_id))


async def _open_tcp_for_session(session_id: str, uuid: str, sess: dict, first_chunk: bytes):
    """تونل TCP رو از روی هدر VLESS باز می‌کنه و پمپ دانلینک رو راه می‌اندازه."""
    reader, writer, address, port = await _open_tcp_from_header(first_chunk)
    logger.info(f"connect XHTTP[{sess['mode']}] [{session_id[:8]}] -> {address}:{port}")
    sess["writer"] = writer
    sess["tcp_open"] = True
    conn = connections.get(sess["conn_id"])
    sess["downlink_task"] = asyncio.create_task(
        _pump_tcp_to_queue(session_id, uuid, reader, sess["down_q"], conn),
        name=f"xhttp-downlink-{session_id[:8]}",
    )
    asyncio.create_task(save_state())


async def _attach_downlink(uuid: str, session_id: str, sess: dict) -> bool:
    key = _skey(uuid, session_id)
    async with XHTTP_LOCK:
        if xhttp_sessions.get(key) is not sess or sess.get("closed"):
            return False
        if sess.get("downlink_attached"):
            return False
        sess["downlink_attached"] = True
        sess["last_seen"] = time.time()
        return True


async def _detach_downlink(uuid: str, session_id: str, sess: dict):
    key = _skey(uuid, session_id)
    async with XHTTP_LOCK:
        if xhttp_sessions.get(key) is sess:
            sess["downlink_attached"] = False
            sess["downlink_detached_at"] = time.time()


def _downstream_gen(uuid: str, session_id: str, sess: dict):
    async def gen():
        try:
            while True:
                chunk = await sess["down_q"].get()
                if chunk is None:
                    break
                sess["last_seen"] = time.time()
                yield chunk
        finally:
            # Keep the bounded session alive briefly so XHTTP can reconnect its GET stream
            # after a transient network interruption; the reaper expires abandoned sessions.
            await _detach_downlink(uuid, session_id, sess)
    return gen()


# ══════════════════════════════ GET دانلینک (مشترک بین سه مد) ══════════════════════════════
@router.get("/xhttp-siz10/{mode}/{uuid}/{session_id}")
async def xhttp_downlink(mode: str, uuid: str, session_id: str, request: Request):
    ensure_reaper()
    if mode not in ("packet-up", "stream-up"):
        raise HTTPException(status_code=404, detail="unknown mode")
    await _check_link(uuid)
    fp = request.query_params.get("fp", DEFAULT_FINGERPRINT)
    sess = await _get_or_create_session(uuid, mode, session_id, _req_client_ip(request))
    if not await _attach_downlink(uuid, session_id, sess):
        raise HTTPException(status_code=409, detail="downlink already attached or session closed")

    headers = _resp_headers(fp)
    return StreamingResponse(
        _downstream_gen(uuid, session_id, sess),
        headers=headers,
        media_type=headers["content-type"],
    )


# ══════════════════════════════ PACKET-UP (آپلینک با seq) ══════════════════════════════
@router.post("/xhttp-siz10/packet-up/{uuid}/{session_id}/{seq}")
async def packet_up_upload(uuid: str, session_id: str, seq: int, request: Request):
    ensure_reaper()
    sess = await _get_or_create_session(uuid, "packet-up", session_id, _req_client_ip(request))
    if sess.get("closed"):
        raise HTTPException(status_code=404, detail="session closed")

    sess["last_seen"] = time.time()
    body = await request.body()
    if not body:
        return {"ok": True}

    if not await check_and_use(uuid, len(body)):
        await _teardown(_skey(uuid, session_id))
        raise HTTPException(status_code=403, detail="quota/disabled/unknown")
    await throttle(uuid, len(body))

    stats["total_requests"] += 1
    conn = connections.get(sess["conn_id"])
    if conn:
        conn["bytes"] += len(body)

    try:
        if sess["writer"] is None:
            # اولین پکتی که حاوی هدر VLESS است، می‌تونه seq=0 نباشه اگر پکت‌ها
            # خارج از ترتیب برسن؛ بافر کوچیک برای سورت کردن seqهای زودرس.
            if seq != 0:
                if len(sess["seq_buf"]) >= MAX_SEQ_BUF:
                    # دقیقاً مثل Xray-core: اگر تعداد پکت‌های خارج-از-ترتیبِ
                    # بافرشده از حد مجاز رد بشه، سشن قطع می‌شه (جلوگیری از
                    # مصرف نامحدود حافظه توسط کلاینت خراب/کند/مخرب).
                    await _teardown(_skey(uuid, session_id))
                    raise HTTPException(status_code=408, detail="out-of-order buffer overflow")
                sess["seq_buf"][seq] = body
                return {"ok": True, "buffered": True}
            await _open_tcp_for_session(session_id, uuid, sess, body)
            # هر پکت بافرشده‌ای که حالا نوبتش رسیده رو هم بفرست
            nxt = 1
            while nxt in sess["seq_buf"]:
                pending = sess["seq_buf"].pop(nxt)
                sess["writer"].write(pending)
                nxt += 1
            sess["next_seq"] = nxt
            return {"ok": True, "connected": True}

        if seq == sess["next_seq"]:
            sess["writer"].write(body)
            sess["next_seq"] += 1
            while sess["next_seq"] in sess["seq_buf"]:
                pending = sess["seq_buf"].pop(sess["next_seq"])
                sess["writer"].write(pending)
                sess["next_seq"] += 1
        elif len(sess["seq_buf"]) >= MAX_SEQ_BUF:
            await _teardown(_skey(uuid, session_id))
            raise HTTPException(status_code=408, detail="out-of-order buffer overflow")
        else:
            sess["seq_buf"][seq] = body

        if sess["writer"].transport.get_write_buffer_size() > PACKET_UP_HIGH_WATER:
            await sess["writer"].drain()
    except HTTPException:
        raise
    except Exception as exc:
        error_logs.append({"error": str(exc), "time": datetime.now().isoformat()})
        await _teardown(_skey(uuid, session_id))
        raise HTTPException(status_code=502, detail="write failed")

    return {"ok": True}


# ══════════════════════════════ STREAM-UP (یک POST پیوسته) ══════════════════════════════
# Stream-up uses bounded quota-accounting batches for unlimited links and a bounded
# per-session writer high-water mark. Request chunks are not reassembled or coalesced.
@router.post("/xhttp-siz10/stream-up/{uuid}/{session_id}")
async def stream_up_upload(uuid: str, session_id: str, request: Request):
    ensure_reaper()
    sess = await _get_or_create_session(uuid, "stream-up", session_id, _req_client_ip(request))
    if sess.get("closed"):
        raise HTTPException(status_code=404, detail="session closed")

    gate = sess.get("gate")
    if gate is None:
        gate = _QuotaGate(uuid, strict=await _has_byte_limit(uuid))
        sess["gate"] = gate

    flow = sess.get("flow")
    if flow is None:
        flow = _AdaptiveFlow()
        sess["flow"] = flow

    async with XHTTP_LOCK:
        if sess.get("uplink_started"):
            raise HTTPException(status_code=409, detail="stream-up already started")
        sess["uplink_started"] = True

    conn = connections.get(sess["conn_id"])  # one lookup, not one per chunk
    writer = sess["writer"]  # may still be None
    current = asyncio.current_task()
    if current is not None:
        sess["uplink_tasks"].add(current)

    failed = False
    quota_ok = True
    try:
        async for chunk in request.stream():
            if not chunk:
                continue
            sess["last_seen"] = time.time()

            if not await gate.add(len(chunk)):
                raise HTTPException(status_code=403, detail="quota/disabled/unknown")
            await throttle(uuid, len(chunk))

            stats["total_requests"] += 1
            if conn:
                conn["bytes"] += len(chunk)

            if writer is None:
                await _open_tcp_for_session(session_id, uuid, sess, chunk)
                writer = sess["writer"]
                continue

            writer.write(chunk)
            if flow.should_drain(writer.transport.get_write_buffer_size()):
                await flow.drain(writer)

        # stream-up is one continuous POST. Send TCP EOF on its upload side, but leave the
        # independent XHTTP downlink alive to deliver the target's final response.
        if writer is not None:
            await writer.drain()
            _half_close(writer)
    except HTTPException:
        failed = True
        raise
    except asyncio.CancelledError:
        failed = True
        raise
    except Exception as exc:
        failed = True
        error_logs.append({"error": str(exc), "time": datetime.now().isoformat()})
        raise HTTPException(status_code=502, detail="stream error")
    finally:
        try:
            if not failed:
                quota_ok = await gate.flush()
            else:
                pending = gate.pending
                gate.pending = 0
                if pending and not gate.strict:
                    _schedule_quota_flush(uuid, pending)
                quota_ok = True
        except Exception as exc:
            quota_ok = False
            logger.warning(f"XHTTP stream-up quota flush failed [{session_id[:8]}]: {exc!r}")
        finally:
            if current is not None:
                sess["uplink_tasks"].discard(current)
            if failed or not quota_ok:
                await _teardown(_skey(uuid, session_id))

    if not quota_ok:
        raise HTTPException(status_code=403, detail="quota/disabled/unknown")
    return {"ok": True}
