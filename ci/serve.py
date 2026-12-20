"""Static server for the live preview.

The preview is rebuilt on every change, so nothing may be cached: the default
http.server lets the browser and the preview proxy reuse an old document, which
makes a new build look like the old one. Everything here is served no-store and
conditional requests are stripped so a revalidation can never answer 304.
"""
import functools
import sys
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

BUILD = "live-3"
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
        super().do_GET()

    def send_head(self):
        for header in CONDITIONAL:
            if header in self.headers:
                del self.headers[header]
        return super().send_head()

    def end_headers(self):
        self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        self.send_header("Pragma", "no-cache")
        self.send_header("Expires", "0")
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
