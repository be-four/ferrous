"""
Parsing of YouTube / YouTube Music URLs and raw video IDs.

Supported shapes:
    https://music.youtube.com/watch?v=VIDEOID
    https://music.youtube.com/watch?v=VIDEOID&list=...
    https://www.youtube.com/watch?v=VIDEOID
    https://youtu.be/VIDEOID
    https://www.youtube.com/shorts/VIDEOID
    https://m.youtube.com/watch?v=VIDEOID
    https://music.youtube.com/browse/MPREb_xxxxxxxxxxxx   (album/playlist browseId)
    https://music.youtube.com/playlist?list=PLxxxxxxxx
    a bare 11-character video ID
    a free-text search query (fallback)
"""

from __future__ import annotations

import re
from urllib.parse import urlsplit, parse_qs

_VIDEO_ID_RE = re.compile(r"^[0-9A-Za-z_-]{11}$")

_YOUTUBE_HOSTS = {
    "music.youtube.com",
    "www.youtube.com",
    "youtube.com",
    "m.youtube.com",
    "youtu.be",
    "www.youtu.be",
}


def is_video_id(s: str) -> bool:
    return bool(_VIDEO_ID_RE.match(s))


def looks_like_url(s: str) -> bool:
    return s.startswith("http://") or s.startswith("https://") or s.startswith("www.")


def extract_video_id(url_or_id: str) -> str | None:
    """
    Return an 11-char YouTube video ID extracted from any supported
    input shape, or None if it cannot be determined without a search.
    """
    s = url_or_id.strip()

    if is_video_id(s):
        return s

    if not looks_like_url(s):
        return None

    if s.startswith("www."):
        s = "https://" + s

    parts = urlsplit(s)
    host = parts.netloc.lower()
    if host not in _YOUTUBE_HOSTS:
        return None

    if host in ("youtu.be", "www.youtu.be"):
        candidate = parts.path.lstrip("/").split("/")[0]
        return candidate if is_video_id(candidate) else None

    qs = parse_qs(parts.query)
    if "v" in qs and qs["v"]:
        candidate = qs["v"][0]
        if is_video_id(candidate):
            return candidate

    path_segments = [p for p in parts.path.split("/") if p]
    if path_segments:
        if path_segments[0] in ("shorts", "embed", "live", "v") and len(path_segments) > 1:
            candidate = path_segments[1]
            if is_video_id(candidate):
                return candidate

    return None


def extract_playlist_or_browse_id(url: str) -> str | None:
    """Extract a `list=` playlist id or a `/browse/<id>` browse id, if present."""
    s = url.strip()
    if s.startswith("www."):
        s = "https://" + s
    if not looks_like_url(s):
        return None

    parts = urlsplit(s)
    host = parts.netloc.lower()
    if host not in _YOUTUBE_HOSTS:
        return None

    qs = parse_qs(parts.query)
    if "list" in qs and qs["list"]:
        return qs["list"][0]

    path_segments = [p for p in parts.path.split("/") if p]
    if len(path_segments) >= 2 and path_segments[0] == "browse":
        return path_segments[1]

    return None


def classify_input(url_or_id: str) -> tuple[str, str]:
    """
    Classify user input into ("video", id) | ("playlist", id) | ("query", text).
    """
    s = url_or_id.strip()

    vid = extract_video_id(s)
    if vid:
        return "video", vid

    if looks_like_url(s):
        pid = extract_playlist_or_browse_id(s)
        if pid:
            return "playlist", pid
        # A YouTube-hosted URL we couldn't parse a ptr from; nothing
        # sensible to search for, so surface it as an invalid video ref.
        return "video", ""

    return "query", s
