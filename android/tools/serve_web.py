#!/usr/bin/env python3
"""Serves the built website to an emulator, for the app's sky page: python3 tools/serve_web.py <web/dist> [port]

Pages of the app get index.html, as on the real site; whatever belongs to the server isn't there."""
import functools
import http.server
import pathlib
import sys


class Site(http.server.SimpleHTTPRequestHandler):
    def send_head(self):
        path = self.path.split("?")[0]
        if "." not in path.rsplit("/", 1)[-1] and not path.startswith(("/v1", "/data", "/session")):
            self.path = "/index.html"
        return super().send_head()

    def log_message(self, what, *args):
        print("web:", what % args, flush=True)


class Server(http.server.ThreadingHTTPServer):
    # A page asks for dozens of things at once, and five in line is the default.
    request_queue_size = 128


folder = pathlib.Path(sys.argv[1]).resolve()
assert (folder / "index.html").is_file(), f"no website in {folder}"
Server(("127.0.0.1", int((sys.argv[2:] or ["8098"])[0])), functools.partial(Site, directory=str(folder))).serve_forever()
