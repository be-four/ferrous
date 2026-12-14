import json, threading, traceback
from ytmstream.client import YTMusic
from ytmstream import innertube, transport

def nodes(x):
    if isinstance(x,dict):
        yield x
        for v in x.values():
            yield from nodes(v)
    elif isinstance(x,list):
        for v in x:
            yield from nodes(v)

def label(x):
    return x.get('simpleText') or ''.join(r.get('text','') for r in x.get('runs',[]))

def radio(seed):
    body=dict(context=innertube.web_music_context(),videoId=seed,playlistId='RDAMVM'+seed,isAudioOnly=True)
    res=transport.post_json(innertube.MUSIC_API_BASE+'/next?key='+innertube.WEB_API_KEY,body)
    if res.status!=200:
        raise RuntimeError(f'next HTTP {res.status} {res.text()}')
    data=res.json()
    seen={seed}
    tracks=[]
    for n in nodes(data):
        p=n.get('playlistPanelVideoRenderer',{})
        v=p.get('videoId')
        if v and v not in seen:
            seen.add(v)
            art=(p.get('thumbnail',{}).get('thumbnails') or [{}])[-1].get('url','')
            tracks.append(dict(video_id=v,title=label(p.get('title',{})),artist=label(p.get('shortBylineText',{})),art=art))
    if not tracks:
        raise RuntimeError(f"No playable queue for {seed}. "+str(data.get('error') or data.get('playabilityStatus') or list(data)))
    return tracks

from wave_adapter import resolve as proxy

def call(op,q):
    try:
        if op in ('proxy','resolve'):
            return proxy(q)
        c=YTMusic()
        if op=='radio':
            return json.dumps(radio(q))
        return json.dumps(list({s['video_id']:s for s in c.search(q,50)}.values()))
    except Exception:
        raise RuntimeError(traceback.format_exc()) from None
