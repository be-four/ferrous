"""Wave Streamer. No direct media credentials leave the Python runtime."""
import hashlib
import json
import re
import time
from urllib.parse import parse_qs, urlsplit
from yt_dlp.networking.common import _REQUEST_HANDLERS
from yt_dlp.networking import _helper
from playback import Audio
from ytmstream import YTMusic, ResolveError

# Match the original Wave runtime while preserving certificate verification.
_REQUEST_HANDLERS.pop("Requests", None)
_helper.certifi = None
_client = YTMusic()

def prepare(video):
    if not re.fullmatch(r'[A-Za-z0-9_-]{11}', video):
        raise ValueError("Invalid recording ID")
    track = Audio(video)
    query = parse_qs(urlsplit(track.stream_url).query)
    def number(key):
        value = query.get(key, [''])[0]
        return int(value) if value.isdecimal() and len(value)<19 else 0
    length = track.length or number('clen')
    expiry = number('expire')
    ttl = min(3600, int(expiry-time.time()-60)) if expiry else 900
    if ttl <= 0:
        raise ResolveError('Expired stream for '+video)
    local = _client.proxy_url(track)
    # Never splice content across different encodings or unversioned responses.
    stamp = number('lmt')
    revision = str(stamp) if stamp and length and track.format_id else local
    key = hashlib.sha256(f'{video}/{track.format_id}/{track.codec}/{length}/{revision}'.encode()).hexdigest()
    return json.dumps(dict(uri=local, key=key, length=length, ttl=ttl))

def resolve(video):
    return json.loads(prepare(video))['uri']
