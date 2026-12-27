#!/usr/bin/env python3
"""Backfill JioSaavn album_id and YT Music yt_album_id into movies/*.json."""

import argparse
import json
import time
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

from ytmusicapi import YTMusic

ROOT = Path(__file__).resolve().parent.parent
MOVIES_DIR = ROOT / "movies"
MORE_FILE = ROOT / ".more_album_batches"

SAAVN_URL = (
    "https://www.jiosaavn.com/api.php"
    "?__call=song.getDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&pids="
)
HEADERS = {
    "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
    "Accept": "application/json",
}


def fetch_saavn_album_ids(song_ids: list[str]) -> dict[str, str]:
    """Fetch {song_id: album_id} in batches of 20 from JioSaavn."""
    result: dict[str, str] = {}
    unique_ids = list(dict.fromkeys(s for s in song_ids if s))
    for i in range(0, len(unique_ids), 20):
        chunk = unique_ids[i : i + 20]
        url = SAAVN_URL + urllib.parse.quote(",".join(chunk))
        req = urllib.request.Request(url, headers=HEADERS)
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                data = json.loads(resp.read().decode("utf-8", errors="replace"))
        except Exception as e:
            print(f"[saavn] batch {i} error: {e}")
            continue

        songs = data.get("songs")
        if isinstance(songs, list):
            for item in songs:
                if not isinstance(item, dict):
                    continue
                sid = str(item.get("id") or "")
                more = item.get("more_info") or {}
                aid = str(more.get("album_id") or item.get("albumid") or "").strip()
                if sid and aid:
                    result[sid] = aid
        elif isinstance(data, dict):
            for sid in chunk:
                item = data.get(sid)
                if isinstance(item, dict):
                    more = item.get("more_info") or {}
                    aid = str(more.get("album_id") or item.get("albumid") or "").strip()
                    if aid:
                        result[sid] = aid
        time.sleep(0.15)
    return result


def fetch_ytm_album_id(ytm: YTMusic, yt_id: str) -> tuple[str, str]:
    """Fetch (yt_id, album_browse_id) via YTMusic watch playlist."""
    try:
        wp = ytm.get_watch_playlist(videoId=yt_id, limit=1)
        tracks = wp.get("tracks") or []
        if tracks and isinstance(tracks[0], dict):
            alb = tracks[0].get("album")
            if isinstance(alb, dict):
                bid = str(alb.get("id") or "").strip()
                if bid:
                    return yt_id, bid
    except Exception:
        pass
    return yt_id, ""


def fetch_ytm_album_ids(yt_ids: list[str]) -> dict[str, str]:
    unique_ids = list(dict.fromkeys(y for y in yt_ids if y))
    if not unique_ids:
        return {}
    ytm = YTMusic()
    result: dict[str, str] = {}
    with ThreadPoolExecutor(max_workers=6) as pool:
        futures = [pool.submit(fetch_ytm_album_id, ytm, yid) for yid in unique_ids]
        for fut in as_completed(futures):
            yid, bid = fut.result()
            if bid:
                result[yid] = bid
    return result


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch-size", type=int, default=80, help="Movies per run (0 = all)")
    args = parser.parse_args()

    if MORE_FILE.exists():
        MORE_FILE.unlink()

    all_paths = sorted(MOVIES_DIR.glob("*.json"))
    pending: list[tuple[Path, dict, list[str], list[str]]] = []

    for path in all_paths:
        data = json.loads(path.read_text(encoding="utf-8-sig"))
        need_saavn: list[str] = []
        need_ytm: list[str] = []
        for s in data.get("songs") or []:
            for v in (s.get("versions") or {}).values():
                sid = str(v.get("id") or "").strip()
                yid = str(v.get("yt_id") or "").strip()
                if sid and not v.get("album_id"):
                    need_saavn.append(sid)
                if yid and not v.get("yt_album_id"):
                    need_ytm.append(yid)
        if need_saavn or need_ytm:
            pending.append((path, data, need_saavn, need_ytm))

    print(f"Total movies: {len(all_paths)} | Needing album IDs: {len(pending)}")
    if not pending:
        print("All movies already have album_id / yt_album_id.")
        return

    batch = pending if args.batch_size <= 0 else pending[: args.batch_size]
    has_more = args.batch_size > 0 and len(pending) > args.batch_size

    all_saavn = [sid for _, _, sids, _ in batch for sid in sids]
    all_ytm = [yid for _, _, _, yids in batch for yid in yids]
    print(f"Batch movies: {len(batch)} | Saavn lookups: {len(set(all_saavn))} | YTM lookups: {len(set(all_ytm))}")

    saavn_map = fetch_saavn_album_ids(all_saavn)
    ytm_map = fetch_ytm_album_ids(all_ytm)
    print(f"Resolved Saavn: {len(saavn_map)}/{len(set(all_saavn))} | YTM: {len(ytm_map)}/{len(set(all_ytm))}")

    updated_files = 0
    for path, data, _, _ in batch:
        changed = False
        for s in data.get("songs") or []:
            for v in (s.get("versions") or {}).values():
                sid = str(v.get("id") or "").strip()
                yid = str(v.get("yt_id") or "").strip()
                if sid and not v.get("album_id") and sid in saavn_map:
                    v["album_id"] = saavn_map[sid]
                    changed = True
                if yid and not v.get("yt_album_id") and yid in ytm_map:
                    v["yt_album_id"] = ytm_map[yid]
                    changed = True
        if changed:
            path.write_text(json.dumps(data, indent=4, ensure_ascii=False) + "\n", encoding="utf-8")
            updated_files += 1

    print(f"Updated {updated_files} movie files.")
    if has_more and updated_files > 0:
        MORE_FILE.write_text("more\n", encoding="utf-8")
        print(f"Remaining movies for next batch: {len(pending) - len(batch)}")


if __name__ == "__main__":
    main()
