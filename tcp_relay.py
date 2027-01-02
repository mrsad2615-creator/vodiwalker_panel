
import asyncio
import os
import uuid as uuid_lib
from datetime import datetime

from relay_socket import tune_stream_writer

logger = None  # در start_tcp_relay() از main ست می‌شه


def _int_env(name: str, default: int, minimum: int, maximum: int) -> int:
    try:
        value = int(os.environ.get(name, str(default)))
    except (TypeError, ValueError):
        value = default
    return max(minimum, min(maximum, value))


TCP_LISTEN_PORT = _int_env("TCP_LISTEN_PORT", 6543, 1, 65_535)
TCP_RELAY_BACKLOG = _int_env("TCP_RELAY_BACKLOG", 512, 128, 4096)
RELAY_BUF = 128 * 1024

_server = None
_active_writers: set[asyncio.StreamWriter] = set()
_active_handlers: set[asyncio.Task] = set()


async def _read_vless_tcp_header(reader):
    """Read a VLESS TCP header field-by-field so ordinary TCP fragmentation is harmless."""
    header = bytearray()

    async def take(size: int) -> bytes:
        part = await reader.readexactly(size)
        header.extend(part)
        return part

    prefix = await take(18)  # version + UUID + addon length
    if prefix[0] != 0:
        raise ValueError(f"unsupported VLESS version: {prefix[0]}")
    uid = str(uuid_lib.UUID(bytes=prefix[1:17]))
    await take(prefix[17])  # addons
    command = (await take(1))[0]
    port = int.from_bytes(await take(2), "big")
    addr_type = (await take(1))[0]

    if addr_type == 1:
        address = ".".join(str(b) for b in await take(4))
    elif addr_type == 2:
        domain_length = (await take(1))[0]
        if domain_length == 0:
            raise ValueError("empty VLESS domain")
        address = (await take(domain_length)).decode("utf-8", errors="strict")
    elif addr_type == 3:
        raw = await take(16)
        address = ":".join(f"{raw[i]:02x}{raw[i + 1]:02x}" for i in range(0, 16, 2))
    else:
        raise ValueError(f"unknown VLESS address type: {addr_type}")

    if port <= 0:
        raise ValueError("invalid VLESS destination port")
    return uid, command, address, port, bytes(header)


def _write_eof(writer) -> None:
    """Half-close one TCP direction without tearing down the reverse stream."""
    try:
        if writer.can_write_eof():
            writer.write_eof()
    except Exception:
        pass


async def _pipe_client_to_target(client_reader, target_writer, conn_id, uid, check_and_use, throttle) -> bool:
    reached_eof = False
    allowed = True
    try:
        while True:
            data = await client_reader.read(RELAY_BUF)
            if not data:
                reached_eof = True
                break
            if not await check_and_use(uid, len(data)):
                allowed = False
                break
            await throttle(uid, len(data))
            target_writer.write(data)
            if target_writer.transport.get_write_buffer_size() > RELAY_BUF:
                await target_writer.drain()
    except asyncio.CancelledError:
        raise
    except Exception:
        return False
    finally:
        if reached_eof and allowed:
            _write_eof(target_writer)
    return allowed


async def _pipe_target_to_client(target_reader, client_writer, conn_id, uid, check_and_use, throttle) -> bool:
    first = True
    reached_eof = False
    allowed = True
    try:
        while True:
            data = await target_reader.read(RELAY_BUF)
            if not data:
                reached_eof = True
                break
            if not await check_and_use(uid, len(data)):
                allowed = False
                break
            await throttle(uid, len(data))
            payload = (b"\x00\x00" + data) if first else data
            first = False
            client_writer.write(payload)
            if client_writer.transport.get_write_buffer_size() > RELAY_BUF:
                await client_writer.drain()
    except asyncio.CancelledError:
        raise
    except Exception:
        return False
    finally:
        if reached_eof and allowed:
            _write_eof(client_writer)
    return allowed


async def _relay_bidirectional(*pipes) -> bool:
    """Wait for both TCP directions after EOF; abort the peer only on a denied/failed direction."""
    pending = {asyncio.create_task(pipe) for pipe in pipes}
    try:
        while pending:
            done, pending = await asyncio.wait(pending, return_when=asyncio.FIRST_COMPLETED)
            if any(task.result() is False for task in done):
                return False
        return True
    finally:
        for task in pending:
            task.cancel()
        if pending:
            await asyncio.gather(*pending, return_exceptions=True)


def _client_ip(writer) -> str:
    try:
        peer = writer.get_extra_info("peername")
        return peer[0] if peer else "نامشخص"
    except Exception:
        return "نامشخص"


async def _handle_client(reader, writer):
    import secrets as _secrets
    from main import (
        LINKS, LINKS_LOCK, stats, hourly_traffic, connections, error_logs,
        is_link_allowed, is_ip_allowed, save_state, log_activity, now_ir,
    )
    from speed_limit import throttle

    async def check_and_use(uid: str, n: int) -> bool:
        if n < 0:
            return False
        async with LINKS_LOCK:
            link = LINKS.get(uid)
            if link is None or not is_link_allowed(link):
                return False
            limit = int(link.get("limit_bytes", 0) or 0)
            used = int(link.get("used_bytes", 0) or 0)
            if limit > 0 and used + n > limit:
                return False
            link["used_bytes"] = used + n
            stats["total_bytes"] += n
            hourly_traffic[now_ir().strftime("%H:00")] += n
        return True

    conn_id = _secrets.token_urlsafe(6)
    ip = _client_ip(writer)
    target_writer = None
    uid = None
    handler = asyncio.current_task()
    _active_writers.add(writer)
    if handler is not None:
        _active_handlers.add(handler)
    tune_stream_writer(writer)

    try:
        uid, command, address, port, header_bytes = await asyncio.wait_for(
            _read_vless_tcp_header(reader), timeout=15.0
        )
        if command != 1:  # this listener implements VLESS TCP CONNECT, not UDP ASSOCIATE
            logger and logger.warning(f"🚫 TCP rejected unsupported VLESS command={command} uuid={uid[:8]}…")
            return

        async with LINKS_LOCK:
            link = LINKS.get(uid)

        if not is_link_allowed(link):
            logger and logger.warning(f"🚫 TCP rejected uuid={uid[:8]}… (not allowed)")
            return

        if not is_ip_allowed(link, uid, ip):
            log_activity("connection", f"اتصال TCP {ip} به کانفیگ «{link.get('label','?')}» رد شد (محدودیت IP)", "warn")
            return

        connections[conn_id] = {
            "uuid": uid, "ip": ip, "transport": "vless-tcp",
            "connected_at": datetime.now().isoformat(), "bytes": 0,
        }
        logger and logger.info(f"✅ TCP [{conn_id}] uuid={uid[:8]}… ip={ip} total={len(connections)}")
        log_activity("connection", f"اتصال TCP جدید از {ip} (کانفیگ {link.get('label','?')})", "info")

        if not await check_and_use(uid, len(header_bytes)):
            return
        stats["total_requests"] += 1
        connections[conn_id]["bytes"] += len(header_bytes)

        target_reader, target_writer = await asyncio.wait_for(
            asyncio.open_connection(address, port), timeout=10.0
        )
        _active_writers.add(target_writer)
        tune_stream_writer(target_writer)

        await _relay_bidirectional(
            _pipe_client_to_target(reader, target_writer, conn_id, uid, check_and_use, throttle),
            _pipe_target_to_client(target_reader, writer, conn_id, uid, check_and_use, throttle),
        )
        asyncio.create_task(save_state())

    except asyncio.TimeoutError:
        stats["total_errors"] += 1
        error_logs.append({"error": "tcp connection timeout", "time": datetime.now().isoformat()})
    except Exception as exc:
        stats["total_errors"] += 1
        error_logs.append({"error": str(exc), "time": datetime.now().isoformat()})
        logger and logger.error(f"TCP relay error [{conn_id}]: {exc}")
    finally:
        _active_writers.discard(writer)
        if handler is not None:
            _active_handlers.discard(handler)
        if target_writer:
            _active_writers.discard(target_writer)
            try:
                target_writer.close()
                await target_writer.wait_closed()
            except Exception:
                pass
        try:
            writer.close()
            await writer.wait_closed()
        except Exception:
            pass
        connections.pop(conn_id, None)
        logger and logger.info(f"🔌 TCP closed [{conn_id}]")


async def start_tcp_relay(app_logger=None):
    """در startup اصلی main.py صدا زده می‌شه. اگه پورت قابل bind نباشه (مثلاً از قبل
    اشغال شده)، فقط لاگ می‌کنه و کل برنامه رو کرش نمی‌ده."""
    global _server, logger
    logger = app_logger
    if _server is not None:
        return
    try:
        _server = await asyncio.start_server(
            _handle_client,
            "0.0.0.0",
            TCP_LISTEN_PORT,
            backlog=TCP_RELAY_BACKLOG,
            reuse_address=True,
        )
        logger and logger.info(
            f"VLESS-TCP relay listening on 0.0.0.0:{TCP_LISTEN_PORT} "
            f"(backlog={TCP_RELAY_BACKLOG}, buffer={RELAY_BUF // 1024} KiB)"
        )
    except Exception as exc:
        logger and logger.warning(f"VLESS-TCP relay could not start on port {TCP_LISTEN_PORT}: {exc}")


async def stop_tcp_relay():
    global _server
    server, _server = _server, None
    if server is not None:
        server.close()
        try:
            await server.wait_closed()
        except Exception:
            pass

    writers = list(_active_writers)
    for stream in writers:
        try:
            stream.close()
        except Exception:
            pass

    current = asyncio.current_task()
    handlers = {task for task in _active_handlers if task is not current and not task.done()}
    if handlers:
        _, pending = await asyncio.wait(handlers, timeout=2.0)
        for task in pending:
            task.cancel()
        if pending:
            await asyncio.gather(*pending, return_exceptions=True)

    if writers:
        await asyncio.gather(
            *(stream.wait_closed() for stream in writers),
            return_exceptions=True,
        )
