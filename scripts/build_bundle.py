#!/usr/bin/env python3
"""Validate all movies/*.json and build minified db.min.json for instant client sync."""

import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MOVIES_DIR = ROOT / "movies"
OUT_FILE = ROOT / "db.min.json"
INDEX_FILE = ROOT / "index.json"


def get_added_timestamps() -> dict[str, int]:
    """Return {filename: first_added_unix_ms} from git history, skipping bulk-import commits."""
    added: dict[str, int] = {}
    try:
        out = subprocess.check_output(
            ["git", "log", "--diff-filter=A", "--name-only", "--format=TS:%ct", "--", "movies/"],
            cwd=ROOT,
            text=True,
            encoding="utf-8",
        )
    except Exception:
        return added
    cur_ts = 0
    batch: list[str] = []

    def flush() -> None:
        # Skip initial repo import / bulk migration commits (>20 movies added at once)
        if cur_ts and 0 < len(batch) <= 20:
            for name in batch:
                added.setdefault(name, cur_ts)

    for line in out.splitlines():
        line = line.strip()
        if line.startswith("TS:"):
            flush()
            batch.clear()
            cur_ts = int(line[3:]) * 1000
        elif line.startswith("movies/") and line.endswith(".json") and cur_ts:
            batch.append(Path(line).name)
    flush()
    return added


def main() -> None:
    added_map = get_added_timestamps()
    movies = []
    for path in sorted(MOVIES_DIR.glob("*.json")):
        with path.open("r", encoding="utf-8-sig") as f:
            data = json.load(f)
        if not data.get("movie_slug") or not isinstance(data.get("songs"), list):
            raise ValueError(f"Invalid movie schema in {path.name}")
        if not data.get("added_at") and path.name in added_map:
            data["added_at"] = added_map[path.name]
        movies.append(data)

    bundle = {
        "version": 1,
        "count": len(movies),
        "movies": movies,
    }
    OUT_FILE.write_text(
        json.dumps(bundle, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    index_movies = []
    for m in movies:
        entry = {
            "movie": m.get("movie", ""),
            "movie_slug": m.get("movie_slug", ""),
            "year": m.get("year", 0),
            "music_director": m.get("music_director", ""),
            "languages": m.get("languages", []),
            "song_count": len(m.get("songs", [])),
            "phone_cover_url": (m.get("artwork") or {}).get("phone_cover_url", ""),
        }
        if m.get("tmdb_id"):
            entry["tmdb_id"] = m["tmdb_id"]
        if m.get("added_at"):
            entry["added_at"] = m["added_at"]
        index_movies.append(entry)

    index_bundle = {
        "version": 1,
        "count": len(index_movies),
        "movies": index_movies,
    }
    INDEX_FILE.write_text(
        json.dumps(index_bundle, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    print(f"Built {OUT_FILE.name}: {len(movies)} movies, {OUT_FILE.stat().st_size} bytes")
    print(f"Built {INDEX_FILE.name}: {len(index_movies)} movies, {INDEX_FILE.stat().st_size} bytes")


if __name__ == "__main__":
    main()
