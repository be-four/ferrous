import unittest
from unittest.mock import patch

import catalog


class ArtistLyricsTests(unittest.TestCase):
    def test_artist_matches_the_name_and_converts_top_tracks(self):
        class Provider:
            def search(self, name, **kwargs):
                return [{"artist": "Another Artist", "browseId": "other"},
                        {"artist": "Vishal Mishra", "browseId": "vishal"}]

            def get_artist(self, channel):
                if channel != "vishal":
                    raise AssertionError("Selected another artist")
                return {"name": "Vishal Mishra", "description": "Artist biography",
                        "thumbnails": [{"url": "small", "width": 80}, {"url": "large", "width": 800}],
                        "songs": {"results": [{"videoId": "vHusnHZCWMc", "title": "Track", "album": "Album A"}]}}

        with patch.object(catalog, "music_request", side_effect=lambda call: call(Provider())), \
                patch("spotify_scraper.SpotifyClient", side_effect=TimeoutError()):
            result = catalog.artist_profile("Vishal Mishra")
        self.assertEqual("large", result["art"])
        self.assertEqual("Album A", result["tracks"][0]["album"])
        self.assertEqual("Vishal Mishra", result["tracks"][0]["artist"])

    def test_lyrics_preserve_provider_attribution(self):
        class Provider:
            def get_watch_playlist(self, **kwargs):
                return {"lyrics": "MPLYt_test"}

            def get_lyrics(self, browse_id, timestamps=False):
                self.browse_id = browse_id
                return {"lyrics": "Fixture line", "source": "Test provider"}

        with patch.object(catalog, "music_request", side_effect=lambda call: call(Provider())):
            self.assertEqual({"text": "Fixture line", "source": "Test provider"}, catalog.lyrics("bxFmAE505r8"))

    def test_timed_provider_lyrics_keep_the_cue_times(self):
        from types import SimpleNamespace

        class Provider:
            def get_watch_playlist(self, **kwargs):
                return {"lyrics": "MPLYt_test"}

            def get_lyrics(self, browse_id, timestamps=False):
                self.timestamps = timestamps
                return {"lyrics": [SimpleNamespace(start_time=68250, text="Cue line")],
                        "source": "Provider", "hasTimestamps": True}

        provider = Provider()
        with patch.object(catalog, "music_request", side_effect=lambda call: call(provider)):
            result = catalog.lyrics("bxFmAE505r8")
        self.assertTrue(provider.timestamps)
        self.assertEqual({"text": "[01:08.250]Cue line", "source": "Provider"}, result)
