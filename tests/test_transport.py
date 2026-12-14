import sys, os, unittest
import gzip

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ytmstream.transport import CaseInsensitiveDict, HTTPResponse


class TestCaseInsensitiveDict(unittest.TestCase):
    def test_get_is_case_insensitive(self):
        d = CaseInsensitiveDict({"Content-Encoding": "gzip"})
        self.assertEqual(d.get("content-encoding"), "gzip")
        self.assertEqual(d.get("CONTENT-ENCODING"), "gzip")
        self.assertEqual(d.get("Content-Encoding"), "gzip")

    def test_contains_is_case_insensitive(self):
        d = CaseInsensitiveDict({"X-Foo": "1"})
        self.assertIn("x-foo", d)
        self.assertIn("X-FOO", d)

    def test_setitem_normalises_case(self):
        d = CaseInsensitiveDict()
        d["Host"] = "example.com"
        self.assertEqual(d.get("host"), "example.com")

    def test_constructed_from_list_of_tuples(self):
        d = CaseInsensitiveDict([("Server", "nginx"), ("Date", "today")])
        self.assertEqual(d.get("server"), "nginx")

    def test_missing_key_returns_default(self):
        d = CaseInsensitiveDict()
        self.assertIsNone(d.get("nope"))
        self.assertEqual(d.get("nope", "fallback"), "fallback")


class TestHTTPResponseDecompression(unittest.TestCase):
    def test_body_decompresses_gzip(self):
        raw_text = b"hello world" * 100
        compressed = gzip.compress(raw_text)
        resp = HTTPResponse(
            200, CaseInsensitiveDict({"Content-Encoding": "gzip"}), raw_body=compressed
        )
        self.assertEqual(resp.body, raw_text)

    def test_body_passthrough_when_no_encoding(self):
        raw_text = b"plain text body"
        resp = HTTPResponse(200, CaseInsensitiveDict({}), raw_body=raw_text)
        self.assertEqual(resp.body, raw_text)

    def test_text_decodes_utf8(self):
        resp = HTTPResponse(200, CaseInsensitiveDict({}), raw_body="héllo".encode("utf-8"))
        self.assertEqual(resp.text(), "héllo")

    def test_json_parses_body(self):
        resp = HTTPResponse(200, CaseInsensitiveDict({}), raw_body=b'{"a": 1, "b": [2,3]}')
        self.assertEqual(resp.json(), {"a": 1, "b": [2, 3]})

    def test_iter_bytes_on_buffered_response_yields_all_data_in_chunks(self):
        data = b"x" * 10000
        resp = HTTPResponse(200, CaseInsensitiveDict({}), raw_body=data)
        chunks = list(resp.iter_bytes(chunk_size=4096))
        self.assertEqual(b"".join(chunks), data)
        self.assertEqual(len(chunks), 3)  # 4096 + 4096 + 1808


class _FakeStreamBody:
    """Mimics the minimal surface of http.client.HTTPResponse used by
    HTTPResponse.iter_bytes for the streaming (non-buffered) path."""

    def __init__(self, data: bytes, chunk_size: int = 16):
        self._data = data
        self._pos = 0
        self._chunk_size = chunk_size
        self.closed = False

    def read(self, n):
        # Simulate the socket only ever handing back up to n bytes,
        # regardless of how much was requested -- same contract as a
        # real socket read.
        end = min(self._pos + min(n, self._chunk_size), len(self._data))
        chunk = self._data[self._pos : end]
        self._pos = end
        return chunk

    def close(self):
        self.closed = True


class TestHTTPResponseStreaming(unittest.TestCase):
    def test_iter_bytes_streams_plain_body(self):
        data = b"abcdefghijklmnopqrstuvwxyz" * 50
        stream = _FakeStreamBody(data, chunk_size=23)
        resp = HTTPResponse(200, CaseInsensitiveDict({}), stream_body=stream)
        collected = b"".join(resp.iter_bytes(chunk_size=8192))
        self.assertEqual(collected, data)
        self.assertTrue(stream.closed)  # closed automatically at EOF

    def test_iter_bytes_streams_and_decompresses_gzip_incrementally(self):
        raw = b"streamed audio bytes " * 500
        compressed = gzip.compress(raw)
        stream = _FakeStreamBody(compressed, chunk_size=37)
        resp = HTTPResponse(
            200, CaseInsensitiveDict({"Content-Encoding": "gzip"}), stream_body=stream
        )
        collected = b"".join(resp.iter_bytes(chunk_size=4096))
        self.assertEqual(collected, raw)


if __name__ == "__main__":
    unittest.main()
