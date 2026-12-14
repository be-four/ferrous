"""Main public entry point: the YTMusic client."""

from __future__ import annotations

import time
import threading
from urllib.parse import quote, urlsplit
from .transport import media_headers

from . import innertube
from .cipher import apply_cipher_to_format, find_player_js_url, _fetch_player_js
from .exceptions import NetworkError, NoStreamableFormatError, ResolveError
from .models import StreamFormat, Track
from .transport import get, post_json
from .urlparse_yt import classify_input


class YTMusic:
    """
    High-level client for resolving YouTube Music URLs/queries into
    direct, streamable audio URLs and reading the audio bytes.

    Parameters
    ----------
    prefer_client:
        "ANDROID" (default) or "IOS". Both reliably return plain `url`
        fields (no signature cipher) for public, non-age-restricted
        videos, which is what keeps resolve() fast -- no extra request
        to fetch/parse player JS in the common case.
    timeout:
        Per-request network timeout in seconds.
    """

    def __init__(self, prefer_client: str = "ANDROID", timeout: float = 8.0, *, token_provider=None):
        if prefer_client not in ("ANDROID", "IOS"):
            raise ValueError("prefer_client must be 'ANDROID' or 'IOS'")
        self.prefer_client = prefer_client
        self.timeout = timeout
        self.token_provider = token_provider
        self._proxy = None
        self._lock = threading.Lock()
        self._solver_cache: dict[str, object] = {}
        self._player_js_cache: str | None = None

    # ------------------------------------------------------------------
    # Resolution
    # ------------------------------------------------------------------

    def resolve(self, url_or_query: str) -> Track:
        """
        Resolve a YouTube Music URL, a bare video ID, or a free-text
        search query into a Track with ready-to-play stream URL(s).
        """
        kind, value = classify_input(url_or_query)

        if kind == "query":
            video_id = self._search_first_video_id(value)
            if not video_id:
                raise ResolveError(f"no results found for query: {value!r}")
        elif kind == "video":
            if not value:
                raise ResolveError(f"could not extract a video ID from: {url_or_query!r}")
            video_id = value
        else:  # playlist -- resolve isn't playlist-aware; point caller at get_playlist
            raise ResolveError(
                "input looks like a playlist/album URL; use get_playlist_video_ids() "
                "then resolve() each video ID"
            )

        return self._resolve_video_id(video_id)

    def _resolve_video_id(self, video_id: str) -> Track:
        active = self.prefer_client
        player_data = self._call_player(video_id, client=active)

        status = player_data.get("playabilityStatus", {}).get("status")
        if status not in ("OK", "LIVE_STREAM"):
            reason = player_data.get("playabilityStatus", {}).get("reason", status)
            # Retry once with the alternate client before giving up --
            # ANDROID and IOS occasionally diverge on age-gated/region
            # content.
            alt_client = "IOS" if self.prefer_client == "ANDROID" else "ANDROID"
            active = alt_client
            player_data = self._call_player(video_id, client=alt_client)
            status = player_data.get("playabilityStatus", {}).get("status")
            if status not in ("OK", "LIVE_STREAM"):
                raise ResolveError(f"video {video_id} is not playable: {reason} | {alt_client} {player_data.get('playabilityStatus')}")

        details = player_data.get("videoDetails", {})
        if details.get("videoId") and details["videoId"] != video_id:
            raise ResolveError(f"Unexpected recording returned for {video_id}")
        streaming_data = player_data.get("streamingData", {})

        formats_raw = streaming_data.get("adaptiveFormats", []) + streaming_data.get(
            "formats", []
        )
        if not formats_raw:
            raise NoStreamableFormatError(f"no formats returned for {video_id}")

        player_js = None  # fetched lazily only if a cipher is actually encountered
        errors = []
        resolved_formats: list[StreamFormat] = []
        gvs = self.token_provider(active, "gvs", video_id) if self.token_provider else None
        direct_audio = any(f.get("url") and f.get("mimeType","").startswith("audio/") for f in formats_raw)
        for fmt in formats_raw:
            # Avoid an extra watch page and script lookup for unused video formats.
            if direct_audio and not fmt.get("url") and not fmt.get("mimeType","").startswith("audio/"):
                continue
            try:
                if not any(fmt.get(k) for k in ("url","signatureCipher","cipher")):
                    errors.append(f"itag {fmt.get('itag')}: no url or cipher")
                    continue
                if "url" not in fmt and player_js is None:
                    player_js = self._get_player_js()
                url = apply_cipher_to_format(fmt, player_js, self._solver_cache)
            except Exception as exc:
                errors.append(repr(exc))
                continue
            if url:
                if gvs and (urlsplit(url).hostname or "").endswith(".googlevideo.com"):
                    url += ("&" if "?" in url else "?") + "pot=" + quote(gvs, safe="-_")
                resolved_formats.append(StreamFormat.from_player_format(fmt, url))

        if not resolved_formats:
            raise NoStreamableFormatError(
                f"could not produce any playable URL for {video_id} "
                f"format failures: {errors}"
            )

        track = Track(
            video_id=video_id,
            title=details.get("title", ""),
            artist=details.get("author", ""),
            duration_seconds=int(details.get("lengthSeconds", 0) or 0),
            thumbnail_url=self._best_thumbnail(details),
            formats=resolved_formats,
            is_live=bool(details.get("isLiveContent", False)),
        )
        return track

    def _best_thumbnail(self, details: dict) -> str:
        thumbs = details.get("thumbnail", {}).get("thumbnails", [])
        if not thumbs:
            return ""
        return max(thumbs, key=lambda t: t.get("width", 0)).get("url", "")

    def _call_player(self, video_id: str, client: str) -> dict:
        body = innertube.player_request_body(video_id, client=client)
        token = self.token_provider(client, "player", video_id) if self.token_provider else None
        if token:
            body["serviceIntegrityDimensions"] = {"poToken": token}
        url = innertube.PLAYER_ENDPOINT
        try:
            resp = post_json(url, body, timeout=self.timeout)
        except NetworkError:
            raise
        if resp.status != 200:
            raise NetworkError(f"player endpoint returned HTTP {resp.status} {resp.text()}")
        return resp.json()

    def _get_player_js(self) -> str | None:
        if self._player_js_cache is not None:
            return self._player_js_cache
        try:
            resp = get("https://www.youtube.com/watch?v=jNQXAC9IVRw", timeout=self.timeout)
            js_url = find_player_js_url(resp.text())
            if not js_url:
                return None
            self._player_js_cache = _fetch_player_js(js_url)
            return self._player_js_cache
        except Exception:
            return None

    # ------------------------------------------------------------------
    # Search
    # ------------------------------------------------------------------

    def search(self, query: str, limit: int = 10) -> list[dict]:
        """
        Search YouTube Music and return a list of lightweight result
        dicts: {"video_id", "title", "artist", "duration_text"}.
        """
        body = innertube.search_request_body(query)
        url = f"{innertube.SEARCH_ENDPOINT}?key={innertube.WEB_API_KEY}"
        resp = post_json(url, body, timeout=self.timeout)
        if resp.status != 200:
            raise NetworkError(f"search endpoint returned HTTP {resp.status} {resp.text()}")
        data = resp.json()
        if data.get("error"):
            raise NetworkError(str(data["error"]))
        return list(self._parse_search_results(data))[:limit]

    def _search_first_video_id(self, query: str) -> str | None:
        results = self.search(query, limit=1)
        return results[0]["video_id"] if results else None

    def _parse_search_results(self, data: dict):
        # YT Music search responses are deeply nested renderer trees;
        # walk them structurally rather than assuming one fixed path,
        # since the exact nesting differs slightly between response
        # variants (with/without shelves, categories, etc).
        def walk(node):
            if isinstance(node, dict):
                if "musicResponsiveListItemRenderer" in node:
                    item = node["musicResponsiveListItemRenderer"]
                    parsed = self._parse_list_item(item)
                    if parsed:
                        yield parsed
                for v in node.values():
                    yield from walk(v)
            elif isinstance(node, list):
                for v in node:
                    yield from walk(v)

        yield from walk(data)

    def _parse_list_item(self, item: dict) -> dict | None:
        video_id = None
        overlay = item.get("overlay", {})
        try:
            video_id = overlay["musicItemThumbnailOverlayRenderer"]["content"][
                "musicPlayButtonRenderer"
            ]["playNavigationEndpoint"]["watchEndpoint"]["videoId"]
        except (KeyError, TypeError):
            pass

        if not video_id:
            try:
                video_id = item["playlistItemData"]["videoId"]
            except (KeyError, TypeError):
                pass

        if not video_id:
            return None

        flex_columns = item.get("flexColumns", [])
        title = ""
        subtitle = ""
        if flex_columns:
            title = self._extract_runs_text(flex_columns[0])
        if len(flex_columns) > 1:
            subtitle = self._extract_runs_text(flex_columns[1])

        artist = ""
        if subtitle:
            # Subtitle is typically "Song • Artist • Album • Duration"
            parts = [p.strip() for p in subtitle.split("•")]
            artist = parts[1] if len(parts) > 1 and parts[0] in ("Song","Video") else parts[0]

        return {"video_id": video_id, "title": title, "artist": artist, "art": item.get("thumbnail",{}).get("musicThumbnailRenderer",{}).get("thumbnail",{}).get("thumbnails",[{}])[-1].get("url","")}

    @staticmethod
    def _extract_runs_text(flex_column: dict) -> str:
        try:
            runs = flex_column["musicResponsiveListItemFlexColumnRenderer"]["text"]["runs"]
            return "".join(r.get("text", "") for r in runs)
        except (KeyError, TypeError):
            return ""

    # ------------------------------------------------------------------
    # Streaming
    # ------------------------------------------------------------------

    def stream(self, track: Track, chunk_size: int = 65536, fmt: StreamFormat | None = None):
        """
        Generator yielding raw audio bytes for `track`, fetched directly
        from YouTube's CDN (googlevideo.com) with range-friendly chunked
        transfer -- no local file ever has to be fully buffered first.

        Usage:
            for chunk in ytm.stream(track):
                player.write(chunk)
        """
        fmt = fmt or track.best_audio_format
        if fmt is None:
            raise NoStreamableFormatError("track has no audio format to stream")

        resp = get(fmt.url, headers=media_headers(), timeout=self.timeout, stream=True)
        if resp.status not in (200, 206):
            resp.close()
            raise NetworkError(f"stream fetch returned HTTP {resp.status}")
        yield from resp.iter_bytes(chunk_size=chunk_size)

    def time_to_first_byte(self, track: Track, fmt: StreamFormat | None = None) -> float:
        """Utility: measure latency from call to first audio byte received."""
        fmt = fmt or track.best_audio_format
        if fmt is None:
            raise NoStreamableFormatError("track has no audio format to stream")
        t0 = time.perf_counter()
        resp = get(fmt.url, headers=media_headers(), timeout=self.timeout, stream=True)
        if resp.status not in (200, 206):
            resp.close()
            raise NetworkError(f"stream fetch returned HTTP {resp.status}")
        first_chunk = next(resp.iter_bytes(chunk_size=4096), b"")
        t1 = time.perf_counter()
        resp.close()
        if not first_chunk:
            raise NetworkError("no data received from stream URL")
        return t1 - t0

    # ------------------------------------------------------------------
    # Playlists / albums (browse) -- returns member video IDs only;
    # resolve() each one individually for full Track objects.
    # ------------------------------------------------------------------

    def get_playlist_video_ids(self, playlist_or_browse_id: str) -> list[str]:
        pid = playlist_or_browse_id
        if pid.startswith("VL"):
            pid = pid[2:]
        elif not pid.startswith(("PL", "OLAK", "RD", "MPRE")):
            pid = "VL" + pid if not pid.startswith("VL") else pid

        body = {
            "context": innertube.web_music_context(),
            "browseId": pid if pid.startswith(("MPRE", "UC")) else None,
            "playlistId": pid if not pid.startswith(("MPRE", "UC")) else None,
        }
        body = {k: v for k, v in body.items() if v is not None}
        if "playlistId" in body:
            url = f"{innertube.NEXT_ENDPOINT}?key={innertube.WEB_API_KEY}"
        else:
            url = f"{innertube.API_BASE}/browse?key={innertube.WEB_API_KEY}"

        resp = post_json(url, body, timeout=self.timeout)
        if resp.status != 200:
            raise NetworkError(f"playlist endpoint returned HTTP {resp.status} {resp.text()}")
        data = resp.json()

        video_ids: list[str] = []

        def walk(node):
            if isinstance(node, dict):
                vid = node.get("videoId")
                if isinstance(vid, str) and len(vid) == 11:
                    video_ids.append(vid)
                for v in node.values():
                    walk(v)
            elif isinstance(node, list):
                for v in node:
                    walk(v)

        walk(data)
        # de-dupe while preserving order
        seen = set()
        ordered = []
        for v in video_ids:
            if v not in seen:
                seen.add(v)
                ordered.append(v)
        return ordered

    def proxy_url(self, track):
        """Return an opaque loopback URL valid while this client stays open."""
        from .proxy import Relay
        if not track.stream_url:
            raise NoStreamableFormatError("no audio format for " + track.video_id)
        with self._lock:
            if self._proxy is None:
                self._proxy = Relay(self.timeout)
            return self._proxy.add(track)

    def close(self):
        with self._lock:
            if self._proxy:
                self._proxy.close()
                self._proxy = None
        from .transport import _pool

        _pool.close_all()

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        self.close()
