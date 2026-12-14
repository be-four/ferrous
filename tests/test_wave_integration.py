import io,json,unittest,tempfile,http.client,urllib.parse
from pathlib import Path
from unittest.mock import patch
import ferrous,listening,wave_adapter
from yt_dlp.networking import Response

class IntegrationTest(unittest.TestCase):
    @patch('yt_dlp.YoutubeDL')
    def test_ferrous_match_to_wave_full_audio_and_seek(self, constructor):
        track=dict(id='spotify:sample',ref='sample',title='Test',artist='Test',provider='spotify',duration=180000)
        vid='Zkqhiil2kSo'
        with tempfile.TemporaryDirectory() as folder, patch('catalog._matched_video', return_value=vid):
            db=folder+'/test.db'
            listening.initialize(db,[])
            result=json.loads(ferrous.call(db,'match_recording',json.dumps({'track':track})))['track']
            self.assertEqual(result['id'], track['id'])
            self.assertEqual(result['youtube_id'], vid)
        url='https://test.googlevideo.com/media'
        data=(Path(__file__).resolve().parents[1]/'app/src/main/assets/audio/ember.mp3').read_bytes()
        session=constructor.return_value
        session.extract_info.return_value=dict(id=vid,protocol='https',url=url,http_headers={'User-Agent':'test'})
        def origin(req):
            self.assertEqual(req.url,url)
            self.assertEqual(req.headers['User-Agent'],'test')
            partial=req.headers.get('Range')=='bytes=4096-8191'
            full_range=req.headers.get('Range')=='bytes=0-'
            body=data[4096:8192] if partial else data
            headers={'Content-Length':str(len(body)),'Content-Type':'audio/mpeg'}
            if partial: headers['Content-Range']=f'bytes 4096-8191/{len(data)}'
            if full_range: headers['Content-Range']=f'bytes 0-{len(data)-1}/{len(data)}'
            return Response(io.BytesIO(body),url,headers,status=206 if partial or full_range else 200)
        session.urlopen.side_effect=origin
        u=urllib.parse.urlsplit(wave_adapter.resolve(result['youtube_id']))
        self.assertEqual(u.hostname,'127.0.0.1')
        for headers,status,expected in [({},200,data),({"Range":"bytes=0-"},206,data),({'Range':'bytes=4096-8191'},206,data[4096:8192])]:
            conn=http.client.HTTPConnection(u.hostname,u.port,timeout=8)
            conn.request('GET',u.path,headers=headers)
            response=conn.getresponse()
            self.assertEqual(response.status,status)
            self.assertEqual(response.read(),expected)
            conn.close()
        constructor.assert_called_once()
        self.assertEqual(session.urlopen.call_count,3)

    @patch('yt_dlp.YoutubeDL')
    def test_refresh_and_format_keys(self, constructor):
        from ytmstream import ResolveError
        vid='Z3Q8oUjKNm4'
        def ticket(signature,fmt='251',expiry=3000000000):
            url=f'https://test.googlevideo.com/audio?expire={expiry}&lmt=4&clen=12000&s={signature}'
            constructor.return_value.extract_info.return_value=dict(id=vid,protocol='https',url=url,format_id=fmt)
            return json.loads(wave_adapter.prepare(vid))
        first=ticket('old')
        second=ticket('fresh')
        self.assertNotIn('googlevideo',str(first))
        self.assertEqual(first['length'],12000)
        self.assertEqual(first['key'],second['key'])
        self.assertNotEqual(first['uri'],second['uri'])
        self.assertNotEqual(first['key'],ticket('other','140')['key'])
        with self.assertRaises(ResolveError): ticket('expired',expiry=10)

    def test_invalid_id_rejected(self):
        with self.assertRaises(ValueError): wave_adapter.prepare('https://example.org/')

    @patch('yt_dlp.YoutubeDL')
    def test_refusal_is_reported(self, constructor):
        from yt_dlp.networking.exceptions import HTTPError
        vid='QWomgoULLr4'
        url='https://test.googlevideo.com/audio?signature=hidden'
        session=constructor.return_value
        session.extract_info.return_value=dict(id=vid,protocol='https',url=url)
        session.urlopen.side_effect=HTTPError(Response(io.BytesIO(b'Forbidden'),url,{},status=403))
        uri=urllib.parse.urlsplit(wave_adapter.resolve(vid))
        conn=http.client.HTTPConnection(uri.hostname,uri.port,timeout=4)
        conn.request("GET",uri.path)
        r=conn.getresponse()
        body=r.read()
        conn.close()
        self.assertEqual(r.status,403)
        self.assertIn(vid.encode(),body)
        self.assertNotIn(b'hidden',body)
        session.urlopen.assert_called_once()
