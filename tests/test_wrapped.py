import unittest
from unittest.mock import patch
import listening


class WrappedTest(unittest.TestCase):
    def test_date_bounds_and_visibility(self):
        def event(t, key="a", kind="complete", heard=30000):
            return dict(at=t, track_id=key, heard_ms=heard, kind=kind)
        tracks = {"a": {"artist": "KK, Pritam"}, "b": {"artist": "Other"}}
        events = [event(99), event(100), event(199), event(200), event(101, "b"),
                  event(102, "c"), event(103, kind="skip"), event(104, heard=1999)]
        with patch.object(listening, "snapshot", return_value=(tracks, events, [{"track_id": "b", "value": -1}])):
            self.assertEqual(listening.wrapped("", 100, 200),
                             dict(minutes=1, plays=2, artists=["KK"], top=[tracks["a"]]))
            self.assertEqual(listening.wrapped("", 201, 202)["plays"], 0)
        with self.assertRaises(ValueError):
            listening.wrapped("", 200, 200)
