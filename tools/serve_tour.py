#!/usr/bin/env python3
"""Serve the generated feature tour so the ROOT URL is the tour itself.

The tour is a build artefact (`tools/parity/build-feature-tour.mjs`), so this server only reads it
and refuses directory listings and path escapes. It is deliberately tiny: no framework, no cache,
no host allowlist to get wrong behind the preview proxy.

Usage:
    python3 tools/serve_tour.py [port]
"""
import http.server
import os
import socketserver
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PAGE = "/tools/parity/feature-tour.html"

CONTENT_TYPES = {
    ".html": "text/html; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".js": "text/javascript; charset=utf-8",
    ".json": "application/json",
    ".png": "image/png",
    ".svg": "image/svg+xml",
    ".woff2": "font/woff2",
}


class Handler(http.server.BaseHTTPRequestHandler):
    def _resolve(self):
        path = self.path.split("?", 1)[0].split("#", 1)[0]
        if path in ("/", "/index.html", "/tour"):
            path = PAGE
        target = os.path.normpath(os.path.join(ROOT, path.lstrip("/")))
        if not target.startswith(ROOT + os.sep) or not os.path.isfile(target):
            return None
        return target

    def do_GET(self):
        target = self._resolve()
        if target is None:
            body = b"not found"
            self.send_response(404)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        with open(target, "rb") as handle:
            payload = handle.read()
        ext = os.path.splitext(target)[1].lower()
        self.send_response(200)
        self.send_header("Content-Type", CONTENT_TYPES.get(ext, "application/octet-stream"))
        self.send_header("Content-Length", str(len(payload)))
        # The tour is regenerated on every build; a stale copy is worse than a slower load.
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, fmt, *args):
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8081
    # 0.0.0.0 so the sandbox preview proxy can reach it; do not bind loopback only.
    with Server(("0.0.0.0", port), Handler) as httpd:
        print(f"feature tour on http://0.0.0.0:{port}/", flush=True)
        httpd.serve_forever()
