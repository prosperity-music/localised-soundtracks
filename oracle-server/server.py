#!/usr/bin/env python3
"""Lightweight zero-dependency API server for Localised Soundtrack on Oracle VM."""

import http.client
import json
import os
import socket
import time
import urllib.parse
import urllib.request
from collections import defaultdict, deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Lock

ENV_FILE = Path("/opt/soundtrack/.env")
if ENV_FILE.exists():
    for line in ENV_FILE.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))

TMDB_KEY = os.environ.get("TMDB_API_KEY", "").strip()
GH_CLIENT_ID = os.environ.get("GITHUB_CLIENT_ID", "").strip()
GH_CLIENT_SECRET = os.environ.get("GITHUB_CLIENT_SECRET", "").strip()
ALLOWED_PROXY_HOSTS = {"www.jiosaavn.com", "music.youtube.com"}
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

RATE_LIMIT_MAX = 25
RATE_LIMIT_WINDOW_SEC = 60.0
CACHE_TTL_SEC = 900.0
MAX_CACHE_ENTRIES = 500
_rate_lock = Lock()
_ip_hits: dict[str, deque[float]] = defaultdict(deque)
_cache_lock = Lock()
_cache: dict[str, tuple[float, object]] = {}


# Force IPv4 so Oracle VM (no IPv6 egress) never stalls on IPv6 DNS results
_orig_getaddrinfo = socket.getaddrinfo
def _ipv4_getaddrinfo(host, port, family=0, type=0, proto=0, flags=0):
    return _orig_getaddrinfo(host, port, socket.AF_INET, type, proto, flags)
socket.getaddrinfo = _ipv4_getaddrinfo


def check_rate_limit(ip: str) -> bool:
    now = time.monotonic()
    with _rate_lock:
        dq = _ip_hits[ip]
        while dq and (now - dq[0]) > RATE_LIMIT_WINDOW_SEC:
            dq.popleft()
        if len(dq) >= RATE_LIMIT_MAX:
            return False
        dq.append(now)
        return True


def cache_get(key: str):
    now = time.monotonic()
    with _cache_lock:
        entry = _cache.get(key)
        if entry and (now - entry[0]) < CACHE_TTL_SEC:
            return entry[1]
        if entry:
            _cache.pop(key, None)
        return None


def cache_set(key: str, val: object) -> None:
    now = time.monotonic()
    with _cache_lock:
        if len(_cache) >= MAX_CACHE_ENTRIES:
            oldest = min(_cache.items(), key=lambda kv: kv[1][0])[0]
            _cache.pop(oldest, None)
        _cache[key] = (now, val)


def safe_err(err: Exception) -> str:
    msg = str(err) or type(err).__name__
    return msg.replace(TMDB_KEY, "***") if TMDB_KEY else msg


def tmdb_get(path: str) -> dict:
    if not TMDB_KEY:
        raise RuntimeError("TMDB_API_KEY not configured on server")
    sep = "&" if "?" in path else "?"
    url = f"https://api.themoviedb.org/3{path}{sep}api_key={urllib.parse.quote(TMDB_KEY)}"
    last_err: Exception | None = None
    for _ in range(3):
        try:
            req = urllib.request.Request(url, headers={"Accept": "application/json", "User-Agent": UA, "Connection": "close"})
            with urllib.request.urlopen(req, timeout=8) as res:
                return json.loads(res.read().decode("utf-8"))
        except Exception as e:
            last_err = e
            time.sleep(0.15)
    raise last_err  # type: ignore[misc]


class Handler(BaseHTTPRequestHandler):
    def _cors_headers(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")

    def _send_json(self, code: int, payload: object) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self._cors_headers()
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._cors_headers()
        self.end_headers()

    def _client_ip(self) -> str:
        xff = self.headers.get("X-Forwarded-For", "").split(",")[0].strip()
        return xff or self.client_address[0]

    def do_GET(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        qs = urllib.parse.parse_qs(parsed.query)

        if parsed.path in ("/", "/health"):
            self._send_json(200, {"ok": True, "tmdb": bool(TMDB_KEY)})
            return

        if not check_rate_limit(self._client_ip()):
            self._send_json(429, {"error": "Rate limit exceeded. Please wait a minute."})
            return

        if parsed.path == "/tmdb/search":
            q = (qs.get("q") or [""])[0].strip()
            if len(q) < 2 or len(q) > 100:
                self._send_json(200, {"results": []})
                return
            ck = f"search:{q.lower()}"
            cached = cache_get(ck)
            if cached is not None:
                self._send_json(200, cached)
                return
            try:
                data = tmdb_get(f"/search/movie?query={urllib.parse.quote(q)}&include_adult=false")
                out = []
                for m in (data.get("results") or [])[:15]:
                    rel = str(m.get("release_date") or "")
                    yr = int(rel[:4]) if len(rel) >= 4 and rel[:4].isdigit() else None
                    pp = m.get("poster_path")
                    bp = m.get("backdrop_path")
                    out.append({
                        "tmdb_id": m.get("id"),
                        "title": m.get("title") or m.get("original_title") or "",
                        "year": yr,
                        "lang": m.get("original_language") or "",
                        "poster_url": f"https://image.tmdb.org/t/p/w500{pp}" if pp else "",
                        "backdrop_url": f"https://image.tmdb.org/t/p/w780{bp}" if bp else "",
                    })
                payload = {"results": out}
                cache_set(ck, payload)
                self._send_json(200, payload)
            except Exception as e:
                self._send_json(500, {"error": safe_err(e)})
            return

        if parsed.path.startswith("/tmdb/movie/"):
            mid = parsed.path.removeprefix("/tmdb/movie/").strip("/")
            if not mid.isdigit():
                self._send_json(400, {"error": "Invalid TMDB id"})
                return
            ck = f"movie:{mid}"
            nocache = (qs.get("nocache") or ["0"])[0] == "1"
            cached = None if nocache else cache_get(ck)
            if cached is not None:
                self._send_json(200, cached)
                return
            try:
                m = tmdb_get(f"/movie/{mid}?append_to_response=credits")
                imgs = tmdb_get(f"/movie/{mid}/images")
                rel = str(m.get("release_date") or "")
                yr = int(rel[:4]) if len(rel) >= 4 and rel[:4].isdigit() else None
                crew = (m.get("credits") or {}).get("crew") or []
                composers = [c.get("name") for c in crew if c.get("job") in ("Original Music Composer", "Music") and c.get("name")]
                posters = [f"https://image.tmdb.org/t/p/original{p['file_path']}" for p in (imgs.get("posters") or []) if p.get("file_path")]
                backdrops = [f"https://image.tmdb.org/t/p/original{b['file_path']}" for b in (imgs.get("backdrops") or []) if b.get("file_path")]
                payload = {
                    "tmdb_id": m.get("id"),
                    "title": m.get("title") or m.get("original_title") or "",
                    "year": yr,
                    "music_director": ", ".join(dict.fromkeys(composers)),
                    "posters": posters,
                    "backdrops": backdrops,
                }
                cache_set(ck, payload)
                self._send_json(200, payload)
            except Exception as e:
                self._send_json(500, {"error": safe_err(e)})
            return

        if parsed.path == "/proxy":
            self._handle_proxy((qs.get("url") or [""])[0], b"")
            return

        self._send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        if not check_rate_limit(self._client_ip()):
            self._send_json(429, {"error": "Rate limit exceeded. Please wait a minute."})
            return
        parsed = urllib.parse.urlparse(self.path)
        qs = urllib.parse.parse_qs(parsed.query)
        if parsed.path == "/proxy":
            ln = int(self.headers.get("Content-Length") or "0")
            if ln > 65536:
                self._send_json(413, {"error": "Payload too large"})
                return
            body = self.rfile.read(ln) if ln > 0 else b""
            self._handle_proxy((qs.get("url") or [""])[0], body)
            return
        self._send_json(404, {"error": "Not found"})

    def _handle_proxy(self, target: str, body: bytes) -> None:
        u = urllib.parse.urlparse(target)
        if u.hostname not in ALLOWED_PROXY_HOSTS:
            self._send_json(403, {"error": "Host not allowed"})
            return
        headers = {
            "User-Agent": UA,
            "Content-Type": self.headers.get("Content-Type") or "application/json",
        }
        if u.hostname == "music.youtube.com":
            headers["Origin"] = "https://music.youtube.com"
            headers["Referer"] = "https://music.youtube.com/"
            headers["X-YouTube-Client-Name"] = "67"
            headers["X-YouTube-Client-Version"] = "1.20260707.12.00"
        req = urllib.request.Request(target, data=(body if body else None), headers=headers, method=self.command)
        try:
            with urllib.request.urlopen(req, timeout=20) as res:
                raw = res.read()
                self.send_response(res.status)
                self._cors_headers()
                self.send_header("Content-Type", res.headers.get("Content-Type") or "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)
        except urllib.error.HTTPError as e:
            raw = e.read()
            self.send_response(e.code)
            self._cors_headers()
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)
        except Exception as e:
            self._send_json(502, {"error": str(e)})


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "8080"))
    print(f"Soundtrack Oracle API listening on 0.0.0.0:{port}")
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
