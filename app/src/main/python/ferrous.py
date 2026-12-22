"""JSON bridge shared by Kotlin today and a future backend transport."""
import json
import os
import sys
import logging
import re
import time

import catalog
import listening


def known_track(path, track):
    saved = listening.saved_track(path, track["id"])
    return {**saved, **{k: v for k, v in track.items() if v or k not in saved}}


def _warm_clients(path):
    for factory in (catalog._spotify_client, catalog._music_client):
        try:
            factory()
        except Exception as error:
            logging.getLogger(__name__).warning("Provider startup deferred: %s", type(error).__name__)


def call(path, operation, arguments):
    if operation != "match_recording":
        return _call(path, operation, arguments)
    try:
        return _call(path, operation, arguments)
    except Exception as exc:
        # Never surface signed URLs, tokens, or raw provider responses.
        frames = exc.__traceback__
        while frames.tb_next:
            frames = frames.tb_next
        location = os.path.basename(frames.tb_frame.f_code.co_filename)
        label = f"{type(exc).__name__} at {location} L{frames.tb_lineno}"
        return json.dumps({"error": f"Python {operation} failed ({label}).", "can_try_hls": False})


def _call(path, operation, arguments):
    p = json.loads(arguments)
    if operation == "init":
        listening.initialize(path, p["tracks"])
        _warm_clients(path)
        result = True
    elif operation == "backup":
        result = listening.collection(path)
    elif operation == "restore":
        result = listening.import_collection(path, p["data"])
    elif operation == "wrapped":
        result = listening.wrapped(path, int(p["start"]), int(p["end"]))
    elif operation == "recap":
        result = listening.recap(path)
    elif operation == "library":
        result = listening.library(path)
    elif operation == "rank":
        result = listening.rank(path, p.get("anchor"), p.get("excluded", []), p.get("limit", 12),
                                p.get("exploration", .3), p.get("personalized", True), p.get("queue", False),
                                p.get("exclude_demo", False), taste=p.get("taste", {}), queue_mode=p.get("mode"))
    elif operation == "home_recommendations":
        result = listening.home_recommendations(path, p.get("personalized", True), p.get("exploration", .3),
                                                p.get("taste", {}))
    elif operation == "event":
        listening.record(path, p["event_id"], p["track"], p["kind"], p["heard"], p["duration"])
        result = True
    elif operation == "feedback":
        listening.feedback(path, p["track"], p["value"])
        result = True
    elif operation == "reset":
        listening.clear(path)
        result = True
    elif operation == "save":
        listening.put(path, p["tracks"])
        result = True
    elif operation == "daily_mixes":
        day = p["day"]
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", day):
            raise ValueError("Invalid daily mix date.")
        result = listening.daily_mixes(path, day, p.get("personalized", True), p.get("exploration", .3), p.get("taste", {}))
    elif operation in {"cached_home", "home"}:
        country = p.get("country", "ZZ")
        key = country if re.fullmatch(r"[A-Z]{2}", country) else "ZZ"
        taste = p.get("taste", {})
        genres = [name for name in taste.get("genres", []) if name in catalog.TASTES][:3]
        artists = [name[:100] for name in taste.get("artists", []) if isinstance(name, str) and name][:2]
        cache_key = "studio:" + key + ":" + json.dumps([genres, artists], ensure_ascii=False)
        result, fetched = listening.read_feed(path, cache_key)
        if operation == "cached_home" and not result:
            result, _ = listening.read_feed(path, "expanded:" + key)
            if not result:
                result, _ = listening.read_feed(path, key)
        if operation == "home" and (not result or time.time() - fetched > 3600):
            fresh = catalog.home(key, genres, artists)
            if fresh:
                listening.store_feed(path, cache_key, fresh)
                result = fresh
            elif not result:
                raise ValueError("YouTube Music returned no songs.")
    elif operation == "artist":
        result = catalog.artist_profile(p["name"])
    elif operation == "artist_choices":
        result = catalog.artist_choices(p["query"])
    elif operation == "lyrics":
        result = catalog.lyrics(catalog.video_id(known_track(path, p["track"])))
    elif operation == "search":
        result = catalog.paired_search(p["query"])
        listening.put(path, result)
    elif operation == "album":
        result = catalog.album_for(p["track"])
        listening.put(path, result["tracks"])
    elif operation == "spotify":
        result = catalog.spotify_link(p["url"])
        listening.put(path, result["tracks"])
    elif operation == "related":
        anchor = p["track"]
        if anchor["provider"] in {"youtube", "spotify"} and not listening.radio_is_fresh(path, anchor):
            rows = catalog.related(catalog.video_id(anchor))
            if rows:
                listening.cache_radio(path, anchor, rows)
        result = True
    elif operation == "match_recording":
        track = known_track(path, p["track"])
        try:
            matched = dict(track, youtube_id=catalog.video_id(track))
            listening.put(path, [matched])
            result = {"track": matched}
        except ValueError as error:
            result = {"error": str(error)}
    else:
        raise ValueError("Unknown bridge operation")
    return json.dumps(result, ensure_ascii=False, allow_nan=False)
