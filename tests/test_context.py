import listening, unittest
class Context(unittest.TestCase):
    def test_recent_and_bounded(self):
        t=dict(artist="KK",tags=["hindi"],release_year=2008)
        e=dict(track_id='1',at=10000,kind="finish",duration_ms=100000,heard_ms=95000)
        def score(events):return listening.context_scores({'1':t},events,[t],10001)[0]
        self.assertGreater(score([e]),score([dict(e,at=1)]))
        self.assertLess(score([dict(e,kind='skip',heard_ms=2000)]),0)
        self.assertLessEqual(score([e]*500),1.5)
    def test_backup(self):
        import tempfile
        with tempfile.TemporaryDirectory() as root:
            a,b=root+'/a',root+'/b'
            for path in (a,b): listening.initialize(path,[])
            song=dict(title='Test',artist='Example',id='s1',provider='spotify',ref='s1',duration=10000)
            listening.record(a,'evt',song,'finish',9000,10000)
            listening.feedback(a,song,1)
            for i in range(2): listening.import_collection(b,listening.collection(a))
            self.assertEqual(listening.recap(b)['plays'],1)
            self.assertEqual(listening.library(b)['liked'][0]['id'],'s1')
