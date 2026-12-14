"""Remote provider adapters. Failures are surfaced to the UI."""
import re
from difflib import SequenceMatcher
from functools import lru_cache
from time import time
from threading import RLock
from html import unescape
from urllib.parse import urlparse

from listening import normalized, title_key

VIDEO = re.compile(r"^[a-zA-Z0-9_-]{11}$")
SPOTIFY = re.compile(r"^/(?:intl-[a-zA-Z-]+/)?(track|album|artist|playlist)/([A-Za-z0-9]{22})/?$")


_client_lock = RLock()
_spotify = None
ytmusic = None


def _spotify_client():
    global _spotify
    with _client_lock:
        if _spotify is None:
            from spotify_scraper import SpotifyClient
            _spotify = SpotifyClient(timeout=4.0)
        return _spotify


def _music_client():
    global ytmusic
    with _client_lock:
        if ytmusic is None:
            from requests import Session
            from requests.adapters import HTTPAdapter
            from urllib3.util.retry import Retry
            from ytmusicapi import YTMusic

            class TimedSession(Session):
                def request(self, *args, **kwargs):
                    kwargs.setdefault("timeout", (6, 8))
                    return super().request(*args, **kwargs)

            session = TimedSession()
            retry = Retry(total=1, connect=1, read=1, allowed_methods={"GET", "POST"})
            session.mount("https://", HTTPAdapter(max_retries=retry))
            try:
                ytmusic = YTMusic(requests_session=session)
            except Exception:
                session.close()
                raise
        return ytmusic


def music_request(action):
    return action(_music_client())


TASTES = {
    "Hindi film": "Hindi film Bollywood popular original songs",
    "Indie": "indie alternative music",
    "Pop": "pop hits",
    "Hip-hop": "hip hop rap hits",
    "Rock": "classic and alternative rock",
    "Acoustic": "acoustic songwriter music",
    "Electronic": "electronic dance music",
    "R&B": "soul rhythm and blues",
    "Classical": "classical music piano orchestral",
    "Punjabi": "Punjabi popular songs",
    "Tamil": "Tamil film popular songs",
    "Marathi": "Marathi popular songs",
}


def youtube_search(query, limit=20):
    rows = music_request(lambda api: api.search(query, filter="songs", limit=limit))
    return [mapped for row in rows[:limit] if (mapped := youtube_track(row))]


def paired_search(query, limit=20):
    """Keep Spotify artwork and attach a verified playback ID while Search is open."""
    from concurrent.futures import ThreadPoolExecutor
    with ThreadPoolExecutor(max_workers=2) as pool:
        spotify = pool.submit(spotify_search, query, limit)
        youtube = pool.submit(youtube_search, query, limit)
        try:
            songs = youtube.result()
        except Exception:
            songs = []
        try:
            metadata = spotify.result()
        except Exception:
            if not songs:
                raise
            metadata = []
    merged, used = [], set()
    for track in metadata:
        candidate = best_match(track, songs)
        if candidate:
            merged.append(dict(track, youtube_id=candidate["ref"]))
            used.add(candidate["ref"])
    merged.extend(t for t in songs if t["ref"] not in used)
    merged.extend(t for t in metadata if not any(x["id"] == t["id"] for x in merged))
    return merged[:limit]


def spotify_search(query, limit):
    client = _spotify_client()
    result = client.search(query, types=("track",), limit=limit)
    return [spot_track(t) for t in result.tracks[:limit]]


def search(query, limit=20):
    try:
        rows = spotify_search(query, limit)
        if rows:
            return rows
    except Exception:
        pass
    return youtube_search(query, limit)


def artist_choices(query, limit=10):
    try:
        client = _spotify_client()
        result = client.search(query, types=("artist",), limit=limit)
        if result.artists:
            return [{"name": a.name, "art": cover(a)} for a in result.artists[:limit]]
    except Exception:
        pass
    rows = music_request(lambda api: api.search(query, filter="artists", limit=limit))
    return [{"name": row["artist"], "art": largest_thumbnail(row.get("thumbnails"))}
            for row in rows[:limit] if row.get("artist")]


def home(country="ZZ", taste=(), artists=()):
    from concurrent.futures import ThreadPoolExecutor

    regional = ("Hindi film favourites", "Hindi film Bollywood popular songs", "Hindi film") if country == "IN" else (
        "Soundtrack favourites", "film soundtrack popular songs", "Soundtrack")
    shelves = [regional, ("Indie & acoustic", "indie acoustic songs", "Indie"),
               ("After hours", "late night mellow songs", "Mellow"), ("High energy", "upbeat pop songs", "Pop")]
    shelves += [(kind, TASTES[kind], kind) for kind in taste[:3] if kind in TASTES]
    shelves += [("Artist picks", name, "") for name in artists[:2] if name]
    shelves = list(dict.fromkeys(shelves))

    def current_home():
        rows = music_request(lambda api: api.get_home(limit=5))
        return [item for shelf in rows for item in shelf.get("contents", [])
                if item.get("artists") and item.get("videoId")]

    def themed(label, query, kind):
        rows = search(query, 18)
        return [dict(track, tags=list(dict.fromkeys(filter(None, [*track.get("tags", []), label, kind]))))
                for track in rows]

    tracks = {}
    with ThreadPoolExecutor(max_workers=5) as pool:
        trending = pool.submit(current_home)
        jobs = [pool.submit(themed, label, query, kind) for label, query, kind in shelves]
        errors = []
        try:
            trending_rows = trending.result()
        except Exception as error:
            errors.append(error)
            trending_rows = []
        # Prefer Spotify metadata before filling the feed with YouTube Music results.
        for job in jobs:
            try:
                for track in job.result():
                    existing = tracks.setdefault(track["id"], track)
                    existing["tags"] = list(dict.fromkeys([*existing.get("tags", []), *track["tags"]]))
            except Exception as error:
                errors.append(error)
    known = {(title_key(t), normalized(t["artist"].split(",")[0])) for t in tracks.values()}
    for row in trending_rows:
        track = youtube_track(row)
        if track and (title_key(track), normalized(track["artist"].split(",")[0])) not in known:
            tracks.setdefault(track["id"], track)
    if not tracks and errors:
        raise errors[0]
    return list(tracks.values())[:155]



def artist_profile(name):
    spotify = {}
    try:
        client = _spotify_client()
        rows = client.search(name, types=("artist",), limit=8).artists
        exact = next((a for a in rows if normalized(a.name) == normalized(name)), None)
        if exact:
            person = client.get_artist(exact.id)
            spotify = {
                "name": person.name, "art": cover(person) or cover(exact),
                "description": unescape(re.sub(r"<[^>]*>", "", person.biography or "")),
                "monthly": f"{person.monthly_listeners:,}" if person.monthly_listeners else "",
                "tracks": [spot_track(t) for t in person.top_tracks[:15]],
                "releases": [{"name": a.name, "art": cover(a), "url": "https://open.spotify.com/album/" + a.id}
                             for a in (person.albums + person.singles)[:10] if a.id],
            }
            if spotify["art"] and spotify["description"] and spotify["tracks"]:
                return spotify
    except Exception:
        pass
    try:
        backup = youtube_artist_profile(name)
    except Exception:
        if spotify:
            return spotify
        raise
    return dict(backup, **{key: value for key, value in spotify.items() if value})


def youtube_artist_profile(name):
    def fetch(api):
        rows = api.search(name, filter="artists", limit=12)
        match = next((r for r in rows if normalized(r.get("artist", "")) == normalized(name)
                      and r.get("browseId")), None)
        return api.get_artist(match["browseId"]) if match else {}

    result = music_request(fetch)
    cover = largest_thumbnail(result.get("thumbnails"))
    tracks = []
    for row in (result.get("songs") or {}).get("results", [])[:12]:
        album = row.get("album")
        artists = row.get("artists") or [{"name": result.get("name") or name}]
        track = youtube_track(dict(row, artists=artists,
                                   album={"name": album} if isinstance(album, str) else album))
        if track:
            tracks.append(track)
    return {
        "name": result.get("name") or name, "art": cover,
        "description": result.get("description") or "",
        "monthly": result.get("monthlyListeners") or "",
        "tracks": tracks
    }


def lyrics(video):
    if not VIDEO.fullmatch(video):
        return {}
    def fetch(api):
        browse = api.get_watch_playlist(videoId=video, limit=1).get("lyrics")
        if not browse:
            return None
        try:
            result = api.get_lyrics(browse, timestamps=True)
            if result and result.get("lyrics"):
                return result
        except Exception:
            # The timestamped response uses the provider's mobile client.
            pass
        return api.get_lyrics(browse)

    result = music_request(fetch) or {}
    text = result.get("lyrics") or ""
    if result.get("hasTimestamps"):
        lines = []
        for line in text:
            if line.start_time < 0 or not line.text.strip():
                continue
            seconds, fraction = divmod(line.start_time, 1000)
            minutes, seconds = divmod(seconds, 60)
            lines.append(f"[{minutes:02}:{seconds:02}.{fraction:03}]" + " ".join(line.text.splitlines()))
        text = "\n".join(lines)
    return {"text": text, "source": result.get("source") or "YouTube Music"}


def largest_thumbnail(thumbs):
    covers = [t for t in (thumbs or []) if isinstance(t, dict) and t.get("url")]
    return max(covers, key=lambda t: t.get("width") or 0)["url"] if covers else ""

def related(video):
    if not VIDEO.fullmatch(video):
        return []
    payload = music_request(lambda api: api.get_watch_playlist(videoId=video, radio=True, limit=20))
    return [mapped for row in payload.get("tracks", [])[:25]
            if row.get("videoId") != video and (mapped := youtube_track(row))]


def duration_seconds(row):
    if row.get("duration_seconds"):
        return row["duration_seconds"]
    length = row.get("length") or row.get("duration")
    if not isinstance(length, str):
        return 0
    parts = length.split(":")
    if len(parts) > 3 or not all(p.isdigit() for p in parts):
        return 0
    return sum(int(part) * 60 ** index for index, part in enumerate(reversed(parts)))


def youtube_track(row):
    video = str(row.get("videoId") or "")
    if not VIDEO.fullmatch(video) or not row.get("title"):
        return None
    artists = [a["name"] for a in (row.get("artists") or []) if isinstance(a, dict) and a.get("name")]
    covers = [t for t in (row.get("thumbnails") or row.get("thumbnail") or []) if t.get("url")]
    return {
        "id": "yt:" + video, "provider": "youtube", "ref": video,
        "title": row["title"], "artist": ", ".join(artists) or "Unknown artist",
        "album": (row.get("album") or {}).get("name") or "",
        "art": max(covers, key=lambda t: t.get("width") or 0)["url"] if covers else "",
        "duration": duration_seconds(row) * 1000, "tags": [],
        "youtube_id": video, "album_id": (row.get("album") or {}).get("id") or "",
        "artist_ids": [a["id"] for a in row.get("artists") or [] if a.get("id")],
    }


def cover(entity):
    art = getattr(entity, "images", ()) or ()
    return max(art, key=lambda i: i.width or 0).url if art else ""


def spot_track(item, parent=None):
    album = getattr(item, "album", None) or parent
    released = getattr(item, "release_date", None) or getattr(parent, "release_date", None)
    return {
        "id": "sp:" + item.id, "provider": "spotify", "ref": item.id, "title": item.name,
        "artist": ", ".join(a.name for a in item.artists) or "Unknown artist",
        "album": getattr(album, "name", ""), "art": cover(album) or cover(item) or cover(parent),
        "duration": item.duration_ms or 0, "isrc": getattr(item, "isrc", "") or "", "tags": [],
        "album_id": getattr(album, "id", ""), "release_year": released.year if released else 0,
        "artist_ids": [a.id for a in item.artists if a.id], "explicit": item.explicit,
    }


def spotify_link(location):
    url = urlparse(location)
    match = SPOTIFY.fullmatch(url.path)
    if url.scheme != "https" or url.hostname != "open.spotify.com" or not match:
        raise ValueError("Paste a public Spotify track, album, artist or playlist link.")
    kind, spotify_id = match.groups()
    client = _spotify_client()
    if kind == "track":
        title = client.get_track(spotify_id)
        return {"title": title.name, "art": cover(title.album), "tracks": [spot_track(title)]}
    if kind == "album":
        album = client.get_album(spotify_id)
        return {"title": album.name, "art": cover(album), "tracks": [
            spot_track(t, album) for t in album.tracks
        ]}
    if kind == "artist":
        artist = client.get_artist(spotify_id)
        tracks = [spot_track(t) for t in artist.top_tracks[:20]]
        if not tracks:
            tracks = search(artist.name, 18)
        return {"title": artist.name, "art": cover(artist), "tracks": tracks}
    playlist = client.get_playlist(spotify_id, max_tracks=50)
    return {"title": playlist.name, "art": cover(playlist), "tracks": [
        spot_track(t.track) for t in playlist.tracks if t.track and hasattr(t.track, "artists")
    ]}


def album_for(track):
    browse_id = track.get("album_id", "")
    if track["provider"] == "spotify":
        if not re.fullmatch(r"[A-Za-z0-9]{22}", browse_id):
            raise ValueError("No Spotify release ID.")
        return spotify_link("https://open.spotify.com/album/" + browse_id)
    if track["provider"] != "youtube" or not re.fullmatch(r"MPRE[A-Za-z0-9_-]{4,100}", browse_id):
        raise ValueError("No YouTube Music release ID.")
    album = music_request(lambda api: api.get_album(browse_id))
    art = largest_thumbnail(album.get("thumbnails"))
    tracks = []
    for row in album.get("tracks", ()):
        item = youtube_track(dict(row, album={"id": browse_id, "name": album["title"]},
                                 artists=row.get("artists") or album.get("artists") or []))
        if item:
            tracks.append(dict(item, art=item["art"] or art))
    return {"title": album["title"], "art": art, "tracks": tracks}


class NoRecordingMatch(ValueError):
    pass


def song_title(track):
    title = re.sub(r"\s*[([]\s*(?:from|original motion picture soundtrack)\b[^)\]]*[)\]]", "",
                   track["title"], flags=re.I)
    return title_key(dict(track, title=title))


def best_match(track, rows):
    title = song_title(track)
    artists = [normalized(a) for a in track["artist"].split(",") if a.strip()]
    if not artists or not title:
        return None
    edition = re.compile(r"\b(live|cover|remix|sped up|slowed|instrumental|karaoke|acoustic|male|female)\b")
    wanted_edition = set(edition.findall(title))
    choices = []
    for row in rows:
        other_title = song_title(row)
        if set(edition.findall(other_title)) != wanted_edition:
            continue
        credits = {normalized(a) for a in row["artist"].split(",")}
        similarity = SequenceMatcher(None, title, other_title).ratio()
        credit = max((1.0 if a in credits else .83 if len(a.split()) > 1 and
                      any(set(a.split()) <= set(b.split()) for b in credits) else 0.0) for a in artists)
        if similarity < .78 or credit == 0:
            continue
        duration, other_duration = track.get("duration", 0), row.get("duration", 0)
        duration_known = duration > 0 and other_duration > 0
        gap = abs(duration - other_duration)
        if duration_known and gap > max(14_000, duration * .075):
            continue
        if not duration_known and title != other_title:
            continue
        score = .69 * similarity + .23 * credit + .08 * (1 - min(1, gap / 28000) if duration_known else .5)
        if score >= .83:
            choices.append((score, row))
    return max(choices, key=lambda value: value[0])[1] if choices else None


def match(track, rows):
    result = best_match(track, rows)
    if result is None:
        raise NoRecordingMatch("No matching recording on YouTube Music. Try searching by song and singer.")
    return result


@lru_cache(maxsize=256)
def _matched_video(_, title, artist):
    rows = music_request(lambda api: api.search(f"{title} {artist}", filter="songs", limit=1))
    video = rows[0].get("videoId") if rows else None
    if not isinstance(video, str) or not VIDEO.fullmatch(video):
        # Do not memoize misses. A later request may return a playable match.
        raise NoRecordingMatch("No matching recording on YouTube Music. Try searching by song and singer.")
    return video


def video_id(track):
    known = track.get("youtube_id") or (track["ref"] if track["provider"] == "youtube" else "")
    if VIDEO.fullmatch(known):
        return known
    if track["provider"] == "spotify":
        return _matched_video(int(time() // 300), track["title"], track["artist"])
    raise NoRecordingMatch("No matching recording on YouTube Music. Try searching by song and singer.")
