from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import catalog
import listening


def song(key, artist, **metadata):
    return {"id": key, "title": key, "ref": key, "provider": "spotify",
            "artist": artist, "duration": 200_000} | metadata


class ModeTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.db = str(Path(directory.name) / "music.db")
        self.seed = song("seed", "One", tags=["Indie"], album="First release", release_year=2018)
        self.good = song("good", "Two", tags=["Indie"], release_year=2021)
        self.boundary = song("boundary", "Other")
        self.unheard = song("unheard", "New", tags=["Indie"])
        listening.initialize(self.db, [self.seed, self.good, self.boundary, self.unheard])

    def history(self, track, plays, skips):
        with patch("listening.time.time", return_value=100):
            for n in range(plays):
                skip = n < skips
                listening.record(self.db, f"{track['id']}:{n}", track, "skip" if skip else "finish",
                                 2500 if skip else 190_000, 200_000)

    def test_personal_uses_strict_cutoff_and_ignores_unheard_while_favourites_exist(self):
        self.history(self.good, 5, 1)
        self.history(self.boundary, 4, 1)
        listening.feedback(self.db, self.boundary, 1)
        with patch("listening.time.time", return_value=90000):
            got = listening.rank(self.db, self.seed, for_queue=True, queue_mode="personal")
            self.assertEqual(["good"], [item["id"] for item in got])
            got = listening.rank(self.db, self.seed, excluded=["good"], for_queue=True, queue_mode="personal")
            self.assertEqual(["unheard"], [item["id"] for item in got])

    def test_recording_aliases_share_skip_rate(self):
        self.history(dict(self.boundary, youtube_id="abcdefghijk"), 4, 0)
        alternate = dict(self.boundary, id="alternate", title="Alternate release", provider="youtube",
                         ref="abcdefghijk")
        self.history(alternate, 2, 2)
        with patch("listening.time.time", return_value=90000):
            tracks, events, _ = listening.snapshot(self.db)
            history = listening.queue_history(tracks, events, 90000)
            self.assertAlmostEqual(2 / 6, history["boundary|other"].skips)
            got = listening.rank(self.db, self.seed, for_queue=True, queue_mode="personal")
            self.assertFalse({"boundary", "alternate"} & {item["id"] for item in got})

    def test_automatic_modes_skip_recent_recordings_across_providers(self):
        self.history(dict(self.good, youtube_id="abcdefghijk"), 2, 0)
        alternate = dict(self.good, id="duplicate", title="Another edition",
                         provider="youtube", ref="abcdefghijk")
        listening.put(self.db, [alternate])
        with patch("listening.time.time", return_value=6000):
            for mode in ("personal", "search"):
                result = listening.rank(self.db, self.seed, for_queue=True, queue_mode=mode)
                self.assertFalse({"good", "duplicate"} & {song["id"] for song in result})

    def test_search_prioritises_the_seed_without_abandoning_taste(self):
        related = song("related", "Guest", tags=["Indie"], album="First release", release_year=2019)
        other = song("other", "Familiar")
        listening.cache_radio(self.db, self.seed, [related])
        self.history(other, 8, 0)
        with patch("listening.time.time", return_value=90000):
            self.assertEqual("related", listening.rank(
                self.db, self.seed, for_queue=True, queue_mode="search")[0]["id"])
            self.assertEqual("other", listening.rank(
                self.db, self.seed, for_queue=True, queue_mode="personal")[0]["id"])

    def test_home_snapshot_stays_fixed_for_ten_minutes(self):
        with patch("listening.time.time", return_value=1000):
            first = listening.home_recommendations(self.db, True, .3, {})
        listening.feedback(self.db, self.good, 1)
        with patch("listening.time.time", return_value=1599):
            cached = listening.home_recommendations(self.db, True, .3, {})
        with patch("listening.time.time", return_value=1600):
            refreshed = listening.home_recommendations(self.db, True, .3, {})
        self.assertEqual(first, cached)
        self.assertEqual(1600, refreshed["at"])
        self.assertEqual("good", refreshed["tracks"][0]["id"])

    def test_album_returns_provider_track_order(self):
        id_ = "MPREb_ABCD"
        album = {"title": "Release", "tracks": [
            {"title": "Second alphabetically", "videoId": "abcdefghijk"},
            {"title": "First alphabetically", "videoId": "01234567890"}]}
        with patch("catalog.music_request", return_value=album):
            result = catalog.album_for(dict(self.seed, provider="youtube", album_id=id_))
        self.assertEqual(["abcdefghijk", "01234567890"], [track["ref"] for track in result["tracks"]])

    def test_match_uses_secondary_credit_and_soundtrack_title_but_rejects_live(self):
        source = dict(self.seed, title='Song (From "Movie")', artist="Composer, Singer")
        live = dict(self.seed, title="Song (Live)", artist="Singer", ref="livesong000")
        original = dict(self.seed, title="Song", artist="Singer", ref="song0000000")
        self.assertEqual(original, catalog.match(source, [live, original]))
        self.assertIsNone(catalog.best_match(source, [live]))

    def test_search_pairs_metadata_with_playback_id_before_selection(self):
        original = dict(self.seed, provider="youtube", ref="song0000000")
        with patch("catalog.spotify_search", return_value=[self.seed]), \
                patch("catalog.youtube_search", return_value=[original]):
            results = catalog.paired_search("seed One")
        self.assertEqual([dict(self.seed, youtube_id="song0000000")], results)
