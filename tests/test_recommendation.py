import json
import sqlite3
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import catalog
import ferrous
import listening

STARTER = Path(__file__).resolve().parents[1] / "app/src/main/assets/starter.json"


class RecommendationTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.path = str(Path(self.folder.name) / "listening.db")
        self.tracks = json.loads(STARTER.read_text())
        listening.initialize(self.path, self.tracks)

    def test_cold_start_and_artist_spacing(self):
        result = listening.rank(self.path)
        self.assertEqual(6, len(result))
        self.assertEqual("demo:ember", result[0]["id"])
        self.assertTrue(all(one["artist"] != two["artist"] for one, two in zip(result, result[1:])))

    def test_explicit_like_and_early_skips_change_order(self):
        liked = self.tracks[2]
        skipped = self.tracks[1]
        listening.feedback(self.path, liked, 1)
        for number in range(4):
            listening.record(self.path, str(number), skipped, "skip", 2500, 46_000)
        ranked = listening.rank(self.path)
        self.assertEqual(liked["id"], ranked[0]["id"])
        self.assertEqual(skipped["id"], ranked[-1]["id"])

    def test_feedback_is_reversible_and_veto_applies_when_learning_is_off(self):
        hidden = self.tracks[1]
        listening.feedback(self.path, hidden, -1)
        self.assertNotIn(hidden["id"], [t["id"] for t in listening.rank(self.path, personalized=False)])
        self.assertEqual([hidden], listening.library(self.path)["hidden"])
        listening.feedback(self.path, hidden, 0)
        self.assertIn(hidden["id"], [t["id"] for t in listening.rank(self.path)])

    def test_queue_excludes_recent_plays_anchor_and_alternate_sources(self):
        anchor, recent = self.tracks[:2]
        duplicate = dict(anchor, id="yt:duplicate", provider="youtube", title=anchor["title"] + " (Official Video)")
        listening.put(self.path, [duplicate])
        listening.record(self.path, "played", recent, "finish", 45_000, 46_000)
        picks = listening.rank(self.path, anchor, [self.tracks[2]["id"]], for_queue=True)
        self.assertTrue(picks)
        self.assertFalse({anchor["id"], recent["id"], duplicate["id"], self.tracks[2]["id"]} &
                         {t["id"] for t in picks})

    def test_empty_queue_never_falls_back_to_repeats(self):
        self.assertEqual([], listening.rank(self.path, excluded=[t["id"] for t in self.tracks], for_queue=True))

    def test_duration_signals_and_decay(self):
        full, skipped = self.tracks[:2]
        with patch.object(listening.time, "time", return_value=2_000_000_000):
            listening.record(self.path, "full", full, "finish", 45_000, 46_000)
            listening.record(self.path, "skip", skipped, "skip", 3000, 46_000)
            tracks, events, votes = listening.snapshot(self.path)
        present = listening.signals(tracks, events, votes, 2_000_000_000)[0]
        later = listening.signals(tracks, events, votes, 2_000_000_000 + 21 * listening.DAY)[0]
        self.assertAlmostEqual(3.2, present[listening.fingerprint(full)])
        self.assertAlmostEqual(-3.8, present[listening.fingerprint(skipped)])
        self.assertAlmostEqual(1.6, later[listening.fingerprint(full)])

    def test_retried_event_is_idempotent_and_clear_preserves_catalog(self):
        track = self.tracks[0]
        for _ in range(2):
            listening.record(self.path, "same-event", track, "finish", 46_000, 46_000)
        with sqlite3.connect(self.path) as db:
            self.assertEqual(1, db.execute("SELECT count(*) FROM events").fetchone()[0])
        listening.clear(self.path)
        self.assertEqual([], listening.library(self.path)["recent"])
        self.assertEqual(6, len(listening.rank(self.path)))

    def test_remote_radio_adds_candidates_to_a_playable_queue(self):
        remote = dict(self.tracks[0], id="yt:anchor", title="Anchor", provider="youtube")
        related = dict(self.tracks[1], id="yt:related", title="Related", provider="youtube")
        listening.put(self.path, [remote])
        listening.cache_radio(self.path, remote, [related])
        self.assertTrue(listening.radio_is_fresh(self.path, remote))
        self.assertEqual([related], listening.rank(self.path, remote, for_queue=True))

    def test_bridge_contract(self):
        result = json.loads(ferrous.call(self.path, "rank", '{"limit":2,"queue":true}'))
        self.assertEqual(2, len(result))
        self.assertTrue(all(isinstance(t["duration"], int) for t in result))


class CatalogTests(unittest.TestCase):
    def test_match_prefers_recording_over_cover(self):
        track = {"title": "Zara Sa", "artist": "KK", "duration": 302_000}
        good = dict(track, ref="match")
        cover = dict(track, title="Zara Sa (Cover)", ref="cover")
        wrong = dict(track, artist="Another Artist", ref="wrong")
        self.assertEqual(good, catalog.match(track, [wrong, cover, good]))
        with self.assertRaises(ValueError):
            catalog.match(track, [wrong, cover])

    def test_watch_radio_formats_duration_and_prefers_large_art(self):
        track = catalog.youtube_track({"videoId": "dQw4w9WgXcQ", "title": "Starter",
                                       "length": "3:42", "artists": [{"name": "Artist"}],
                                       "thumbnail": [{"width": 60, "url": "small"}, {"width": 300, "url": "big"}]})
        self.assertEqual(222_000, track["duration"])
        self.assertEqual("big", track["art"])


if __name__ == "__main__":
    unittest.main()
