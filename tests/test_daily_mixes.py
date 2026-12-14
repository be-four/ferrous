import tempfile
import unittest

import listening


def songs():
    return [
        dict(id="yt:" + str(n), provider="youtube", title=f"Song {n}", artist=f"Artist {n % 9}",
             tags=["Indie" if n % 2 else "After hours"], duration=180000, art="")
        for n in range(70)
    ]


class DailyMixTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.db = self.temp.name + "/listening.db"
        self.tracks = songs()
        listening.initialize(self.db, self.tracks)

    def test_collections_rotate_by_day_and_stay_cached(self):
        first = listening.daily_mixes(self.db, "2026-12-12")
        self.assertEqual(4, len(first))
        ids = [t["id"] for m in first for t in m["tracks"]]
        self.assertEqual(len(set(ids)), len(ids))
        self.assertTrue(all(len(m["tracks"]) == 14 for m in first))
        self.assertEqual(first, listening.daily_mixes(self.db, "2026-12-12"))
        self.assertNotEqual(first, listening.daily_mixes(self.db, "2026-12-13"))

    def test_favourite_artist_influences_mix_and_respects_hide(self):
        liked = self.tracks[4]
        listening.feedback(self.db, liked, 1)
        mixes = listening.daily_mixes(self.db, "2026-12-12")
        self.assertEqual("Around Artist 4", mixes[0]["subtitle"])
        self.assertEqual("Artist 4", mixes[0]["tracks"][0]["artist"])
        hidden = mixes[0]["tracks"][0]
        listening.feedback(self.db, hidden, -1)
        updated = listening.daily_mixes(self.db, "2026-12-12")
        self.assertNotIn(hidden["id"], {t["id"] for m in updated for t in m["tracks"]})
        self.assertFalse(any(m["subtitle"].startswith("Around") for m in
                             listening.daily_mixes(self.db, "2026-12-12", personalized=False)))
        listening.clear(self.db)
        self.assertFalse(any(m["subtitle"].startswith("Around") for m in
                             listening.daily_mixes(self.db, "2026-12-12")))
