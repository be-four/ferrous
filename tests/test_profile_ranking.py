import tempfile
import unittest

import listening


def track(id_, title, artist, **metadata):
    return dict(id=id_, provider="spotify", ref=id_, title=title, artist=artist, duration=180000, **metadata)


class ProfileRankingTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.db = directory.name + "/music.db"
        self.pop = track("pop", "Bright", "Singer", tags=["Pop"])
        self.indie = track("indie", "Cloud", "Lead, Guest", tags=["Indie"])
        listening.initialize(self.db, [self.pop, self.indie])

    def test_genre_and_collaborator_more_likely_with_profile(self):
        profile = {"genres": ["Indie"], "artists": ["Guest"]}
        self.assertEqual("indie", listening.rank(self.db, taste=profile)[0]["id"])
        self.assertEqual(listening.rank(self.db, personalized=False),
                         listening.rank(self.db, taste=profile, personalized=False))

    def test_cross_provider_alias_and_queue_cooldown_without_learning(self):
        video = dict(self.indie, id="yt:aliased", provider="youtube", ref="aaaaaaaaaaa")
        enriched = dict(self.indie, youtube_id="aaaaaaaaaaa")
        listening.record(self.db, "event", enriched, "finish", 165000, 180000)
        listening.put(self.db, [video])
        self.assertEqual(["pop"], [row["id"] for row in listening.rank(
            self.db, for_queue=True, personalized=False)])
        listening.feedback(self.db, enriched, -1)
        self.assertEqual(["pop"], [row["id"] for row in listening.rank(self.db)])

    def test_search_and_feedback_writes_keep_studio_metadata(self):
        listening.put(self.db, [dict(self.indie, release_year=2018, album_id="release",
                                     youtube_id="aaaaaaaaaaa", tags=["Indie", "After hours"])])
        listening.feedback(self.db, dict(self.indie, tags=[]), 1)
        saved = listening.snapshot(self.db)[0]["indie"]
        self.assertEqual(2018, saved["release_year"])
        self.assertEqual("aaaaaaaaaaa", saved["youtube_id"])
        self.assertEqual({"Indie", "After hours"}, set(saved["tags"]))
