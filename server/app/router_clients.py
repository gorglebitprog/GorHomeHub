import urllib.error
import urllib.request

from app.hotspot import HotspotHost, normalize_router_url
from app import keenetic, tenda


def fetch_hotspot_hosts(base_url: str, login: str, password: str, kind: str = "auto") -> list[HotspotHost]:
    base = normalize_router_url(base_url)
    if not base:
        raise RuntimeError("Не задан адрес роутера")
    resolved = (kind or "auto").strip().lower()
    if resolved == "auto":
        resolved = detect_kind(base)
    if resolved == "tenda":
        return tenda.fetch_hotspot_hosts(base, login, password)
    if resolved == "keenetic":
        return keenetic.fetch_hotspot_hosts(base, login, password)
    raise RuntimeError(f"Неизвестный тип роутера: {kind}")


def detect_kind(base_url: str, timeout: float = 3.0) -> str:
    base = normalize_router_url(base_url)
    if tenda.looks_like_tenda(base, timeout=timeout):
        return "tenda"
    if _looks_like_keenetic(base, timeout=timeout):
        return "keenetic"
    raise RuntimeError(
        "Не удалось понять тип роутера. Выберите Tenda или Keenetic вручную и проверьте адрес."
    )


def _looks_like_keenetic(base: str, timeout: float) -> bool:
    req = urllib.request.Request(f"{base}/auth", method="GET")
    try:
        urllib.request.urlopen(req, timeout=timeout)
        return False
    except urllib.error.HTTPError as err:
        challenge = err.headers.get("X-NDM-Challenge") or ""
        realm = (err.headers.get("X-NDM-Realm") or "").lower()
        err.read()
        return bool(challenge) or "keenetic" in realm
    except OSError:
        return False
