"""Low-latency, bounded socket defaults shared by the VLESS relay transports.

The OS keeps its normal TCP buffer auto-tuning unless an operator explicitly sets
RELAY_SOCKET_BUFFER_BYTES after measuring a particular host/network profile. Large
fixed buffers can hide backpressure and multiply memory use across many tunnels.
"""

from __future__ import annotations

import os
import socket


def _int_env(name: str, default: int, minimum: int, maximum: int) -> int:
    try:
        value = int(os.environ.get(name, str(default)))
    except (TypeError, ValueError):
        value = default
    return max(minimum, min(maximum, value))


KEEPALIVE_IDLE_SEC = _int_env("RELAY_KEEPALIVE_IDLE_SEC", 60, 10, 3600)
KEEPALIVE_INTERVAL_SEC = _int_env("RELAY_KEEPALIVE_INTERVAL_SEC", 15, 1, 600)
KEEPALIVE_PROBES = _int_env("RELAY_KEEPALIVE_PROBES", 4, 1, 20)
# 0 leaves send/receive sizing to the kernel's TCP auto-tuner; opt in only after profiling.
SOCKET_BUFFER_BYTES = _int_env("RELAY_SOCKET_BUFFER_BYTES", 0, 0, 8 * 1024 * 1024)


def tune_socket(sock) -> None:
    """Apply safe, best-effort TCP latency and dead-peer options to a stream socket."""
    if sock is None:
        return
    try:
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    except (AttributeError, OSError):
        pass
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
    except (AttributeError, OSError):
        pass

    idle_option = getattr(socket, "TCP_KEEPIDLE", getattr(socket, "TCP_KEEPALIVE", None))
    for option, value in (
        (idle_option, KEEPALIVE_IDLE_SEC),
        (getattr(socket, "TCP_KEEPINTVL", None), KEEPALIVE_INTERVAL_SEC),
        (getattr(socket, "TCP_KEEPCNT", None), KEEPALIVE_PROBES),
    ):
        if option is None:
            continue
        try:
            sock.setsockopt(socket.IPPROTO_TCP, option, value)
        except OSError:
            pass

    if SOCKET_BUFFER_BYTES > 0:
        for option in (socket.SO_SNDBUF, socket.SO_RCVBUF):
            try:
                sock.setsockopt(socket.SOL_SOCKET, option, SOCKET_BUFFER_BYTES)
            except OSError:
                pass


def tune_stream_writer(writer) -> None:
    """Tune the TCP socket owned by an asyncio StreamWriter, when available."""
    try:
        sock = writer.transport.get_extra_info("socket")
    except (AttributeError, RuntimeError):
        return
    tune_socket(sock)
