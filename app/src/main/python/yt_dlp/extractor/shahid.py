# Ferrous intentionally disables this unrelated streaming-service extractor.
# The original vendored implementation contains embedded credential-like values.
from .common import InfoExtractor
from ..utils import ExtractorError


class ShahidBaseIE(InfoExtractor):
    IE_DESC = False
    _VALID_URL = r'(?!)'

    def _real_extract(self, url):
        raise ExtractorError('Shahid is not supported in the Ferrous music app', expected=True)


class ShahidIE(ShahidBaseIE):
    pass


class ShahidShowIE(ShahidBaseIE):
    pass
