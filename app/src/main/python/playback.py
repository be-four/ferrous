"""Keep yt-dlp's selected format and session inside Python."""
import re
from threading import Lock
from types import SimpleNamespace
from ytmstream.proxy import Relay
from ytmstream.transport import HTTPResponse

_lock = Lock()
_relay = None

class Log:
    def __init__(self):
        self.messages = []
    def debug(self, msg):
        pass
    def warning(self, msg):
        self.messages.append(str(msg))
    error = warning

class Audio:
    def __init__(self, vid):
        from yt_dlp import YoutubeDL
        from yt_dlp.version import __version__
        self.video_id = vid
        log = Log()
        self.session = YoutubeDL({
            'format':'bestaudio[protocol=https]', 'noplaylist':True,
            'quiet':True, 'logger':log, 'cachedir':False, 'socket_timeout':12,
            'extractor_retries':1, 'retries':0, 'js_runtimes':{},
            'skip_download':True, 'noprogress':True,
        })
        try:
            info = self.session.extract_info('https://www.youtube.com/watch?v='+vid,download=False)
            if info.get('id') != vid or info.get('protocol') != 'https':
                raise ValueError('Expected a progressive HTTPS audio stream')
            self.stream_url = info['url']
            self.format_id = str(info.get('format_id') or '')
            self.codec = str(info.get('acodec') or '')
            self.length = int(info.get('filesize') or 0)
            self.headers = dict(info.get('http_headers') or {})
        except Exception as exc:
            self.session.close()
            detail = '\n'.join(dict.fromkeys([str(exc), *log.messages]))
            detail = re.sub(r'https?://\S+', '[URL hidden]', detail)
            raise RuntimeError(f'yt-dlp {__version__} • extraction • {vid}\n{detail}') from None

    def open_audio(self, span):
        from yt_dlp.networking import Request
        from yt_dlp.networking.exceptions import HTTPError
        headers = {k:v for k,v in self.headers.items() if k.lower() not in ('range','accept-encoding')}
        headers['Accept-Encoding']='identity'
        if span:
            headers['Range']=span
        try:
            response=self.session.urlopen(Request(self.stream_url,headers=headers))
        except HTTPError as exc:
            response=exc.response
        return HTTPResponse(response.status,response.headers,stream_body=response)

    def __del__(self):
        if hasattr(self, 'stream_url'):
            self.session.close()

def proxy(vid):
    global _relay
    if not re.fullmatch('[A-Za-z0-9_-]{11}',vid):
        raise ValueError('Invalid YouTube video ID')
    track=Audio(vid)
    with _lock:
        if _relay is None:
            _relay=Relay(12)
        return _relay.add(track)
