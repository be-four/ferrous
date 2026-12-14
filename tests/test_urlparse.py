import sys, os, unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ytmstream.urlparse_yt import (
    extract_video_id,
    extract_playlist_or_browse_id,
    classify_input,
    is_video_id,
)

VID = "dQw4w9WgXcQ"


class TestVideoIdExtraction(unittest.TestCase):
    def test_bare_id(self):
        self.assertEqual(extract_video_id(VID), VID)

    def test_music_watch_url(self):
        self.assertEqual(
            extract_video_id(f"https://music.youtube.com/watch?v={VID}"), VID
        )

    def test_music_watch_url_with_list(self):
        self.assertEqual(
            extract_video_id(f"https://music.youtube.com/watch?v={VID}&list=RDxyz"), VID
        )

    def test_www_youtube_watch(self):
        self.assertEqual(extract_video_id(f"https://www.youtube.com/watch?v={VID}"), VID)

    def test_bare_www_no_scheme(self):
        self.assertEqual(extract_video_id(f"www.youtube.com/watch?v={VID}"), VID)

    def test_youtu_be_short_link(self):
        self.assertEqual(extract_video_id(f"https://youtu.be/{VID}"), VID)

    def test_youtu_be_with_query(self):
        self.assertEqual(extract_video_id(f"https://youtu.be/{VID}?t=30"), VID)

    def test_mobile_url(self):
        self.assertEqual(extract_video_id(f"https://m.youtube.com/watch?v={VID}"), VID)

    def test_shorts_url(self):
        self.assertEqual(extract_video_id(f"https://www.youtube.com/shorts/{VID}"), VID)

    def test_embed_url(self):
        self.assertEqual(extract_video_id(f"https://www.youtube.com/embed/{VID}"), VID)

    def test_invalid_id_length_rejected(self):
        self.assertIsNone(extract_video_id("short"))

    def test_non_youtube_host_rejected(self):
        self.assertIsNone(extract_video_id(f"https://example.com/watch?v={VID}"))

    def test_free_text_query_returns_none(self):
        self.assertIsNone(extract_video_id("Never Gonna Give You Up Rick Astley"))

    def test_is_video_id_rejects_short_strings(self):
        self.assertFalse(is_video_id("abc"))
        self.assertTrue(is_video_id("dQw4w9WgXcQ"))

    def test_is_video_id_allows_underscore_and_dash(self):
        self.assertTrue(is_video_id("a_B-9xY_1-Q"))


class TestPlaylistExtraction(unittest.TestCase):
    def test_list_param(self):
        url = "https://music.youtube.com/playlist?list=PLabcdefg12345"
        self.assertEqual(extract_playlist_or_browse_id(url), "PLabcdefg12345")

    def test_browse_path(self):
        url = "https://music.youtube.com/browse/MPREb_abcdefghij12"
        self.assertEqual(extract_playlist_or_browse_id(url), "MPREb_abcdefghij12")

    def test_watch_url_with_list_also_works(self):
        url = f"https://music.youtube.com/watch?v={VID}&list=RDAMVM{VID}"
        self.assertEqual(extract_playlist_or_browse_id(url), f"RDAMVM{VID}")


class TestClassifyInput(unittest.TestCase):
    def test_classifies_bare_id_as_video(self):
        self.assertEqual(classify_input(VID), ("video", VID))

    def test_classifies_watch_url_as_video(self):
        kind, val = classify_input(f"https://music.youtube.com/watch?v={VID}")
        self.assertEqual((kind, val), ("video", VID))

    def test_classifies_playlist_url_as_playlist(self):
        kind, val = classify_input("https://music.youtube.com/playlist?list=PLxyz")
        self.assertEqual((kind, val), ("playlist", "PLxyz"))

    def test_classifies_free_text_as_query(self):
        kind, val = classify_input("lofi hip hop beats")
        self.assertEqual((kind, val), ("query", "lofi hip hop beats"))

    def test_classifies_garbage_youtube_url_as_video_with_empty_id(self):
        kind, val = classify_input("https://www.youtube.com/feed/trending")
        self.assertEqual(kind, "video")
        self.assertEqual(val, "")


if __name__ == "__main__":
    unittest.main()
