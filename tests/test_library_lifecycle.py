import unittest
from unittest.mock import Mock, patch
import catalog


VIDEO = "abcdefghijk"
ROW = dict(url="https://audio.googlevideo.com/audio", protocol="https",
           acodec="mp4a.40.2", vcodec="none", abr=128)

class LibraryLifecycle(unittest.TestCase):
    def setUp(self):
        catalog._matched_video.cache_clear()
        self.addCleanup(catalog._matched_video.cache_clear)
        for replacement in (patch.multiple(catalog, _spotify=None, ytmusic=None),):
            replacement.start()
            self.addCleanup(replacement.stop)

    @patch("spotify_scraper.SpotifyClient")
    @patch("ytmusicapi.YTMusic")
    def test_playlist_and_match(self, music, spotify):
        playlist = spotify.return_value.get_playlist.return_value
        playlist.name, playlist.tracks, playlist.images = "Mix", [], []
        catalog._spotify_client()
        catalog.spotify_link("https://open.spotify.com/playlist/" + "a"*22)
        spotify.return_value.get_playlist.assert_called_once_with("a"*22, max_tracks=50)
        music.return_value.search.return_value = [{"videoId": VIDEO}]
        catalog._music_client()
        track = dict(provider="spotify", title="Song", artist="Artist")
        self.assertEqual(catalog.video_id(track), VIDEO)
        self.assertEqual(catalog.video_id(dict(track, youtube_id=VIDEO)), VIDEO)
        music.assert_called_once()
        music.return_value.search.assert_called_once_with("Song Artist", filter="songs", limit=1)
        music.return_value.get_song.assert_not_called()
        spotify.assert_called_once()
        self.assertEqual(len(spotify.return_value.method_calls), 1)

    @patch("ytmusicapi.YTMusic")
    def test_empty_not_cached(self, music):
        music.return_value.search.side_effect = [[], [{"videoId": VIDEO}]]
        track = dict(provider="spotify", title="Song", artist="Artist")
        with self.assertRaises(catalog.NoRecordingMatch):
            catalog.video_id(track)
        self.assertEqual(catalog.video_id(track), VIDEO)

    def test_bridge_redacts_exceptions(self):
        import ferrous,json
        with patch.object(ferrous, "known_track", side_effect=RuntimeError("private URL")):
            error=json.loads(ferrous.call("", "match_recording", '{"track":{}}'))["error"]
        self.assertIn("RuntimeError", error)
        self.assertNotIn("private URL", error)

