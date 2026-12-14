import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import catalog
import ferrous
import listening
import wave_adapter as streaming

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
DEMO = json.loads((ASSETS / "starter.json").read_text())
ONLINE = json.loads((ASSETS / "catalog-fallback.json").read_text())


class OnlineHomeTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.db = str(Path(directory.name) / "ferrous.db")
        listening.initialize(self.db, DEMO)

    def bridge(self, method, **params):
        return json.loads(ferrous.call(self.db, method, json.dumps(params)))

    def test_live_home_keeps_real_tracks_and_caches_them(self):
        with patch.object(catalog, "home", return_value=ONLINE) as fetch:
            self.assertEqual(ONLINE, self.bridge("home", country="IN"))
            self.assertEqual(ONLINE, self.bridge("home", country="IN"))
            fetch.assert_called_once_with("IN", [], [])
        self.assertEqual(ONLINE, self.bridge("cached_home", country="IN"))
        ranked = self.bridge("rank", exclude_demo=True)
        self.assertEqual({track["id"] for track in ONLINE}, {track["id"] for track in ranked})

    def test_demo_paths_still_work_when_no_online_recommendations_exist(self):
        self.assertEqual([], self.bridge("rank", exclude_demo=True))
        self.assertTrue(listening.rank(self.db, anchor=DEMO[0], for_queue=True))

    def test_inner_only_maps_spotify_without_dlp(self):
        track = dict(ONLINE[0], provider="spotify", id="spotify:sample", ref="sample", youtube_id="")
        with patch.object(catalog, "video_id", return_value="s6oQTPs0rZI"), patch.object(streaming, "resolve") as dlp:
            self.assertEqual("s6oQTPs0rZI", self.bridge("match_recording", track=track)["track"]["youtube_id"])
            dlp.assert_not_called()

    def test_inner_no_match(self):
        with patch.object(catalog, "video_id", side_effect=catalog.NoRecordingMatch("unknown")):
            self.assertEqual({"error": "unknown"}, self.bridge("match_recording", track=ONLINE[0]))

    def test_rank_and_daily_mixes_never_call_streamer(self):
        listening.put(self.db, ONLINE)
        with patch.object(streaming, "resolve", side_effect=AssertionError("Streaming used by ranker")) as resolve:
            self.assertTrue(self.bridge("rank", exclude_demo=True))
            self.assertTrue(self.bridge("daily_mixes", day="2026-12-12"))
            resolve.assert_not_called()

    def test_home_shelves_skip_browse_ids_and_deduplicate_results(self):
        audio = {"videoId": "Hxe362w66GI", "title": "Jahaan Tum Ho", "artists": [{"name": "Shrey Singhal"}]}

        class Stub:
            def get_home(self, limit):
                return [{"title": "A shelf", "contents": [{"title": "Album", "browseId": "MPRE1"}, audio]}]

            def search(self, query, **kwargs):
                return [audio, audio]

        with patch.object(catalog, "music_request", side_effect=lambda action: action(Stub())), \
                patch.object(catalog, "search", side_effect=catalog.youtube_search):
            self.assertEqual(["Hxe362w66GI"], [row["ref"] for row in catalog.home("IN")])


if __name__ == "__main__":
    unittest.main()
