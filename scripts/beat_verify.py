#!/usr/bin/env python3
"""Verify New Movie Request issues via 3x10s beat correlation + auto-align, then write movies/<slug>.json."""

import base64
import json
import math
import os
import re
import struct
import subprocess
import sys
import tempfile
import time
import urllib.parse
import urllib.request
from pathlib import Path

from Crypto.Cipher import DES
from validate_pr import validate_movie

ROOT = Path(__file__).resolve().parent.parent
MOVIES_DIR = ROOT / "movies"
SAMPLE_RATE = 100
SEGMENT_SEC = 10
APPROVE_THRESHOLD = 65
WEB_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"


def extract_json_block(body: str) -> dict:
    m = re.search(r"```json\s*(\{.*?\})\s*```", body, re.DOTALL)
    if not m:
        raise ValueError("No ```json ... ``` block found in issue body")
    return json.loads(m.group(1))


def get_visitor_data() -> str:
    try:
        req = urllib.request.Request(
            "https://music.youtube.com/",
            headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"},
        )
        html = urllib.request.urlopen(req, timeout=8).read().decode("utf-8", "ignore")
        m = re.search(r'"VISITOR_DATA":"([^"]+)"', html)
        return m.group(1) if m else ""
    except Exception:
        return ""


def resolve_jiosaavn_url(jio_id: str) -> tuple[str, str] | None:
    pid = jio_id.strip().removeprefix("jio_")
    if not pid:
        return None
    try:
        api = f"https://www.jiosaavn.com/api.php?__call=song.getDetails&cc=in&_marker=0&_format=json&pids={urllib.parse.quote(pid)}"
        req = urllib.request.Request(api, headers={"User-Agent": WEB_UA})
        data = json.loads(urllib.request.urlopen(req, timeout=10).read().decode("utf-8", "ignore"))
        info = data.get(pid) or (next(iter(data.values())) if isinstance(data, dict) and data else None)
        if not isinstance(info, dict):
            return None
        enc = str(info.get("encrypted_media_url") or "").strip()
        if enc:
            cipher = DES.new(b"38346591", DES.MODE_ECB)
            dec = cipher.decrypt(base64.b64decode(enc))
            pad = dec[-1]
            if 1 <= pad <= 8:
                dec = dec[:-pad]
            url = dec.decode("utf-8", "ignore").replace("_96.mp4", "_160.mp4")
            if url.startswith("http"):
                return url, WEB_UA
        prev = str(info.get("media_preview_url") or "").strip()
        if prev.startswith("http"):
            return prev, WEB_UA
    except Exception:
        pass
    return None


def resolve_audio_url(yt_id: str, visitor_data: str) -> tuple[str, str] | None:
    if not yt_id:
        return None
    if visitor_data:
        try:
            payload = json.dumps({
                "videoId": yt_id,
                "context": {
                    "client": {
                        "clientName": "VISIONOS",
                        "clientVersion": "1.02",
                        "osName": "visionOS",
                        "osVersion": "26.5.23O471",
                        "deviceMake": "Apple",
                        "deviceModel": "RealityDevice17,1",
                        "visitorData": visitor_data,
                        "hl": "en",
                        "gl": "IN",
                    }
                },
            }).encode("utf-8")
            req = urllib.request.Request(
                "https://music.youtube.com/youtubei/v1/player?prettyPrint=false",
                data=payload,
                headers={
                    "Content-Type": "application/json",
                    "User-Agent": WEB_UA,
                    "X-YouTube-Client-Name": "101",
                    "X-YouTube-Client-Version": "1.02",
                    "X-Goog-Visitor-Id": visitor_data,
                },
            )
            data = json.loads(urllib.request.urlopen(req, timeout=8).read().decode("utf-8"))
            fmts = data.get("streamingData", {}).get("adaptiveFormats", [])
            audio_fmts = [f for f in fmts if str(f.get("mimeType", "")).startswith("audio/") and str(f.get("url", "")).startswith("http")]
            if audio_fmts:
                audio_fmts.sort(key=lambda f: ("mp4" in f.get("mimeType", ""), int(f.get("bitrate", 0))), reverse=True)
                return audio_fmts[0]["url"], WEB_UA
        except Exception:
            pass

    for watch in (f"https://music.youtube.com/watch?v={yt_id}", f"https://www.youtube.com/watch?v={yt_id}"):
        try:
            out = subprocess.check_output(
                [
                    "yt-dlp",
                    "-f", "bestaudio",
                    "--no-playlist",
                    "--no-warnings",
                    "--extractor-args", "youtube:player_client=web,android_vr",
                    "-g",
                    watch,
                ],
                stderr=subprocess.DEVNULL,
                timeout=30,
            ).decode("utf-8", "ignore")
            url = next((ln.strip() for ln in out.splitlines() if ln.strip().startswith("http")), "")
            if url:
                return url, WEB_UA
        except Exception:
            pass
    return None


def pick_segment_starts(duration_sec: int, attempt: int = 0) -> list[int]:
    usable_start = 10
    usable_end = max(usable_start + 10, duration_sec - 10 - SEGMENT_SEC)
    span = max(1, usable_end - usable_start)
    fracs = (0.20, 0.50, 0.78) if attempt % 2 == 0 else (0.08, 0.36, 0.65)
    return list(dict.fromkeys(max(usable_start, min(usable_end, round(usable_start + span * f))) for f in fracs))


def extract_envelope(audio_url: str, ua: str, start_sec: int, seg_sec: int = SEGMENT_SEC) -> list[float] | None:
    filters = [
        f"pan=mono|c0=c0-c1,highpass=f=60,lowpass=f=1800,aresample={SAMPLE_RATE}",
        f"pan=mono|c0=0.5*c0+0.5*c1,highpass=f=60,lowpass=f=1800,aresample={SAMPLE_RATE}",
    ]
    for flt in filters:
        try:
            pcm = subprocess.check_output(
                [
                    "ffmpeg", "-hide_banner", "-loglevel", "error",
                    "-user_agent", ua,
                    "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "2",
                    "-ss", str(start_sec), "-t", str(seg_sec),
                    "-i", audio_url, "-vn", "-af", flt,
                    "-f", "s16le", "-acodec", "pcm_s16le", "pipe:1",
                ],
                stderr=subprocess.DEVNULL,
                timeout=45,
            )
            if len(pcm) >= 400:
                cnt = len(pcm) // 2
                raw = [s / 32768.0 for s in struct.unpack(f"<{cnt}h", pcm[: cnt * 2])]
                env = [0.0] + [abs(raw[i] - raw[i - 1]) for i in range(1, cnt)]
                smooth = [sum(env[max(0, i - 2) : min(cnt, i + 3)]) / min(5, min(cnt, i + 3) - max(0, i - 2)) for i in range(cnt)]
                if sum(smooth) > 1e-3:
                    return smooth
        except Exception:
            pass
    return None


def sliding_corr_best(a: list[float], b: list[float], max_lag: int = 250, step: int = 2) -> tuple[float, int]:
    n = min(len(a), len(b))
    if n < 100:
        return 0.0, 0
    best = 0.0
    best_lag = 0
    for lag in range(-max_lag, max_lag + 1, step):
        start = max(0, -lag)
        end = min(n, n - lag)
        if end - start < 100:
            continue
        cnt = end - start
        mean_a = sum(a[i] for i in range(start, end)) / cnt
        mean_b = sum(b[i + lag] for i in range(start, end)) / cnt
        num = den_a = den_b = 0.0
        for i in range(start, end):
            da = a[i] - mean_a
            db = b[i + lag] - mean_b
            num += da * db
            den_a += da * da
            den_b += db * db
        den = math.sqrt(den_a * den_b)
        if den > 1e-9:
            c = max(0.0, min(1.0, num / den))
            if c > best:
                best = c
                best_lag = lag
    return best, best_lag


def sliding_corr(a: list[float], b: list[float], max_lag: int = 250) -> float:
    return sliding_corr_best(a, b, max_lag=max_lag, step=2)[0]


def verify_movie_beats(payload: dict) -> tuple[bool, list[str]]:
    songs = payload.get("songs") or []
    vd = get_visitor_data()
    fp_cache: dict[str, list[list[float]]] = {}
    url_cache: dict[str, tuple[str, str]] = {}
    report: list[str] = []
    all_ok = True

    def resolve_ver_url(ver: dict) -> tuple[str, str] | None:
        jio_id = str(ver.get("id") or "").strip()
        yt_id = str(ver.get("yt_id") or "").strip()
        key_id = jio_id or yt_id
        if not key_id:
            return None
        if key_id not in url_cache:
            resolved = resolve_jiosaavn_url(jio_id) if jio_id else None
            if not resolved and yt_id:
                resolved = resolve_audio_url(yt_id, vd)
            if not resolved:
                return None
            url_cache[key_id] = resolved
        return url_cache[key_id]

    def get_fp(ver: dict, starts: list[int]) -> list[list[float]] | None:
        jio_id = str(ver.get("id") or "").strip()
        yt_id = str(ver.get("yt_id") or "").strip()
        key_id = jio_id or yt_id
        if not key_id:
            return None
        ck = f"{key_id}_{starts}"
        if ck in fp_cache:
            return fp_cache[ck]
        res_pair = resolve_ver_url(ver)
        if not res_pair:
            return None
        u, ua = res_pair
        envs = [extract_envelope(u, ua, st) for st in starts]
        if any(e is None for e in envs) and yt_id:
            # Fallback via yt-dlp temp file
            with tempfile.NamedTemporaryFile(suffix=".m4a", delete=False) as tf:
                tmp = tf.name
            try:
                subprocess.check_call(
                    [
                        "yt-dlp",
                        "-f", "bestaudio",
                        "--no-playlist",
                        "--no-warnings",
                        "--extractor-args", "youtube:player_client=web,android_vr",
                        "-q",
                        "-o", tmp,
                        "--force-overwrites",
                        f"https://www.youtube.com/watch?v={yt_id}",
                    ],
                    timeout=45,
                )
                envs = [extract_envelope(tmp, WEB_UA, st) for st in starts]
            except Exception:
                pass
            finally:
                Path(tmp).unlink(missing_ok=True)
        if any(e is None for e in envs):
            return None
        fp_cache[ck] = [e for e in envs if e is not None]
        return fp_cache[ck]

    for s in songs:
        vers = s.get("versions") or {}
        langs = list(vers.keys())
        if len(langs) < 2:
            continue
        ref_lang = langs[0]
        ref_v = vers[ref_lang]
        dur = int(ref_v.get("duration_sec") or s.get("approx_duration_sec") or 120)
        starts = pick_segment_starts(dur, 0)
        fp_a = get_fp(ref_v, starts)
        for lang in langs[1:]:
            tgt_v = vers[lang]
            tgt_dur = int(tgt_v.get("duration_sec") or dur)
            dur_diff = abs(int(ref_v.get("duration_sec") or dur) - tgt_dur)
            if dur_diff > 60:
                all_ok = False
                report.append(f"FAIL {s.get('canonical_title')} [{lang}]: duration diff {dur_diff}s")
                continue
            offset_sec = 0.0
            if dur_diff > 10:
                win_len = max(25, min(60, min(dur, tgt_dur) - 20))
                start_a = max(10, dur // 2 - win_len // 2)
                start_b = max(10, tgt_dur // 2 - win_len // 2)
                url_a = resolve_ver_url(ref_v)
                url_b = resolve_ver_url(tgt_v)
                env_a = extract_envelope(url_a[0], url_a[1], start_a, win_len) if url_a else None
                env_b = extract_envelope(url_b[0], url_b[1], start_b, win_len) if url_b else None
                if not env_a or not env_b:
                    all_ok = False
                    report.append(f"FAIL {s.get('canonical_title')} [{lang}]: could not extract beat window")
                    continue
                max_l = min(4500, (dur_diff + 15) * SAMPLE_RATE)
                raw, best_lag = sliding_corr_best(env_a, env_b, max_lag=max_l, step=10)
                offset_sec = round((start_b - start_a) + (best_lag / SAMPLE_RATE), 1)
            else:
                fp_b = get_fp(tgt_v, starts)
                if not fp_a or not fp_b:
                    all_ok = False
                    report.append(f"FAIL {s.get('canonical_title')} [{lang}]: could not extract beat segments")
                    continue
                pairs = [sliding_corr_best(fp_a[i], fp_b[i]) for i in range(min(len(fp_a), len(fp_b)))]
                scores = [p[0] for p in pairs]
                raw = (sum(scores) / len(scores)) * 0.6 + max(scores) * 0.4
                best_idx = max(range(len(pairs)), key=lambda i: pairs[i][0])
                offset_sec = round(pairs[best_idx][1] / SAMPLE_RATE, 1)
            movie_low = str(patch.get("movie") or "").strip().lower()
            same_movie_album = bool(movie_low) and (
                movie_low in str(ref_v.get("album") or "").lower()
                and movie_low in str(tgt_v.get("album") or "").lower()
            )
            bonus = 12 if dur_diff <= 4 else (5 if dur_diff <= 8 else (0 if same_movie_album or dur_diff <= 60 else -15))
            pct = max(5, min(99, round(raw * 165.0 + bonus)))
            tgt_v["beat_score"] = pct
            if abs(offset_sec) >= 1.0:
                tgt_v["beat_offset_sec"] = offset_sec
                ref_v.setdefault("beat_offset_sec", 0.0)
            if pct < APPROVE_THRESHOLD:
                all_ok = False
                report.append(f"FAIL {s.get('canonical_title')} [{lang}]: {pct}% (offset {offset_sec:+.1f}s)")
            else:
                report.append(f"OK   {s.get('canonical_title')} [{lang}]: {pct}% (offset {offset_sec:+.1f}s)")
    return all_ok, report


def main() -> None:
    body = os.environ.get("ISSUE_BODY", "")
    if not body and len(sys.argv) > 1:
        body = Path(sys.argv[1]).read_text(encoding="utf-8")
    payload = extract_json_block(body)
    if "songs" not in payload:
        print("Not a New Movie Request; skipping beat_verify.py")
        return

    slug = str(payload.get("movie_slug") or "").strip()
    if not re.fullmatch(r"[a-z0-9_]+", slug):
        raise ValueError(f"Invalid movie_slug: {slug}")

    ok, lines = verify_movie_beats(payload)
    print("\n".join(lines))
    if not ok:
        fail_lines = [ln for ln in lines if ln.startswith("FAIL ")]
        pass_lines = [ln for ln in lines if ln.startswith("OK ")]
        compact = " | ".join(ln.removeprefix("FAIL ").strip() for ln in fail_lines)
        report_md = (
            "### ❌ Beat Lab Verification Failed\n\n"
            + "\n".join(f"- **{ln}**" for ln in fail_lines)
            + ("\n\n<details><summary>Passed tracks</summary>\n\n" + "\n".join(f"- {ln}" for ln in pass_lines) + "\n</details>\n" if pass_lines else "")
            + f"\n<!-- BEAT_FAIL: {compact} -->\n"
        )
        (ROOT / "beat_report.txt").write_text(report_md, encoding="utf-8")
        raise RuntimeError("Beat Lab verification failed for one or more tracks.")

    movie_doc = {
        "movie": payload["movie"],
        "movie_slug": slug,
        "year": int(payload.get("year") or 0),
        "music_director": payload.get("music_director", ""),
        "languages": payload.get("languages", []),
        "added_at": int(time.time() * 1000),
        "artwork": payload.get("artwork", {}),
        "songs": payload.get("songs", []),
    }
    out_path = MOVIES_DIR / f"{slug}.json"
    existing_doc = None
    existing_contrib = ""
    if out_path.exists():
        try:
            existing_doc = json.loads(out_path.read_text(encoding="utf-8-sig"))
            existing_contrib = str(existing_doc.get("contributed_by") or "")
        except Exception:
            pass
    if existing_doc:
        if existing_doc.get("added_at"):
            movie_doc["added_at"] = existing_doc["added_at"]
        old_songs = list(existing_doc.get("songs") or [])
        old_by_slug = {str(s.get("slug") or "").strip(): idx for idx, s in enumerate(old_songs)}
        old_by_title = {str(s.get("canonical_title") or "").strip().lower(): idx for idx, s in enumerate(old_songs)}
        used_old: set[int] = set()
        merged_songs = []
        for s in movie_doc.get("songs") or []:
            s_slug = str(s.get("slug") or "").strip()
            s_title = str(s.get("canonical_title") or "").strip().lower()
            old_idx = old_by_slug.get(s_slug)
            if old_idx is None:
                old_idx = old_by_title.get(s_title)
            if old_idx is not None:
                used_old.add(old_idx)
                old_s = old_songs[old_idx]
                merged_vers = dict(old_s.get("versions") or {})
                for lang, ver in (s.get("versions") or {}).items():
                    old_ver = merged_vers.get(lang)
                    if old_ver:
                        new_id = str(ver.get("id") or "").strip()
                        old_id = str(old_ver.get("id") or "").strip()
                        alt_ids = list(dict.fromkeys(
                            x for x in ([*(ver.get("alt_ids") or []), *(old_ver.get("alt_ids") or []), old_id])
                            if x and x != new_id
                        ))
                        if alt_ids:
                            ver["alt_ids"] = alt_ids
                        new_yt = str(ver.get("yt_id") or "").strip()
                        old_yt = str(old_ver.get("yt_id") or "").strip()
                        alt_yts = list(dict.fromkeys(
                            x for x in ([*(ver.get("alt_yt_ids") or []), *(old_ver.get("alt_yt_ids") or []), old_yt])
                            if x and x != new_yt
                        ))
                        if alt_yts:
                            ver["alt_yt_ids"] = alt_yts
                    merged_vers[lang] = ver
                s["versions"] = merged_vers
            merged_songs.append(s)
        for idx, old_s in enumerate(old_songs):
            if idx not in used_old:
                merged_songs.append(old_s)
        movie_doc["songs"] = merged_songs
        movie_doc["languages"] = list(dict.fromkeys([*(existing_doc.get("languages") or []), *(movie_doc.get("languages") or [])]))
    raw_contrib = [existing_contrib, str(payload.get("contributed_by") or ""), os.environ.get("ISSUE_AUTHOR", "")]
    merged_contrib = list(dict.fromkeys(
        u.strip().lstrip("@")
        for chunk in raw_contrib
        for u in chunk.split(",")
        if u.strip().lstrip("@")
    ))
    if merged_contrib:
        movie_doc["contributed_by"] = ",".join(merged_contrib)

    out_path.write_text(json.dumps(movie_doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    validate_movie(out_path)
    print(f"Verified & wrote {out_path.name}")


if __name__ == "__main__":
    main()
