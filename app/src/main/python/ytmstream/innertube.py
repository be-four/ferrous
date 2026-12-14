"""Wave standalone audio client."""

from __future__ import annotations

# Public InnerTube API key used by ANDROID-family official clients.
ANDROID_API_KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"
# Public InnerTube API key used by the WEB client.
WEB_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"

API_BASE = "https://www.youtube.com/youtubei/v1"
MUSIC_API_BASE = "https://music.youtube.com/youtubei/v1"

PLAYER_ENDPOINT = f"{API_BASE}/player"
SEARCH_ENDPOINT = f"{MUSIC_API_BASE}/search"
NEXT_ENDPOINT = f"{API_BASE}/next"


def android_context() -> dict:
    return {
        "client": {
            "clientName": "ANDROID",
            "clientVersion": "20.10.38",
            "androidSdkVersion": 34,
            "hl": "en",
            "gl": "IN",
            "timeZone": "UTC",
            "utcOffsetMinutes": 0,
        }
    }


def ios_context() -> dict:
    return {
        "client": {
            "clientName": "IOS",
            "clientVersion": "21.20.3",
            "deviceModel": "iPhone16,2",
            "hl": "en",
            "gl": "IN",
            "timeZone": "UTC",
            "utcOffsetMinutes": 0,
        }
    }


def web_music_context() -> dict:
    return {
        "client": {
            "clientName": "WEB_REMIX",
            "clientVersion": "1.20241201.01.00",
            "hl": "en",
            "gl": "IN",
            "timeZone": "UTC",
            "utcOffsetMinutes": 0,
        }
    }


def player_request_body(video_id: str, client: str = "ANDROID") -> dict:
    ctx = android_context() if client == "ANDROID" else ios_context()
    return {
        "videoId": video_id,
        "context": ctx,
        "contentCheckOk": True,
        "racyCheckOk": True,
        "playbackContext": {
            "contentPlaybackContext": {
                "html5Preference": "HTML5_PREF_WANTS",
            }
        },
    }


def search_request_body(query: str, params: str = "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D") -> dict:
    """
    `params` restricts YT Music search results to the "Songs" filter
    (this is the fixed base64/urlencoded protobuf blob YT Music's own
    web client sends for that filter -- it is a static, documented
    constant, not a secret).
    """
    return {
        "context": web_music_context(),
        "query": query,
        "params": params,
    }
