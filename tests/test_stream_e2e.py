import sys, os, unittest
from unittest.mock import patch

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ytmstream.client import YTMusic
from ytmstream.models import Track, StreamFormat
from ytmstream.transport import HTTPResponse, CaseInsensitiveDict


class _FakeStream:
    def __init__(self, data, chunk=4096):
        self.data = data
        self.pos = 0
        self.chunk = chunk

    def read(self, n):
        end = min(self.pos + min(n, self.chunk), len(self.data))
        c = self.data[self.pos : end]
        self.pos = end
        return c

    def close(self):
        pass


class TestStreamEndToEnd(unittest.TestCase):
    def test_stream_yields_audio_bytes_from_format_url(self):
        fake_audio = b"\x00\x01FAKEMP3AUDIOBYTES" * 1000
        track = Track(video_id="x" * 11, title="t", artist="a")
        track.formats.append(
            StreamFormat(
                itag=251,
                url="https://rr-fake.googlevideo.com/videoplayback?itag=251",
                mime_type="audio/webm",
                bitrate=160000,
                is_audio_only=True,
            )
        )

        fake_resp = HTTPResponse(
            200,
            CaseInsensitiveDict({}),
            stream_body=_FakeStream(fake_audio),
        )

        ytm = YTMusic()
        with patch("ytmstream.client.get", return_value=fake_resp):
            collected = b"".join(ytm.stream(track, chunk_size=1024))

        self.assertEqual(collected, fake_audio)

    def test_stream_raises_on_no_audio_format(self):
        from ytmstream.exceptions import NoStreamableFormatError

        track = Track(video_id="y" * 11, title="t", artist="a")  # no formats
        ytm = YTMusic()
        with self.assertRaises(NoStreamableFormatError):
            list(ytm.stream(track))


if __name__ == "__main__":
    unittest.main()
