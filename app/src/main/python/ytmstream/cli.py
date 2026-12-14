"""
Command-line interface:

    python -m ytmstream resolve "<url-or-query>"
    python -m ytmstream play "<url-or-query>"        # streams to stdout
    python -m ytmstream search "<query>" --limit 5
    python -m ytmstream bench "<url-or-query>"        # prints timing breakdown
"""

from __future__ import annotations

import argparse
import sys
import time

from . import YTMusic
from .exceptions import YTMStreamError


def cmd_resolve(args):
    ytm = YTMusic()
    t0 = time.perf_counter()
    track = ytm.resolve(args.query)
    t1 = time.perf_counter()
    print(f"Title:    {track.title}")
    print(f"Artist:   {track.artist}")
    print(f"Video ID: {track.video_id}")
    mm, ss = divmod(track.duration_seconds, 60)
    print(f"Duration: {mm}:{ss:02d}")
    print(f"Resolved in: {round((t1 - t0) * 1000)} ms")
    print()
    print("Available audio formats:")
    for fmt in sorted((f for f in track.formats if f.is_audio_only), key=lambda f: -f.bitrate):
        print(f"  itag={fmt.itag:<5} {fmt.codec:<6} {fmt.bitrate:>7} bps")
    best = track.best_audio_format
    if best:
        print()
        print(f"Best stream URL (itag {best.itag}):")
        print(best.url)


def cmd_search(args):
    ytm = YTMusic()
    results = ytm.search(args.query, limit=args.limit)
    for i, r in enumerate(results, 1):
        print(f"{i}. {r['title']} — {r['artist']} [{r['video_id']}]")


def cmd_play(args):
    ytm = YTMusic()
    track = ytm.resolve(args.query)
    sys.stderr.write(f"Streaming: {track.title} — {track.artist}\n")
    stdout = sys.stdout.buffer
    for chunk in ytm.stream(track):
        stdout.write(chunk)
    stdout.flush()


def cmd_bench(args):
    ytm = YTMusic()
    t0 = time.perf_counter()
    track = ytm.resolve(args.query)
    t1 = time.perf_counter()
    ttfb = ytm.time_to_first_byte(track)
    t2 = time.perf_counter()
    print(f"resolve():            {round((t1 - t0) * 1000)} ms")
    print(f"time_to_first_byte(): {round(ttfb * 1000)} ms")
    print(f"total (resolve+TTFB): {round((t1 - t0 + ttfb) * 1000)} ms")


def main(argv=None):
    parser = argparse.ArgumentParser(prog="ytmstream")
    sub = parser.add_subparsers(dest="command", required=True)

    p_resolve = sub.add_parser("resolve", help="Resolve a URL/ID/query to a playable track")
    p_resolve.add_argument("query")
    p_resolve.set_defaults(func=cmd_resolve)

    p_search = sub.add_parser("search", help="Search YouTube Music")
    p_search.add_argument("query")
    p_search.add_argument("--limit", type=int, default=10)
    p_search.set_defaults(func=cmd_search)

    p_play = sub.add_parser("play", help="Stream raw audio bytes to stdout")
    p_play.add_argument("query")
    p_play.set_defaults(func=cmd_play)

    p_bench = sub.add_parser("bench", help="Measure resolve + time-to-first-byte latency")
    p_bench.add_argument("query")
    p_bench.set_defaults(func=cmd_bench)

    args = parser.parse_args(argv)
    try:
        args.func(args)
    except YTMStreamError as e:
        print(f"Error: {e}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
