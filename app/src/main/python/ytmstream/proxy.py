"""Capability-based local audio relay. No arbitrary URL input over HTTP."""
import re
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit
from . import transport


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, detail):
        body = detail.encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        with self.server.lock:
            entry = self.server.items.pop(self.path, None)
            if entry:
                self.server.items[self.path] = entry
        if not entry:
            return self.reply(404, "Unknown or expired local stream")
        vid, url, opener = entry
        requested = self.headers.get("Range")
        if requested and not re.fullmatch(r"bytes=(?:\d+-\d*|-\d+)", requested):
            return self.reply(416, "Expected a single byte range")
        upstream = None
        sent = False
        try:
            upstream = opener(requested) if opener else transport.get(url, headers=transport.media_headers(requested),
                                     timeout=self.server.media_timeout, stream=True)
            status = upstream.status
            if status not in (200, 206):
                detail = next(upstream.iter_bytes(4096), b"").decode(errors="replace")
                detail = re.sub(r'https?://\S+', '[URL hidden]', detail)
                sent = True
                if status == 416 and upstream.headers.get("Content-Range"):
                    self.send_response(416)
                    self.send_header("Content-Range", upstream.headers.get("Content-Range"))
                    self.end_headers()
                    return
                return self.reply(status if 400 <= status <= 599 else 502,
                                  f"Python CDN GET • {vid} • HTTP {status}\n{detail}")
            self.send_response(status)
            for key in ("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"):
                value = upstream.headers.get(key)
                if value:
                    self.send_header(key, value)
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            sent = True
            for part in upstream.iter_bytes(32768):
                self.wfile.write(part)
        except Exception as exc:
            if not sent:
                msg = re.sub(r'https?://\S+', '[URL hidden]', str(exc))
                self.reply(502, f"Python CDN GET • {vid} • {type(exc).__name__}: {msg}")
        finally:
            if upstream:
                upstream.close()


class Relay:
    def __init__(self, timeout):
        self.http = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.http.lock = threading.Lock()
        self.http.items = {}
        self.http.media_timeout = timeout
        self.thread = threading.Thread(target=self.http.serve_forever,
                                       args=(0.05,), daemon=True)
        self.thread.start()

    def add(self, track):
        u = urlsplit(track.stream_url)
        if u.scheme != "https" or not (u.hostname or "").endswith(".googlevideo.com"):
            raise ValueError("Expected a secure Google video CDN URL")
        path = "/" + secrets.token_urlsafe(32)
        with self.http.lock:
            items = self.http.items
            if len(items) >= 16:
                del items[next(iter(items))]
            items[path] = (track.video_id, track.stream_url, getattr(track, "open_audio", None))
        return f"http://127.0.0.1:{self.http.server_port}{path}"

    def close(self):
        self.http.shutdown()
        self.http.server_close()
        self.thread.join()
        self.http.items.clear()
