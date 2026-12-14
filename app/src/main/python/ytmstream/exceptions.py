"""Exception hierarchy for ytmstream."""


class YTMStreamError(Exception):
    """Base class for all ytmstream errors."""


class NetworkError(YTMStreamError):
    """Raised when an HTTP(S) request to YouTube's servers fails."""


class ResolveError(YTMStreamError):
    """Raised when a URL/query/ID cannot be resolved to a video ID."""


class NoStreamableFormatError(YTMStreamError):
    """Raised when a player response has no usable audio format."""


class CipherError(YTMStreamError):
    """Raised when a signature cipher / n-parameter could not be solved."""
