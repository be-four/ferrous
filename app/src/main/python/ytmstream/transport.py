"""
Minimal, fast HTTP/HTTPS transport built only on the standard library.

Uses http.client directly (rather than urllib.request) so we can keep
persistent, reusable connections per host -- this materially cuts latency
on repeated InnerTube calls because the TLS handshake is only paid once
per host per process.
"""

from __future__ import annotations

import gzip
import http.client
import json
import socket
import ssl
import threading
import zlib
from urllib.parse import urlsplit

from .exceptions import NetworkError

DEFAULT_TIMEOUT = 8.0  # seconds; keep tight so resolve() stays under budget
USER_AGENT_DEFAULT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36"

def media_headers(byte_range=None):
    """Same identity as the player POST. Keep byte offsets uncompressed."""
    headers = {"User-Agent": USER_AGENT_DEFAULT, "Accept-Encoding": "identity"}
    if byte_range:
        headers["Range"] = byte_range
    return headers


_SSL_CONTEXT = ssl.create_default_context()


class CaseInsensitiveDict(dict):
    """
    http.client.HTTPResponse.getheaders() returns header names exactly
    as the server sent them (frequently all-lowercase, e.g. 'content-
    encoding'), but calling code conventionally looks things up with
    canonical casing ('Content-Encoding'). A plain dict silently fails
    that lookup -- store everything lowercased internally and normalise
    on both get() and __getitem__ so callers never have to think about it.
    """

    def __init__(self, data=None):
        super().__init__()
        if data:
            for k, v in (data.items() if isinstance(data, dict) else data):
                super().__setitem__(k.lower(), v)

    def __setitem__(self, key, value):
        super().__setitem__(key.lower(), value)

    def __getitem__(self, key):
        return super().__getitem__(key.lower())

    def __contains__(self, key):
        return super().__contains__(key.lower())

    def get(self, key, default=None):
        return super().get(key.lower(), default)


class HTTPResponse:
    """A fully-read or streamable HTTP response, decompressed if needed."""

    __slots__ = ("status", "headers", "_raw", "_conn", "_stream_body", "_decoder")

    def __init__(self, status, headers, raw_body=None, conn=None, stream_body=None):
        self.status = status
        self.headers = headers
        self._raw = raw_body
        self._conn = conn
        self._stream_body = stream_body
        self._decoder = None

    def _decompress(self, data: bytes) -> bytes:
        enc = (self.headers.get("Content-Encoding") or "").lower()
        if enc == "gzip":
            return gzip.decompress(data)
        if enc == "deflate":
            try:
                return zlib.decompress(data)
            except zlib.error:
                return zlib.decompress(data, -zlib.MAX_WBITS)
        return data

    @property
    def body(self) -> bytes:
        return self._decompress(self._raw) if self._raw is not None else b""

    def text(self) -> str:
        return self.body.decode("utf-8", errors="replace")

    def json(self):
        return json.loads(self.text())

    def iter_bytes(self, chunk_size: int = 65536):
        """
        Stream the response body in chunks. Handles the common
        Content-Encoding: gzip case by decompressing incrementally so
        a caller gets ready-to-play bytes immediately.
        """
        if self._raw is not None:
            # Already fully buffered (small JSON responses etc).
            data = self.body
            for i in range(0, len(data), chunk_size):
                yield data[i : i + chunk_size]
            return

        enc = (self.headers.get("Content-Encoding") or "").lower()
        decompressor = None
        if enc == "gzip":
            decompressor = zlib.decompressobj(16 + zlib.MAX_WBITS)
        elif enc == "deflate":
            decompressor = zlib.decompressobj()

        try:
            while True:
                chunk = self._stream_body.read(chunk_size)
                if not chunk:
                    break
                if decompressor:
                    yield decompressor.decompress(chunk)
                else:
                    yield chunk
            if decompressor:
                tail = decompressor.flush()
                if tail:
                    yield tail
        finally:
            self.close()

    def close(self):
        try:
            if self._stream_body is not None:
                self._stream_body.close()
        except Exception:
            pass
        try:
            if self._conn is not None:
                self._conn.close()
        except Exception:
            pass


class ConnectionPool:
    """
    Tiny per-host keep-alive connection cache. Thread-safe enough for the
    simple reuse pattern we need (checkout / checkin, not a full pool).
    """

    def __init__(self, timeout: float = DEFAULT_TIMEOUT):
        self._conns: dict[str, http.client.HTTPSConnection] = {}
        self._lock = threading.Lock()
        self._timeout = timeout

    def _make_conn(self, host: str, port: int, scheme: str):
        if scheme == "https":
            return http.client.HTTPSConnection(
                host, port, timeout=self._timeout, context=_SSL_CONTEXT
            )
        return http.client.HTTPConnection(host, port, timeout=self._timeout)

    def get(self, host: str, port: int, scheme: str):
        key = f"{scheme}://{host}:{port}"
        with self._lock:
            conn = self._conns.pop(key, None)
        if conn is not None:
            return conn
        return self._make_conn(host, port, scheme)

    def put_back(self, host: str, port: int, scheme: str, conn):
        key = f"{scheme}://{host}:{port}"
        with self._lock:
            # Only keep one idle connection per host; close any extra.
            old = self._conns.get(key)
            if old is not None and old is not conn:
                try:
                    old.close()
                except Exception:
                    pass
            self._conns[key] = conn

    def close_all(self):
        with self._lock:
            for conn in self._conns.values():
                try:
                    conn.close()
                except Exception:
                    pass
            self._conns.clear()


_pool = ConnectionPool()


def request(
    method: str,
    url: str,
    headers: dict | None = None,
    body: bytes | str | None = None,
    timeout: float = DEFAULT_TIMEOUT,
    stream: bool = False,
    allow_redirects: bool = True,
    _redirects_left: int = 5,
) -> HTTPResponse:
    """
    Perform a single HTTP(S) request using only the standard library.

    stream=True keeps the underlying socket open and returns a response
    whose .iter_bytes() can be consumed lazily -- used for actual audio
    streaming so we never have to buffer a whole song in memory.
    """
    parts = urlsplit(url)
    scheme = parts.scheme or "https"
    host = parts.hostname
    port = parts.port or (443 if scheme == "https" else 80)
    path = parts.path or "/"
    if parts.query:
        path += "?" + parts.query

    req_headers = CaseInsensitiveDict(
        {
            "Host": host,
            "User-Agent": USER_AGENT_DEFAULT,
            "Accept-Encoding": "gzip, deflate",
            "Connection": "keep-alive",
        }
    )
    if headers:
        for k, v in headers.items():
            req_headers[k] = v

    if isinstance(body, str):
        body = body.encode("utf-8")
    if body is not None:
        req_headers.setdefault("Content-Length", str(len(body)))

    conn = _pool.get(host, port, scheme)
    try:
        conn.request(method, path, body=body, headers=req_headers)
        resp = conn.getresponse()
    except (socket.timeout, OSError, http.client.HTTPException) as exc:
        try:
            conn.close()
        except Exception:
            pass
        # One silent retry with a fresh connection -- keep-alive sockets
        # on the other end can die between requests.
        conn = _pool._make_conn(host, port, scheme)
        try:
            conn.request(method, path, body=body, headers=req_headers)
            resp = conn.getresponse()
        except (socket.timeout, OSError, http.client.HTTPException) as exc2:
            raise NetworkError(f"request to {host} failed: {exc2}") from exc2

    status = resp.status
    resp_headers = CaseInsensitiveDict(resp.getheaders())

    if (
        allow_redirects
        and status in (301, 302, 303, 307, 308)
        and _redirects_left > 0
        and "Location" in resp_headers
    ):
        location = resp_headers["Location"]
        if location.startswith("/"):
            location = f"{scheme}://{host}{location}"
        resp.read()  # drain
        _pool.put_back(host, port, scheme, conn)
        return request(
            "GET" if status == 303 else method,
            location,
            headers=headers,
            body=None if status == 303 else body,
            timeout=timeout,
            stream=stream,
            allow_redirects=allow_redirects,
            _redirects_left=_redirects_left - 1,
        )

    if stream:
        # Caller owns the connection lifecycle now; it will be closed
        # when HTTPResponse.close() runs out of data.
        return HTTPResponse(status, resp_headers, raw_body=None, conn=conn, stream_body=resp)

    raw = resp.read()
    _pool.put_back(host, port, scheme, conn)
    return HTTPResponse(status, resp_headers, raw_body=raw, conn=None, stream_body=None)


def get(url, headers=None, timeout=DEFAULT_TIMEOUT, stream=False):
    return request("GET", url, headers=headers, timeout=timeout, stream=stream)


def post_json(url, payload: dict, headers=None, timeout=DEFAULT_TIMEOUT) -> HTTPResponse:
    body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
    h = {"Content-Type": "application/json"}
    if headers:
        h.update(headers)
    return request("POST", url, headers=h, body=body, timeout=timeout)
