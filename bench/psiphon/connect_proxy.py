#!/usr/bin/env python3
"""A plain HTTP CONNECT proxy for the Psiphon benchmark.

In the app, Psiphon dials through the HTTP proxy of the Author core (UpstreamProxyURL = http://127.0.0.1:<port>);
here it dials through this proxy instead, inside the network namespace whose link is shaped with netem. Every
CONNECT is logged as one line on stderr ("CONNECT <host>:<port> ok|fail <ms>") so the benchmark can count how
many server dials Psiphon made for a connect.

Usage: connect_proxy.py 127.0.0.1:3128
"""
import asyncio
import sys
import time


async def pipe(reader, writer):
    try:
        while True:
            data = await reader.read(65536)
            if not data:
                break
            writer.write(data)
            await writer.drain()
    except Exception:
        pass
    finally:
        try:
            writer.close()
        except Exception:
            pass


def log(msg):
    sys.stderr.write("%.3f %s\n" % (time.time(), msg))
    sys.stderr.flush()


async def handle(client_reader, client_writer):
    try:
        line = await asyncio.wait_for(client_reader.readline(), 60)
        if not line:
            return
        parts = line.split()
        while True:
            header = await asyncio.wait_for(client_reader.readline(), 60)
            if header in (b"\r\n", b"\n", b""):
                break
        if len(parts) < 3:
            client_writer.write(b"HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n")
            await client_writer.drain()
            return
        if parts[0].upper() == b"CONNECT":
            host, _, port = parts[1].rpartition(b":")
            started = time.time()
            try:
                upstream_reader, upstream_writer = await asyncio.wait_for(
                    asyncio.open_connection(host.decode("idna"), int(port or 443)), 30)
            except Exception as e:
                log("CONNECT %s fail %d %s" % (parts[1].decode("ascii", "replace"),
                                                (time.time() - started) * 1000, type(e).__name__))
                client_writer.write(b"HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n")
                await client_writer.drain()
                return
            log("CONNECT %s ok %d" % (parts[1].decode("ascii", "replace"), (time.time() - started) * 1000))
            client_writer.write(b"HTTP/1.1 200 Connection Established\r\n\r\n")
            await client_writer.drain()
            await asyncio.gather(pipe(client_reader, upstream_writer),
                                 pipe(upstream_reader, client_writer), return_exceptions=True)
        else:
            # A plain http:// request: forward it unchanged and relay the answer.
            from urllib.parse import urlsplit
            u = urlsplit(parts[1].decode("ascii", "replace"))
            path = (u.path or "/") + (("?" + u.query) if u.query else "")
            try:
                upstream_reader, upstream_writer = await asyncio.wait_for(
                    asyncio.open_connection(u.hostname, u.port or 80), 30)
                upstream_writer.write(parts[0] + b" " + path.encode("ascii") + b" HTTP/1.1\r\nHost: " +
                                      u.netloc.encode("ascii") + b"\r\nConnection: close\r\n\r\n")
                await upstream_writer.drain()
                await pipe(upstream_reader, client_writer)
            except Exception as e:
                log("HTTP %s fail %s" % (u.netloc, type(e).__name__))
    except Exception:
        pass
    finally:
        try:
            client_writer.close()
        except Exception:
            pass


async def main():
    listen_host, listen_port = sys.argv[1].rsplit(":", 1)
    server = await asyncio.start_server(handle, listen_host, int(listen_port))
    log("proxy listening on %s:%s" % (listen_host, listen_port))
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main())
