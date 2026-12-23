"""Static server for the live preview.

The preview is rebuilt on every change, so nothing may be cached: the default
http.server lets the browser and the preview proxy reuse an old document, which
makes a new build look like the old one. Everything here is served no-store and
conditional requests are stripped so a revalidation can never answer 304.
"""
import functools
import os
import re
import sys
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

BUILD = "live-6"
CONDITIONAL = ("If-None-Match", "If-Modified-Since", "If-Match", "If-Unmodified-Since")


# every old route of the picture gallery belongs to the app now
GONE = ("/shots/", "/screens.html", "/screens")


class Handler(SimpleHTTPRequestHandler):
    def do_GET(self):
        if any(self.path.startswith(g) for g in GONE):
            self.send_response(302)
            self.send_header("Location", "/")
            self.end_headers()
            return
        if self.headers.get("Range") and self.serve_range():
            return
        super().do_GET()

    def serve_range(self):
        """Byte ranges for the device recording: without 206 a browser cannot
        seek an MP4, and this file keeps its moov atom at the end."""
        match = re.match(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        if not match:
            return False
        path = self.translate_path(self.path)
        if not os.path.isfile(path):
            return False
        size = os.path.getsize(path)
        start = int(match.group(1)) if match.group(1) else 0
        end = int(match.group(2)) if match.group(2) else size - 1
        if start >= size or end < start:
            self.send_response(416)
            self.send_header("Content-Range", "bytes */%d" % size)
            self.end_headers()
            return True
        end = min(end, size - 1)
        length = end - start + 1
        self.send_response(206)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(length))
        self.end_headers()
        with open(path, "rb") as fh:
            fh.seek(start)
            remaining = length
            while remaining > 0:
                chunk = fh.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)
        return True

    def send_head(self):
        for header in CONDITIONAL:
            if header in self.headers:
                del self.headers[header]
        return super().send_head()

    def end_headers(self):
        self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        self.send_header("Pragma", "no-cache")
        self.send_header("Expires", "0")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("X-Preview-Build", BUILD)
        super().end_headers()

    def log_message(self, fmt, *args):
        with open("/tmp/preview-access.log", "a") as fh:
            fh.write("%s %s\n" % (self.log_date_time_string(), fmt % args))


if __name__ == "__main__":
    root = sys.argv[1] if len(sys.argv) > 1 else "."
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 8080
    handler = functools.partial(Handler, directory=root)
    print("serving %s on 0.0.0.0:%d build=%s" % (root, port, BUILD), flush=True)
    ThreadingHTTPServer(("0.0.0.0", port), handler).serve_forever()
