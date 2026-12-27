#!/usr/bin/env python3
"""Resumable batch indexer for compact song beat fingerprints + cross-DB auto-adjust check."""

import argparse
import base64
import json
import sys
from pathlib import Path

from beat_verify import (
    extract_envelope,
    get_visitor_data,
    pick_segment_starts,
    resolve_audio_url,
    resolve_jiosaavn_url,
    sliding_corr,
)

ROOT = Path(__file__).resolve().parent.parent
MOVIES_DIR = ROOT / "movies"
FP_FILE = ROOT / "fingerprints.json"


def encode_fp(envs: list[list[float]]) -> list[str]:
    """Downsample 100Hz->25Hz and quantize to uint8 base64 (~330 chars/segment)."""
    out: list[str] = []
    for env in envs:
        ds = [sum(env[i : i + 4]) / max(1, len(env[i : i + 4])) for i in range(0, len(env), 4)]
        mx = max(ds) or 1.0
        q = bytes(max(0, min(255, round((v / mx) * 255))) for v in ds)
        out.append(base64.b64encode(q).decode("ascii"))
    return out


def decode_fp(segs: list[str]) -> list[list[float]]:
    out: list[list[float]] = []
    for s in segs:
        raw = base64.b64decode(s)
        out.append([b / 255.0 for b in raw])
    return out


def score_fps(fp_a: list[list[float]], fp_b: list[list[float]], dur_a: int, dur_b: int) -> int:
    scores = [sliding_corr(fp_a[i], fp_b[i], max_lag=65) for i in range(min(len(fp_a), len(fp_b)))]
    if not scores:
        return 0
    raw = (sum(scores) / len(scores)) * 0.6 + max(scores) * 0.4
    dur_diff = abs(dur_a - dur_b)
    bonus = 12 if dur_diff <= 4 else (5 if dur_diff <= 8 else -15)
    return max(5, min(99, round(raw * 165.0 + bonus)))


def load_fps() -> dict:
    if FP_FILE.exists():
        try:
            return json.loads(FP_FILE.read_text(encoding="utf-8"))
        except Exception:
            pass
    return {"version": 1, "tracks": {}}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--batch-size", type=int, default=120)
    ap.add_argument("--check-adjust", action="store_true")
    args = ap.parse_args()

    db = load_fps()
    tracks: dict = db.setdefault("tracks", {})
    vd = get_visitor_data()

    processed = 0
    total_songs = 0
    for path in sorted(MOVIES_DIR.glob("*.json")):
        m = json.loads(path.read_text(encoding="utf-8-sig"))
        m_slug = m.get("movie_slug") or path.stem
        for s in m.get("songs") or []:
            total_songs += 1
            s_slug = s.get("slug") or ""
            vers = s.get("versions") or {}
            if not vers:
                continue
            # Index primary (first) language version as the canonical song fingerprint
            ref_lang = next(iter(vers.keys()))
            ver = vers[ref_lang]
            key = f"{m_slug}/{s_slug}"
            jio_id = str(ver.get("id") or "").strip()
            yt_id = str(ver.get("yt_id") or "").strip()
            existing = tracks.get(key)
            if existing and existing.get("id") == jio_id and existing.get("yt_id") == yt_id and existing.get("fp"):
                continue
            if processed >= args.batch_size:
                continue

            dur = int(ver.get("duration_sec") or s.get("approx_duration_sec") or 120)
            starts = pick_segment_starts(dur, 0)
            resolved = resolve_jiosaavn_url(jio_id) if jio_id else None
            if not resolved and yt_id:
                resolved = resolve_audio_url(yt_id, vd)
            if not resolved:
                tracks[key] = {"movie": m.get("movie", ""), "title": s.get("canonical_title", ""), "lang": ref_lang, "id": jio_id, "yt_id": yt_id, "dur": dur, "fp": []}
                processed += 1
                continue
            u, ua = resolved
            envs = [extract_envelope(u, ua, st) for st in starts]
            if any(e is None for e in envs):
                tracks[key] = {"movie": m.get("movie", ""), "title": s.get("canonical_title", ""), "lang": ref_lang, "id": jio_id, "yt_id": yt_id, "dur": dur, "fp": []}
            else:
                tracks[key] = {
                    "movie": m.get("movie", ""),
                    "title": s.get("canonical_title", ""),
                    "lang": ref_lang,
                    "id": jio_id,
                    "yt_id": yt_id,
                    "dur": dur,
                    "fp": encode_fp([e for e in envs if e is not None]),
                }
            processed += 1
            print(f"[{processed}/{args.batch_size}] Indexed {key} ({len(tracks[key]['fp'])} segs)")

    FP_FILE.write_text(json.dumps(db, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    done_cnt = sum(1 for v in tracks.values() if v.get("fp"))
    remaining = max(0, total_songs - len(tracks))
    print(f"Saved {FP_FILE.name}: {done_cnt}/{total_songs} songs fingerprinted (+{processed} this run, {remaining} remaining)")
    if processed > 0 and remaining > 0:
        Path(ROOT / ".more_fp_batches").write_text(str(remaining), encoding="utf-8")
    else:
        (ROOT / ".more_fp_batches").unlink(missing_ok=True)

    if args.check_adjust:
        print("\n--- Auto-Adjust / Duplicate Fingerprint Check ---")
        valid = [(k, v, decode_fp(v["fp"])) for k, v in tracks.items() if v.get("fp")]
        matches = []
        for i in range(len(valid)):
            k1, v1, fp1 = valid[i]
            for j in range(i + 1, len(valid)):
                k2, v2, fp2 = valid[j]
                if abs(int(v1.get("dur") or 0) - int(v2.get("dur") or 0)) > 8:
                    continue
                pct = score_fps(fp1, fp2, int(v1.get("dur") or 120), int(v2.get("dur") or 120))
                if pct >= 78:
                    matches.append((pct, k1, v1.get("title", ""), k2, v2.get("title", "")))
        matches.sort(reverse=True)
        print(f"Found {len(matches)} high-similarity (>=78%) pairs:")
        for pct, k1, t1, k2, t2 in matches[:50]:
            print(f"  {pct}% : {k1} ({t1})  <-->  {k2} ({t2})")


if __name__ == "__main__":
    main()
