import unittest,json
from unittest.mock import patch
import bridge
from ytmstream.transport import HTTPResponse

class AppTests(unittest.TestCase):
    @patch('bridge.transport.post_json')
    def test_radio(self,post):
        def song(i):
            return {'playlistPanelVideoRenderer':{'videoId':i,'title':{'runs':[{'text':'song '+i}]}}}
        post.return_value=HTTPResponse(200,{},json.dumps([song(i) for i in 'abbcd']).encode())
        self.assertEqual([t['video_id'] for t in json.loads(bridge.call('radio','a'))],list('bcd'))
    @patch('bridge.transport.post_json')
    def test_error(self,post):
        post.return_value=HTTPResponse(403,{},b'access denied')
        with self.assertRaisesRegex(RuntimeError,'HTTP 403 access denied'):
            bridge.call('radio','a')
    @patch('yt_dlp.YoutubeDL')
    def test_session(self, cls):
        import io,http.client,urllib.parse
        from yt_dlp.networking import Response
        session=cls.return_value
        vid='Zkqhiil2kSo'
        url='https://test.googlevideo.com/videoplayback'
        session.extract_info.return_value={'id':vid,'url':url,'protocol':'https','http_headers':{'User-Agent':'selected'}}
        session.urlopen.return_value=Response(io.BytesIO(b'abc'),url,{'Content-Length':'3','Content-Range':'bytes 0-2/6'},status=206)
        local=urllib.parse.urlsplit(bridge.call('proxy',vid))
        self.assertEqual(local.hostname,'127.0.0.1')
        conn=http.client.HTTPConnection(local.hostname,local.port,timeout=3)
        conn.request('GET',local.path,headers={'Range':'bytes=0-2'})
        r=conn.getresponse()
        self.assertEqual((r.status,r.read()),(206,b'abc'))
        req=session.urlopen.call_args.args[0]
        self.assertEqual(req.url,url)
        self.assertEqual(req.headers['User-Agent'],'selected')
        self.assertEqual(req.headers['Range'],'bytes=0-2')
        cls.assert_called_once()
        conn.close()

    @patch('yt_dlp.YoutubeDL')
    def test_signin(self,cls):
        cls.return_value.extract_info.side_effect=RuntimeError('Sign in required')
        with self.assertRaisesRegex(RuntimeError,'Sign in required'):
            bridge.call('resolve','Zkqhiil2kSo')
