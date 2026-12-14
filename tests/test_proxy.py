import json
import threading
import unittest
from http.client import HTTPConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit
from unittest.mock import patch

from ytmstream import YTMusic, innertube, transport

VID = 'Zkqhiil2kSo'
MEDIA = 'https://rr1.googlevideo.com/videoplayback?test=1'


class BoundOrigin(BaseHTTPRequestHandler):
    def log_message(self,*args):
        pass

    def do_POST(self):
        self.server.resolver = self.client_address
        self.server.ua = self.headers['User-Agent']
        self.server.body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        self.send_response(200)
        self.end_headers()
        self.wfile.write(json.dumps({'playabilityStatus':{'status':'OK'},
            'streamingData':{'adaptiveFormats':[{'itag':251,'mimeType':'audio/webm','url':MEDIA}]}}).encode())

    def do_GET(self):
        self.server.last = self.client_address
        if (self.server.deny or self.client_address[0]!=self.server.resolver[0]
                or self.headers.get('User-Agent') != self.server.ua):
            self.send_response(403)
            self.end_headers()
            self.wfile.write(b'context rejected')
            return
        partial = self.headers.get('Range') == 'bytes=2-4'
        self.send_response(206 if partial else 200)
        if partial:
            self.send_header('Content-Range','bytes 2-4/6')
        self.send_header('Content-Length','3' if partial else '6')
        self.end_headers()
        self.wfile.write(b'cde' if partial else b'abcdef')


class RelayTest(unittest.TestCase):
    def setUp(self):
        s = self.s = ThreadingHTTPServer(('127.0.0.1',0),BoundOrigin)
        s.deny=False
        threading.Thread(target=s.serve_forever,args=(.02,),daemon=True).start()
        self.addCleanup(s.server_close)
        self.addCleanup(s.shutdown)
        self.base='http://127.0.0.1:'+str(s.server_port)
        self.enterContext(patch.object(innertube,'PLAYER_ENDPOINT',self.base+'/player'))
        real_get=transport.get
        def route(url,**kwargs):
            self.assertTrue(url.startswith(MEDIA))
            return real_get(self.base+'/cdn',**kwargs)
        self.enterContext(patch.object(transport,'get',side_effect=route))
        self.client=self.enterContext(YTMusic())

    def fetch(self,url,ip='127.0.0.2',ua='ExoPlayer',span=None):
        u=urlsplit(url)
        conn=HTTPConnection(u.hostname,u.port,source_address=(ip,0),timeout=4)
        headers={'User-Agent':ua}
        if span:
            headers['Range']=span
        try:
            conn.request('GET',u.path,headers=headers)
            r=conn.getresponse()
            return r.status,r.getheader('Content-Range'),r.read()
        finally:
            conn.close()

    def test_cross_ip_and_seek(self):
        track=self.client.resolve(VID)
        self.assertEqual(self.fetch(self.base+'/cdn',ua=self.s.ua)[0],403)
        self.assertEqual(self.fetch(self.base+'/cdn',ip='127.0.0.1')[0],403)
        url=self.client.proxy_url(track)
        self.assertNotIn('googlevideo',url)
        self.assertEqual(self.fetch(url),(200,None,b'abcdef'))
        self.assertNotEqual(self.s.resolver[1],self.s.last[1])
        self.assertEqual(self.s.resolver[0],self.s.last[0])
        self.assertEqual(self.fetch(url,span='bytes=2-4'),(206,'bytes 2-4/6',b'cde'))
        self.assertEqual(self.fetch(url+'bad')[0],404)
        self.assertEqual(self.fetch(url,span='bytes=1-2,4-5')[0],416)

    def test_preserves_denial(self):
        self.s.deny=True
        status,_,body=self.fetch(self.client.proxy_url(self.client.resolve(VID)))
        self.assertEqual(status,403)
        self.assertIn(b'context rejected',body)
        self.assertIn(VID.encode(),body)

    def test_scoped_tokens(self):
        self.client.token_provider=lambda client,scope,vid: client+'_'+scope
        track=self.client.resolve(VID)
        self.assertEqual(self.s.body['serviceIntegrityDimensions']['poToken'],'ANDROID_player')
        self.assertTrue(track.stream_url.endswith('&pot=ANDROID_gvs'))
