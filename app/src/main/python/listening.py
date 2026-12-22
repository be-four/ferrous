"""Local catalog, listening events and recommendation ranking."""
import json
import hashlib
import math
import re
import sqlite3
import time
import unicodedata
from collections import Counter
from contextlib import contextmanager

import numpy as np
import pandas as pd

DAY = 86_400
MAX_EVENTS = 3000
HOME_REFRESH_SECONDS = 600
AUTOPLAY_COOLDOWN = DAY


def normalized(text):
    text = unicodedata.normalize("NFKD", text.casefold())
    return " ".join(re.findall(r"[^\W_]+", "".join(c for c in text if not unicodedata.combining(c))))


def fingerprint(track):
    if track.get("isrc"):
        return "isrc:" + track["isrc"].upper()
    return recording_key(track)


def recording_key(track):
    return title_key(track) + "|" + artist_key(track)


def title_key(track):
    title = normalized(track["title"])
    return re.sub(r"\s+(official (music |lyric )?video|(official )?audio|lyrics|remastered( \d{4})?)$", "", title)


def autoplay_title(track):
    title = re.sub(r"\s*[([]\s*from\b[^)\]]*[)\]]", "", track["title"], flags=re.I)
    return title_key(dict(track, title=title))


def artist_key(track):
    return normalized(track["artist"].split(",")[0])


def tags(track):
    return {normalized(part) for part in track.get("tags", []) if part.strip()}


def artist_keys(track):
    return {normalized(a) for a in track["artist"].split(",") if a.strip()}


def metadata(track):
    year = track.get("release_year", 0)
    album = normalized(track.get("album", ""))
    return ({("tag", tag) for tag in tags(track)}
            | ({("album", album)} if album else set())
            | ({("decade", str(year // 10 * 10))} if 1900 <= year <= 2100 else set()))


def recording_aliases(track):
    result = {fingerprint(track), recording_key(track)}
    video = track.get("youtube_id") or (track.get("ref", "") if track["provider"] == "youtube" else "")
    if video:
        result.add("video:" + video)
    return result


@contextmanager
def connection(path):
    db = sqlite3.connect(path, timeout=8)
    db.row_factory = sqlite3.Row
    try:
        with db:
            yield db
    finally:
        db.close()


def initialize(path, seeds):
    with connection(path) as db:
        db.execute("PRAGMA journal_mode=WAL")
        db.executescript("""
            CREATE TABLE IF NOT EXISTS tracks (
                id TEXT PRIMARY KEY, data TEXT NOT NULL, added REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS events (
                id TEXT PRIMARY KEY, track_id TEXT NOT NULL, kind TEXT NOT NULL,
                heard_ms INTEGER NOT NULL, duration_ms INTEGER NOT NULL, at REAL NOT NULL
            );
            CREATE INDEX IF NOT EXISTS events_at ON events(at DESC);
            CREATE TABLE IF NOT EXISTS feedback (
                fingerprint TEXT PRIMARY KEY, track_id TEXT NOT NULL,
                value INTEGER NOT NULL CHECK(value IN (-1,1)), at REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS radio (
                parent TEXT NOT NULL, child TEXT NOT NULL, rank INTEGER NOT NULL, at REAL NOT NULL,
                PRIMARY KEY (parent, child)
            );
            CREATE TABLE IF NOT EXISTS online_feed (
                key TEXT PRIMARY KEY, data TEXT NOT NULL, fetched REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS daily_mixes (
                day_key TEXT NOT NULL, personalized INTEGER NOT NULL, data TEXT NOT NULL,
                PRIMARY KEY (day_key, personalized)
            );
            PRAGMA user_version=4;
        """)
        save(db, seeds)


def save(db, tracks):
    if not tracks:
        return
    if not db.in_transaction:
        db.execute("BEGIN IMMEDIATE")
    for track in tracks:
        existing = db.execute("SELECT data FROM tracks WHERE id=?", (track["id"],)).fetchone()
        if existing:
            old = json.loads(existing["data"])
            track = {**old, **{k: v for k, v in track.items() if v or k not in old}}
            track["tags"] = list(dict.fromkeys(old.get("tags", []) + track.get("tags", [])))
        db.execute("""
            INSERT INTO tracks(id,data,added) VALUES(?,?,?)
            ON CONFLICT(id) DO UPDATE SET data=excluded.data
        """, (track["id"], json.dumps(track, ensure_ascii=False), time.time()))


def saved_track(path, track_id):
    with connection(path) as db:
        row = db.execute("SELECT data FROM tracks WHERE id=?", (track_id,)).fetchone()
        return json.loads(row["data"]) if row else {}


def put(path, tracks):
    with connection(path) as db:
        save(db, tracks)


def cache_radio(path, anchor, suggestions):
    now = time.time()
    with connection(path) as db:
        save(db, suggestions)
        db.execute("DELETE FROM radio WHERE parent=? OR at<?", (anchor["id"], now - 14 * DAY))
        db.executemany("INSERT OR IGNORE INTO radio VALUES(?,?,?,?)",
                       [(anchor["id"], row["id"], i, now) for i, row in enumerate(suggestions)])


def radio_is_fresh(path, anchor):
    with connection(path) as db:
        return db.execute("SELECT 1 FROM radio WHERE parent=? AND at>? LIMIT 1",
                          (anchor["id"], time.time() - 6 * 3600)).fetchone() is not None



def read_feed(path, key):
    with connection(path) as db:
        row = db.execute("SELECT data, fetched FROM online_feed WHERE key=?", (key,)).fetchone()
    return (json.loads(row["data"]), row["fetched"]) if row else ([], 0)


def store_feed(path, key, tracks):
    with connection(path) as db:
        save(db, tracks)
        db.execute("INSERT OR REPLACE INTO online_feed VALUES (?,?,?)", (key, json.dumps(tracks), time.time()))

def record(path, event_id, track, kind, heard_ms, duration_ms):
    if kind not in {"finish", "leave", "skip", "replay"}:
        raise ValueError("Unknown listening event")
    with connection(path) as db:
        save(db, [track])
        db.execute("INSERT OR IGNORE INTO events VALUES(?,?,?,?,?,?)",
                   (event_id, track["id"], kind, max(0, heard_ms), max(0, duration_ms), time.time()))


def feedback(path, track, value):
    with connection(path) as db:
        save(db, [track])
        if value == 0:
            db.execute("DELETE FROM feedback WHERE fingerprint=?", (fingerprint(track),))
        else:
            db.execute("""
                INSERT INTO feedback VALUES(?,?,?,?)
                ON CONFLICT(fingerprint) DO UPDATE SET
                    track_id=excluded.track_id, value=excluded.value, at=excluded.at
            """, (fingerprint(track), track["id"], value, time.time()))


def clear(path):
    with connection(path) as db:
        db.execute("DELETE FROM events")
        db.execute("DELETE FROM feedback")
        db.execute("DELETE FROM daily_mixes")


def snapshot(path):
    with connection(path) as db:
        db.execute("BEGIN")
        tracks = {r["id"]: json.loads(r["data"]) for r in db.execute(
            "SELECT * FROM tracks ORDER BY added DESC, id")}
        events = [dict(row) for row in db.execute("SELECT * FROM events ORDER BY at DESC LIMIT ?", (MAX_EVENTS,))]
        votes = [dict(row) for row in db.execute("SELECT * FROM feedback ORDER BY at DESC")]
    return tracks, events, votes


def library(path):
    tracks, events, votes = snapshot(path)
    seen = set()
    recent = []
    for event in events:
        track = tracks.get(event["track_id"])
        if not track or event["heard_ms"] < 2000:
            continue
        key = fingerprint(track)
        if key not in seen:
            seen.add(key)
            recent.append(track)
    return {
        "recent": recent[:40],
        "liked": [tracks[v["track_id"]] for v in votes if v["value"] == 1 and v["track_id"] in tracks],
        "hidden": [tracks[v["track_id"]] for v in votes if v["value"] == -1 and v["track_id"] in tracks],
        "local": [t for t in tracks.values() if t["provider"] in ("local", "direct")]
    }


def signals(tracks, events, votes, now):
    if not events and not votes:
        return {}, {}, {}, {}
    frame = pd.DataFrame(events, columns=["track_id", "kind", "heard_ms", "duration_ms", "at"])
    if len(frame):
        heard = frame.heard_ms.to_numpy(dtype=float)
        duration = frame.duration_ms.to_numpy(dtype=float)
        portion = np.clip(heard / np.maximum(duration, 1), 0, 1)
        portion[duration <= 0] = 0
        kind = frame.kind
        weights = np.select(
            [kind.eq("replay"), kind.eq("skip") & ((heard < 12_000) | (portion < .12)),
             portion >= .9, portion >= .65, portion >= .35, heard >= 30_000],
            [2.7, -3.8, 3.2, 1.9, .8, .5], default=0.0)
        frame["weight"] = weights * np.exp2(-np.maximum(0, now - frame["at"].to_numpy(dtype=float)) / (21 * DAY))
    else:
        frame["weight"] = pd.Series(dtype=float)
    weighted = [(r.track_id, r.weight) for r in frame.itertuples()]
    weighted.extend((v["track_id"], 6.5 if v["value"] == 1 else -7.5) for v in votes)
    by_track, by_artist, by_tag = Counter(), Counter(), Counter()
    last_played = {}
    for track_id, value in weighted:
        track = tracks.get(track_id)
        if track and value:
            by_track[recording_key(track)] += value
            primary = artist_key(track)
            for artist in artist_keys(track):
                by_artist[artist] += value * (.62 if artist == primary else .32)
            features = metadata(track)
            for feature in features:
                by_tag[feature] += value / max(1, len(features))
    for e in events:
        if e["track_id"] in tracks and e["kind"] != "replay":
            track = tracks[e["track_id"]]
            for key in recording_aliases(track):
                last_played.setdefault(key, e["at"])
    return by_track, by_artist, by_tag, last_played


def queue_history(tracks, events, now):
    """Aggregate actual plays and skips across catalog aliases."""
    aliases = {}
    parent = {}

    def root(key):
        while key in parent:
            key = parent[key]
        return key

    for track in tracks.values():
        key = root(recording_key(track))
        for alias in recording_aliases(track):
            previous = root(aliases.get(alias, key))
            if previous != key:
                parent[previous] = key
            aliases[alias] = key

    rows = []
    for event in events:
        track = tracks.get(event["track_id"])
        if not track:
            continue
        heard, duration = event["heard_ms"], event["duration_ms"]
        kind = event["kind"]
        if kind == "replay" or (kind != "skip" and heard < 1500):
            continue
        portion = np.clip(heard / duration, 0, 1) if duration else min(1, heard / 180000)
        rows.append((root(recording_key(track)), kind == "skip", portion,
                     np.exp2(-max(0, now - event["at"]) / (45 * DAY))))
    if not rows:
        return {}
    frame = pd.DataFrame(rows, columns=["recording", "skip", "completion", "recency"])
    frame["attention"] = frame.completion * frame.recency
    summary = frame.groupby("recording", sort=False).agg(
        plays=("skip", "size"), skips=("skip", "mean"), attention=("attention", "sum"))
    stats = {record.Index: record for record in summary.itertuples()}
    return {key: stats[group] for key in {recording_key(t) for t in tracks.values()}
            if (group := root(key)) in stats}


def home_recommendations(path, personalized, exploration, taste):
    key = "home-rank:" + json.dumps([personalized, exploration, taste], sort_keys=True, ensure_ascii=False)
    now = time.time()
    with connection(path) as db:
        row = db.execute("SELECT data, fetched FROM online_feed WHERE key=?", (key,)).fetchone()
    if row and now - row["fetched"] < HOME_REFRESH_SECONDS:
        return {"tracks": json.loads(row["data"]), "at": int(row["fetched"])}
    tracks = rank(path, limit=36, personalized=personalized, exploration=exploration, exclude_demo=True, taste=taste)
    if tracks:
        with connection(path) as db:
            db.execute("INSERT INTO online_feed VALUES (?,?,?) ON CONFLICT(key) DO UPDATE SET "
                       "data=excluded.data, fetched=excluded.fetched WHERE online_feed.fetched<excluded.fetched",
                       (key, json.dumps(tracks, ensure_ascii=False), now))
            db.execute("DELETE FROM online_feed WHERE key LIKE 'home-rank:%' AND fetched<?", (now - DAY,))
    return {"tracks": tracks, "at": int(now) if tracks else 0}


def context_scores(tracks, events, candidates, now):
    """Saturating session, week, month and time-of-day signals."""
    weights = Counter()
    def traits(t):
        result = [('artist', a) for a in artist_keys(t)]
        result += [('tag', tag) for tag in tags(t)]
        year = t.get('release_year') or 0
        if year: result.append(('decade', int(year)//10))
        return result
    for e in events[:350]:
        t = tracks.get(e['track_id'])
        if not t: continue
        age = max(0,now-e['at'])
        ratio = e['heard_ms']/max(1,e['duration_ms'] or t.get('duration') or 180000)
        if e['kind']=='skip' and ratio < .25: signal = -1
        elif e['kind']=='replay': signal = 1.2
        elif ratio >= .65: signal = min(1,ratio)
        else: continue
        power = 1.0 if age<2700 else .36 if age<7*DAY else .14 if age<30*DAY else .025
        if time.localtime(now).tm_hour//4 == time.localtime(e['at']).tm_hour//4: power *= 1.25
        for k in traits(t): weights[k] += power*signal
    return np.asarray([min(1.5,max(-1.5,sum((.65 if k[0]=='artist' else .22)*np.tanh(weights[k]/2)
                      for k in traits(t)))) for t in candidates])


def rank(path, anchor=None, excluded=(), limit=12, exploration=.30, personalized=True, for_queue=False, exclude_demo=False, day_seed="", taste=None, queue_mode=None):
    all_tracks, events, votes = snapshot(path)
    now = time.time()
    track_score, artist_score, tag_score, last_played = signals(
        all_tracks, events, votes if personalized else [], now)
    history = queue_history(all_tracks, events, now) if queue_mode and personalized else {}
    hidden = {key for v in votes if v["value"] < 0 and v["track_id"] in all_tracks
              for key in recording_aliases(all_tracks[v["track_id"]]) | {v["fingerprint"]}}
    recent_titles = set()
    if for_queue and queue_mode:
        for event in events:
            if now - event["at"] >= AUTOPLAY_COOLDOWN:
                break
            item = all_tracks.get(event["track_id"])
            if item and event["kind"] != "replay":
                recent_titles.add(autoplay_title(item))
    excluded_keys = {key for i in excluded if i in all_tracks for key in recording_aliases(all_tracks[i])}
    excluded_titles = {autoplay_title(all_tracks[i]) for i in excluded if i in all_tracks}
    if anchor:
        excluded_keys.update(recording_aliases(anchor))
        excluded_titles.add(autoplay_title(anchor))
    eligible = []
    ages = []
    for track in all_tracks.values():
        aliases = recording_aliases(track)
        if (aliases & (hidden | excluded_keys) or autoplay_title(track) in excluded_titles
                or track["id"] in excluded or autoplay_title(track) in recent_titles):
            continue
        last = max((last_played.get(key, 0) for key in aliases), default=0)
        if for_queue and last and now - last < (AUTOPLAY_COOLDOWN if queue_mode else 25 * 60):
            continue
        if track["provider"] == "demo" and (exclude_demo or (for_queue and anchor and anchor["provider"] != "demo")):
            continue
        eligible.append(track)
        ages.append(last)
    if queue_mode == "personal" and history:
        trusted = [i for i, track in enumerate(eligible) if (row := history.get(recording_key(track))) is not None
                   and row.skips < .25]
        # Use discovery only when there is no qualifying, non-repeating recording left.
        allowed = trusted or [i for i, track in enumerate(eligible) if recording_key(track) not in history]
        eligible, ages = [eligible[i] for i in allowed], [ages[i] for i in allowed]
    if not eligible:
        return []
    exploration = float(np.clip(exploration, 0, 1))
    keys = [recording_key(t) for t in eligible]
    artists = [artist_key(t) for t in eligible]
    artist_sets = [artist_keys(t) for t in eligible]
    albums = [normalized(t.get("album", "")) for t in eligible]
    scores = np.zeros(len(eligible))
    taste = (taste or {}) if personalized else {}
    if personalized:
        track_affinity = np.tanh(np.asarray([track_score.get(k, 0) for k in keys]) / 6)
        artist_affinity = np.tanh(np.asarray([
            sum(artist_score.get(a, 0) * (1 if a == primary else .45) for a in others)
            for primary, others in zip(artists, artist_sets)
        ]) / 9)
        content_affinity = np.asarray([
            math.tanh(sum(tag_score.get(f, 0) * (1 if f[0] != "decade" else .4)
                          for f in metadata(t)) / 4) for t in eligible
        ])
        scores += (1 - exploration * .45) * (3 * track_affinity + 4.2 * artist_affinity + 2.2 * content_affinity)
        preferred_artists = {normalized(a) for a in taste.get("artists", [])}
        genres = {normalized(g) for g in taste.get("genres", [])}
        strength = 1 / (1 + len(events) / 45)
        scores += strength * np.asarray([
            3.8 * bool(preferred_artists & credited) + 2.2 * bool(genres & tags(t))
            for t, credited in zip(eligible, artist_sets)
        ])
    if history:
        attention = np.asarray([history[k].attention if k in history else 0 for k in keys])
        skips = np.asarray([history[k].skips if k in history else 0 for k in keys])
        scores += 2.2 * np.tanh(attention / 3) - 3.5 * skips
    if anchor and queue_mode != "personal":
        with connection(path) as db:
            edge_scores = {row["child"]: 2.2 / (1 + row["rank"] * .16) for row in db.execute(
                "SELECT child, rank FROM radio WHERE parent=? AND at>?", (anchor["id"], now - 14 * DAY))}
        anchor_tags = tags(anchor)
        anchor_artists = artist_keys(anchor)
        anchor_artist_ids = set(anchor.get("artist_ids", ()))
        anchor_album = normalized(anchor.get("album", ""))
        anchor_year = anchor.get("release_year", 0)
        anchor_duration = anchor.get("duration", 0)
        similarity = np.asarray([
            edge_scores.get(t["id"], 0)
            + 2.0 * len(anchor_tags & tags(t)) / max(1, len(anchor_tags | tags(t)))
            + .9 * bool(anchor_artists & credited or anchor_artist_ids & set(t.get("artist_ids", ())))
            + .6 * bool(anchor_album and anchor_album == album or
                        anchor.get("album_id") and anchor["album_id"] == t.get("album_id"))
            + .45 * bool(anchor_year and t.get("release_year") and abs(anchor_year - t["release_year"]) <= 6)
            + .25 * (min(anchor_duration, t.get("duration", 0)) / max(anchor_duration, t.get("duration", 0), 1))
            for t, credited, album in zip(eligible, artist_sets, albums)
        ])
        if queue_mode == "search":
            scores = .60 * scores + 2.15 * similarity
        else:
            scores += similarity
    hours = (now - np.asarray(ages)) / 3600
    if for_queue or personalized:
        scores -= 4.0 * np.exp(-np.maximum(0, hours) / 16)
    if personalized:
        scores += exploration * np.asarray([.9 if not last else 0 for last in ages])
    scores += np.asarray([float(t.get("editorial", 0)) * .22 + .10 * (t["provider"] == "spotify")
                          for t in eligible])
    if day_seed:
        scores += np.asarray([int.from_bytes(hashlib.blake2s(
            (day_seed + "|" + key).encode(), digest_size=4).digest(), "big") / (2 ** 32) * 2.8 for key in keys])
    if personalized and events:
        scores += context_scores(all_tracks, events, eligible, now)
    selected, used_keys, used_titles, artists_used, albums_used = [], set(), set(), Counter(), Counter()
    pending = set(range(len(eligible)))
    last_artists = artist_keys(anchor) if anchor else set()
    while pending and len(selected) < limit:
        i = max(pending, key=lambda j: (
            scores[j] - 2.8 * artists_used[artists[j]] - 2.6 * bool(artist_sets[j] & last_artists)
            - 1.0 * albums_used[albums[j]], -j))
        pending.remove(i)
        title = autoplay_title(eligible[i])
        aliases = recording_aliases(eligible[i])
        if aliases & used_keys or title in used_titles:
            continue
        selected.append(eligible[i])
        used_keys.update(aliases)
        used_titles.add(title)
        artists_used[artists[i]] += 1
        if albums[i]:
            albums_used[albums[i]] += 1
        last_artists = artist_sets[i]
    return selected


def daily_mixes(path, day, personalized=True, exploration=.30, taste=None):
    """Make a stable, non-overlapping set of collections for the device calendar day."""
    tracks, events, votes = snapshot(path)
    hidden = {key for v in votes if v["value"] < 0 and v["track_id"] in tracks
              for key in recording_aliases(tracks[v["track_id"]]) | {v["fingerprint"]}}
    taste = (taste or {}) if personalized else {}
    cache_key = day + "|" + hashlib.blake2s(json.dumps(
        [taste, exploration], sort_keys=True).encode(), digest_size=6).hexdigest()
    with connection(path) as db:
        cached = db.execute("SELECT data FROM daily_mixes WHERE day_key=? AND personalized=?",
                            (cache_key, personalized)).fetchone()
    if cached:
        saved = json.loads(cached["data"])
        for mix in saved:
            mix["tracks"] = [t for t in mix["tracks"] if not recording_aliases(t) & hidden]
        return [mix for mix in saved if mix["tracks"]]

    online = [t for t in tracks.values()
              if t["provider"] in {"youtube", "spotify"} and not recording_aliases(t) & hidden]
    if len(online) < 4:
        return []
    _, artist_scores, _, _ = signals(tracks, events if personalized else [], votes if personalized else [], time.time())
    anchors = []
    for name in taste.get("artists", []):
        artist_scores[normalized(name)] = artist_scores.get(normalized(name), 0) + 3.2
    for name, score in Counter(artist_scores).most_common():
        seed = next((t for t in online if artist_key(t) == name), None)
        if score > 0 and seed:
            anchors.append(seed)
        if len(anchors) == 2:
            break
    size = min(14, max(4, len(online) // 3))
    mixes, used = [], []
    for index in range(min(4, max(1, len(online) // 5))):
        used_titles = {title_key(tracks[i]) for i in used if i in tracks}
        used_fingerprints = {fingerprint(tracks[i]) for i in used if i in tracks}
        anchor = anchors[index] if index < len(anchors) else None
        if anchor and (title_key(anchor) in used_titles or fingerprint(anchor) in used_fingerprints):
            anchor = None
        candidates = rank(path, anchor=anchor, excluded=used, limit=size + 8, personalized=personalized,
                          exclude_demo=True, exploration=min(1, exploration + index * .18),
                          day_seed=day + str(index), taste=taste)
        picked = ([anchor] if anchor else []) + [t for t in candidates if t["provider"] in {"youtube", "spotify"}]
        picked = picked[:size]
        if len(picked) < 3:
            break
        used.extend(t["id"] for t in picked)
        mixes.append({
            "title": "Daily Mix " + str(index + 1),
            "subtitle": ("Around " + anchor["artist"].split(",")[0]) if anchor else (
                "Fresh picks" if mixes else "Songs for today"),
            "tracks": picked,
        })
    if mixes and len(online) >= 16:
        with connection(path) as db:
            db.execute("INSERT OR IGNORE INTO daily_mixes VALUES (?,?,?)",
                       (cache_key, personalized, json.dumps(mixes, ensure_ascii=False)))
            db.execute("DELETE FROM daily_mixes WHERE day_key NOT IN "
                       "(SELECT DISTINCT day_key FROM daily_mixes ORDER BY day_key DESC LIMIT 14)")
            data = db.execute("SELECT data FROM daily_mixes WHERE day_key=? AND personalized=?",
                              (cache_key, personalized)).fetchone()["data"]
            return json.loads(data)
    return mixes

def collection(path):
    tracks, events, votes = snapshot(path)
    ids = {r["track_id"] for r in events + votes}
    allowed = {k for k in ids if k in tracks and tracks[k]["provider"] in ("spotify", "youtube", "demo")}
    return dict(tracks=[tracks[k] for k in allowed],
                events=[r for r in events if r["track_id"] in allowed],
                votes=[r for r in votes if r["track_id"] in allowed])


def import_collection(path, data):
    tracks = data["tracks"]
    if any(t["provider"] not in ("spotify", "youtube", "demo") for t in tracks):
        raise ValueError("Unexpected track provider")
    with connection(path) as db:
        save(db, tracks)
        db.executemany("INSERT OR IGNORE INTO events VALUES(:id,:track_id,:kind,:heard_ms,:duration_ms,:at)",data["events"])
        db.executemany("INSERT OR IGNORE INTO feedback VALUES(:fingerprint,:track_id,:value,:at)",data["votes"])
        db.execute("DELETE FROM online_feed WHERE key LIKE 'home-rank:%'")
    return True


def recap(path):
    tracks, events, votes = snapshot(path)
    hidden = {r["track_id"] for r in votes if r["value"] < 0}
    audible = [e for e in events if e['heard_ms'] >= 2000 and e['track_id'] in tracks]
    counts = Counter(e["track_id"] for e in audible if e["track_id"] not in hidden and e["kind"] != "skip")
    artists = Counter(tracks[e["track_id"]]["artist"].split(",")[0] for e in audible)
    recent = {e["track_id"] for e in audible if e["at"] > time.time()-30*DAY}
    return dict(minutes=sum(e["heard_ms"] for e in audible)//60000,
                artists=[a for a,n in artists.most_common(5)], plays=len(audible),
                top=[tracks[k] for k,n in counts.most_common(40)],
                revisit=[tracks[v["track_id"]] for v in votes if v["value"]==1 and v["track_id"] in tracks and v["track_id"] not in recent][:40])


def wrapped(path, start, end):
    """Local calendar interval supplied by Android, in epoch seconds."""
    if not 0 < end - start <= 32 * DAY:
        raise ValueError("Invalid Wrapped interval")
    tracks, events, votes = snapshot(path)
    hidden = {v["track_id"] for v in votes if v["value"] < 0}
    plays = [e for e in events if start <= e["at"] < end
             and e["heard_ms"] >= 2000 and e["kind"] != "skip"
             and e["track_id"] in tracks and e["track_id"] not in hidden]
    counts = Counter(e["track_id"] for e in plays)
    artists = Counter((tracks[e["track_id"]].get("artist") or "").split(",")[0].strip()
                      for e in plays)
    artists.pop("", None)
    return dict(minutes=sum(e["heard_ms"] for e in plays) // 60000,
                plays=len(plays), artists=list(dict(artists.most_common(5))),
                top=[tracks[k] for k, _ in counts.most_common(40)])
