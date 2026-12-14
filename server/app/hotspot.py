from dataclasses import dataclass
from urllib.parse import urlparse, urlunparse


@dataclass
class HotspotHost:
    mac: str
    name: str
    ip: str
    active: bool


def normalize_mac(mac: str | None) -> str:
    if not mac:
        return ""
    hex_chars = "".join(ch for ch in mac.lower() if ch in "0123456789abcdef")
    if len(hex_chars) != 12:
        return ""
    return ":".join(hex_chars[i : i + 2] for i in range(0, 12, 2))


def normalize_router_url(url: str) -> str:
    raw = (url or "").strip()
    if not raw:
        return ""
    if "://" not in raw:
        raw = "http://" + raw
    parsed = urlparse(raw)
    path = parsed.path or ""
    for suffix in ("/index.html", "/login.html", "/index.htm", "/login.htm"):
        if path.lower().endswith(suffix):
            path = path[: -len(suffix)]
            break
    if path in ("/", ""):
        path = ""
    return urlunparse((parsed.scheme, parsed.netloc, path, "", "", "")).rstrip("/")
