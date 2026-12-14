import sys, os, unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ytmstream.cipher import SignatureSolver, apply_cipher_to_format, find_player_js_url
from ytmstream.exceptions import CipherError

# A realistic (hand-built but structurally faithful) snippet of a YouTube
# player base.js signature-cipher section, matching the real pattern
# documented by multiple independent reverse-engineering writeups:
#   - a helper object with 3 primitive ops (reverse / splice / swap)
#   - a driver function chaining calls to those ops with a leading
#     a.split("") and trailing a.join("")
FAKE_PLAYER_JS = r"""
(function(){
var someOtherCode = 1;
var Gv={
    HF:function(a){a.reverse()},
    A2:function(a,b){a.splice(0,b)},
    ch:function(a,b){var c=a[0];a[0]=a[b%a.length];a[b%a.length]=c}
};
function Hv(a){a=a.split("");Gv.A2(a,1);Gv.ch(a,39);Gv.A2(a,3);return a.join("")};
window.decipher = Hv;
})();
"""


def reference_decipher(sig: str) -> str:
    """A from-scratch re-implementation of the same ops, used as an
    independent oracle to check SignatureSolver against."""
    a = list(sig)
    a = a[1:]  # splice(0,1)
    b = 39
    idx = b % len(a)
    a[0], a[idx] = a[idx], a[0]
    a = a[3:]  # splice(0,3)
    return "".join(a)


class TestSignatureSolver(unittest.TestCase):
    def test_extracts_ops_and_matches_reference(self):
        solver = SignatureSolver(FAKE_PLAYER_JS)
        self.assertEqual(
            solver._ops, [("splice", 1), ("swap", 39), ("splice", 3)]
        )

    def test_decipher_matches_independent_reference_implementation(self):
        solver = SignatureSolver(FAKE_PLAYER_JS)
        test_sig = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        expected = reference_decipher(test_sig)
        actual = solver.decipher(test_sig)
        self.assertEqual(actual, expected)

    def test_raises_cipher_error_on_junk_js(self):
        with self.assertRaises(CipherError):
            SignatureSolver("this is not valid player javascript at all")

    def test_apply_cipher_to_format_with_plain_url_passthrough(self):
        fmt = {"url": "https://rr3---sn-example.googlevideo.com/videoplayback?id=1"}
        url = apply_cipher_to_format(fmt, player_js=None, solver_cache={})
        self.assertEqual(url, fmt["url"])

    def test_apply_cipher_to_format_deciphers_signature_cipher(self):
        test_sig = "zyxwvutsrqponmlkjihgfedcbaZYXWVUTSRQPONMLKJIHGFEDCBA9876543210"
        expected_sig = reference_decipher(test_sig)
        cipher_str = (
            f"s={test_sig}&sp=sig&url=https%3A%2F%2Frr3---sn-example.googlevideo.com"
            f"%2Fvideoplayback%3Fid%3D42"
        )
        fmt = {"signatureCipher": cipher_str}
        url = apply_cipher_to_format(fmt, player_js=FAKE_PLAYER_JS, solver_cache={})
        self.assertIn(f"sig={expected_sig}", url)
        self.assertTrue(url.startswith("https://rr3---sn-example.googlevideo.com/videoplayback?id=42"))

    def test_apply_cipher_without_player_js_raises(self):
        fmt = {"signatureCipher": "s=abc&sp=sig&url=https://example.com/x"}
        with self.assertRaises(CipherError):
            apply_cipher_to_format(fmt, player_js=None, solver_cache={})

    def test_solver_cache_reused_across_calls(self):
        cache = {}
        fmt1 = {
            "signatureCipher": "s=abcdefgh&sp=sig&url=https%3A%2F%2Fx.com%2Fa"
        }
        fmt2 = {
            "signatureCipher": "s=ijklmnop&sp=sig&url=https%3A%2F%2Fx.com%2Fb"
        }
        apply_cipher_to_format(fmt1, FAKE_PLAYER_JS, cache)
        self.assertEqual(len(cache), 1)
        apply_cipher_to_format(fmt2, FAKE_PLAYER_JS, cache)
        self.assertEqual(len(cache), 1)  # same player_js -> reused, not rebuilt


class TestFindPlayerJsUrl(unittest.TestCase):
    def test_finds_jsurl_field(self):
        html = '... "jsUrl":"\\/s\\/player\\/abc123\\/player_ias.vflset\\/en_US\\/base.js" ...'
        url = find_player_js_url(html)
        self.assertEqual(
            url, "https://www.youtube.com/s/player/abc123/player_ias.vflset/en_US/base.js"
        )

    def test_finds_bare_base_js_path_fallback(self):
        html = '<script src="/s/player/deadbeef/player_ias.vflset/en_US/base.js"></script>'
        url = find_player_js_url(html)
        self.assertTrue(url.endswith("/s/player/deadbeef/player_ias.vflset/en_US/base.js"))

    def test_returns_none_when_absent(self):
        self.assertIsNone(find_player_js_url("<html>nothing here</html>"))


if __name__ == "__main__":
    unittest.main()
