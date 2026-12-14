"""Lightweight data classes returned by the resolver."""

from __future__ import annotations

from dataclasses import dataclass, field


@dataclass
class StreamFormat:
    itag: int
    url: str
    mime_type: str
    bitrate: int = 0
    audio_sample_rate: int | None = None
    audio_channels: int | None = None
    content_length: int | None = None
    is_audio_only: bool = True
    codec: str = ""

    @classmethod
    def from_player_format(cls, fmt: dict, url: str) -> "StreamFormat":
        mime = fmt.get("mimeType", "")
        codec = ""
        if "codecs=" in mime:
            codec = mime.split("codecs=", 1)[1].strip('"\' ')
        content_length = fmt.get("contentLength")
        return cls(
            itag=fmt.get("itag", 0),
            url=url,
            mime_type=mime,
            bitrate=fmt.get("bitrate", 0) or fmt.get("averageBitrate", 0),
            audio_sample_rate=(
                int(fmt["audioSampleRate"]) if fmt.get("audioSampleRate") else None
            ),
            audio_channels=fmt.get("audioChannels"),
            content_length=int(content_length) if content_length else None,
            is_audio_only=mime.startswith("audio/"),
            codec=codec,
        )


@dataclass
class Track:
    video_id: str
    title: str = ""
    artist: str = ""
    album: str = ""
    duration_seconds: int = 0
    thumbnail_url: str = ""
    formats: list[StreamFormat] = field(default_factory=list)
    is_live: bool = False

    @property
    def best_audio_format(self) -> StreamFormat | None:
        audio_formats = [f for f in self.formats if f.is_audio_only]
        if not audio_formats:
            return None
        return max(audio_formats, key=lambda f: f.bitrate)

    @property
    def stream_url(self) -> str | None:
        fmt = self.best_audio_format
        return fmt.url if fmt else None

    @property
    def watch_url(self) -> str:
        return f"https://music.youtube.com/watch?v={self.video_id}"

    def __repr__(self) -> str:  # pragma: no cover - cosmetic
        mm, ss = divmod(self.duration_seconds, 60)
        return (
            f"Track(video_id={self.video_id!r}, title={self.title!r}, "
            f"artist={self.artist!r}, duration={mm}:{ss:02d})"
        )
