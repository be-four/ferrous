import sys, os, unittest
import json
from unittest.mock import patch

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ytmstream.client import YTMusic
from ytmstream.exceptions import ResolveError, NoStreamableFormatError
from ytmstream.transport import HTTPResponse

VID = "dQw4w9WgXcQ"

# A realistic (trimmed) player response shape, matching real InnerTube
# /player output structurally: playabilityStatus, videoDetails,
# streamingData.adaptiveFormats with plain `url` fields (the common case
# for the ANDROID client).
FAKE_PLAYER_RESPONSE_OK = {
    "playabilityStatus": {"status": "OK"},
    "videoDetails": {
        "videoId": VID,
        "title": "Never Gonna Give You Up",
        "author": "Rick Astley",
        "lengthSeconds": "212",
        "isLiveContent": False,
        "thumbnail": {
            "thumbnails": [
                {"url": "https://i.ytimg.com/vi/x/default.jpg", "width": 120, "height": 90},
                {"url": "https://i.ytimg.com/vi/x/hqdefault.jpg", "width": 480, "height": 360},
            ]
        },
    },
    "streamingData": {
        "adaptiveFormats": [
            {
                "itag": 140,
                "mimeType": 'audio/mp4; codecs="mp4a.40.2"',
                "bitrate": 129482,
                "audioSampleRate": "44100",
                "audioChannels": 2,
                "contentLength": "3400000",
                "url": "https://rr3---sn-example.googlevideo.com/videoplayback?itag=140",
            },
            {
                "itag": 251,
                "mimeType": 'audio/webm; codecs="opus"',
                "bitrate": 160000,
                "audioSampleRate": "48000",
                "audioChannels": 2,
                "contentLength": "3500000",
                "url": "https://rr3---sn-example.googlevideo.com/videoplayback?itag=251",
            },
            {
                "itag": 137,
                "mimeType": 'video/mp4; codecs="avc1.640028"',
                "bitrate": 2000000,
                "contentLength": "50000000",
                "url": "https://rr3---sn-example.googlevideo.com/videoplayback?itag=137",
            },
        ],
        "formats": [],
    },
}

FAKE_PLAYER_RESPONSE_UNPLAYABLE = {
    "playabilityStatus": {"status": "ERROR", "reason": "Video unavailable"},
    "videoDetails": {},
    "streamingData": {},
}

# A realistic (trimmed) YT Music search response shape: deeply nested
# renderer tree with musicResponsiveListItemRenderer entries.
FAKE_SEARCH_RESPONSE = {
    "contents": {
        "tabbedSearchResultsRenderer": {
            "tabs": [
                {
                    "tabRenderer": {
                        "content": {
                            "sectionListRenderer": {
                                "contents": [
                                    {
                                        "musicShelfRenderer": {
                                            "contents": [
                                                {
                                                    "musicResponsiveListItemRenderer": {
                                                        "overlay": {
                                                            "musicItemThumbnailOverlayRenderer": {
                                                                "content": {
                                                                    "musicPlayButtonRenderer": {
                                                                        "playNavigationEndpoint": {
                                                                            "watchEndpoint": {
                                                                                "videoId": VID
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        },
                                                        "flexColumns": [
                                                            {
                                                                "musicResponsiveListItemFlexColumnRenderer": {
                                                                    "text": {
                                                                        "runs": [
                                                                            {
                                                                                "text": "Never Gonna Give You Up"
                                                                            }
                                                                        ]
                                                                    }
                                                                }
                                                            },
                                                            {
                                                                "musicResponsiveListItemFlexColumnRenderer": {
                                                                    "text": {
                                                                        "runs": [
                                                                            {
                                                                                "text": "Song • Rick Astley • Whenever You Need Somebody • 3:33"
                                                                            }
                                                                        ]
                                                                    }
                                                                }
                                                            },
                                                        ],
                                                    }
                                                }
                                            ]
                                        }
                                    }
                                ]
                            }
                        }
                    }
                }
            ]
        }
    }
}


def _json_response(payload: dict, status: int = 200) -> HTTPResponse:
    raw = json.dumps(payload).encode("utf-8")
    return HTTPResponse(status, {"Content-Type": "application/json"}, raw_body=raw)


class TestResolve(unittest.TestCase):
    def test_resolve_builds_track_from_player_response(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_PLAYER_RESPONSE_OK),
        ):
            track = ytm.resolve(f"https://music.youtube.com/watch?v={VID}")

        self.assertEqual(track.video_id, VID)
        self.assertEqual(track.title, "Never Gonna Give You Up")
        self.assertEqual(track.artist, "Rick Astley")
        self.assertEqual(track.duration_seconds, 212)
        self.assertEqual(track.thumbnail_url, "https://i.ytimg.com/vi/x/hqdefault.jpg")
        self.assertFalse(track.is_live)

    def test_best_audio_format_picks_highest_bitrate_audio_only(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_PLAYER_RESPONSE_OK),
        ):
            track = ytm.resolve(VID)

        best = track.best_audio_format
        self.assertIsNotNone(best)
        self.assertEqual(best.itag, 251)  # opus @160kbps beats mp4a @~129kbps
        self.assertTrue(best.is_audio_only)
        self.assertEqual(best.codec, "opus")
        self.assertIn("itag=251", best.url)

    def test_video_only_formats_excluded_from_audio_pick(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_PLAYER_RESPONSE_OK),
        ):
            track = ytm.resolve(VID)
        self.assertTrue(all(f.is_audio_only for f in [track.best_audio_format]))
        itags = [f.itag for f in track.formats]
        self.assertIn(137, itags)  # video format still present in .formats
        self.assertNotEqual(track.best_audio_format.itag, 137)

    def test_unplayable_video_raises_resolve_error(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_PLAYER_RESPONSE_UNPLAYABLE),
        ):
            with self.assertRaises(ResolveError):
                ytm.resolve(VID)

    def test_playlist_url_raises_resolve_error_pointing_to_get_playlist(self):
        ytm = YTMusic()
        with self.assertRaises(ResolveError):
            ytm.resolve("https://music.youtube.com/playlist?list=PLabc123")

    def test_empty_streaming_data_raises_no_streamable_format(self):
        ytm = YTMusic()
        resp_payload = {
            "playabilityStatus": {"status": "OK"},
            "videoDetails": {"videoId": VID, "title": "x", "author": "y", "lengthSeconds": "1"},
            "streamingData": {},
        }
        with patch("ytmstream.client.post_json", return_value=_json_response(resp_payload)):
            with self.assertRaises(NoStreamableFormatError):
                ytm.resolve(VID)


class TestSearch(unittest.TestCase):
    def test_search_parses_results(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_SEARCH_RESPONSE),
        ):
            results = ytm.search("never gonna give you up")

        self.assertEqual(len(results), 1)
        self.assertEqual(results[0]["video_id"], VID)
        self.assertEqual(results[0]["title"], "Never Gonna Give You Up")
        self.assertEqual(results[0]["artist"], "Rick Astley")

    def test_resolve_free_text_query_uses_search_then_player(self):
        ytm = YTMusic()

        def fake_post_json(url, body, timeout=8.0):
            if "search" in url:
                return _json_response(FAKE_SEARCH_RESPONSE)
            return _json_response(FAKE_PLAYER_RESPONSE_OK)

        with patch("ytmstream.client.post_json", side_effect=fake_post_json):
            track = ytm.resolve("never gonna give you up rick astley")

        self.assertEqual(track.video_id, VID)
        self.assertEqual(track.title, "Never Gonna Give You Up")


class TestStreamFormatRepr(unittest.TestCase):
    def test_track_repr_contains_key_fields(self):
        ytm = YTMusic()
        with patch(
            "ytmstream.client.post_json",
            return_value=_json_response(FAKE_PLAYER_RESPONSE_OK),
        ):
            track = ytm.resolve(VID)
        r = repr(track)
        self.assertIn(VID, r)
        self.assertIn("Rick Astley", r)
        self.assertIn("3:32", r)  # 212s -> 3:32


if __name__ == "__main__":
    unittest.main()
