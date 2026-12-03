"""Serve the browser preview and the project's bundled fonts."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


class PreviewHandler(SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path == '/':
            self.send_response(302)
            self.send_header('Location', '/preview/')
            self.end_headers()
            return
        super().do_GET()


if __name__ == '__main__':
    root = Path(__file__).resolve().parent.parent
    handler = partial(PreviewHandler, directory=str(root))
    print('HGallery preview: http://0.0.0.0:8000/preview/', flush=True)
    ThreadingHTTPServer(('0.0.0.0', 8000), handler).serve_forever()
