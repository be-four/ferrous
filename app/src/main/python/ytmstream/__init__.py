"""Wave standalone audio client."""

from .client import YTMusic
from .models import Track, StreamFormat
from .exceptions import (
    YTMStreamError,
    ResolveError,
    NoStreamableFormatError,
    NetworkError,
    CipherError,
)

__all__ = [
    "YTMusic",
    "Track",
    "StreamFormat",
    "YTMStreamError",
    "ResolveError",
    "NoStreamableFormatError",
    "NetworkError",
    "CipherError",
]

__version__ = "0.1.0"
