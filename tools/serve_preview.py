#!/usr/bin/env python3
"""Serve the DYNOVA internal preview so that the ROOT URL is the app itself.

Using `python -m http.server` in the repo root makes "/" return a directory listing, which
looks like a broken preview. This server maps "/" to the internal reference bundle,
refuses to list directories, and keeps everything inside the repo root.

Usage:
    python3 tools/serve_preview.py [port]
"""
import http.server
import os
import socketserver
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = "/dynova-preview-legacy.html"
REDESIGN = "/dynova-preview.html"

CTYPES = {
    ".html": "text/html; charset=utf-8",
    ".js": "text/javascript; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".json": "application/json",
    ".png": "image/png",
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".webp": "image/webp",
    ".svg": "image/svg+xml",
    ".woff": "font/woff",
    ".woff2": "font/woff2",
    ".ttf": "font/ttf",
    ".ico": "image/x-icon",
}


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        path = self.path.split("?")[0].split("#")[0]
        if path in ("/", "/index.html", "/preview", "/dynova"):
            path = APP
        elif path == "/redesign":
            path = REDESIGN

        target = os.path.abspath(os.path.join(ROOT, path.lstrip("/")))
        inside = target == ROOT or target.startswith(ROOT + os.sep)

        if not inside or not os.path.isfile(target):
            if path == "/favicon.ico":
                self.send_response(204)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            body = b"404 Not Found\n"
            self.send_response(404)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            try:
                self.wfile.write(body)
            except (BrokenPipeError, ConnectionResetError):
                pass
            return

        with open(target, "rb") as fh:
            data = fh.read()

        ext = os.path.splitext(target)[1].lower()
        self.send_response(200)
        self.send_header("Content-Type", CTYPES.get(ext, "application/octet-stream"))
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_HEAD(self):
        self.do_GET()

    def log_message(self, *args):
        pass


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8000
    with Server(("0.0.0.0", port), Handler) as httpd:
        print(f"DYNOVA preview on http://0.0.0.0:{port}/  ->  {APP}")
        httpd.serve_forever()
