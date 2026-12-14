import hashlib
import json
import urllib.error
import urllib.request
from http.cookiejar import CookieJar

from app.hotspot import HotspotHost, normalize_mac, normalize_router_url


def _md5(text: str) -> str:
    return hashlib.md5(text.encode("utf-8")).hexdigest()


def _sha256(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def fetch_hotspot_hosts(base_url: str, login: str, password: str, timeout: float = 4.0) -> list[HotspotHost]:
    if not login.strip():
        raise RuntimeError("Для Keenetic нужен логин админки")
    base = normalize_router_url(base_url)
    if not base:
        raise RuntimeError("Не задан адрес роутера")
    jar = CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    auth_req = urllib.request.Request(f"{base}/auth", method="GET")
    challenge = ""
    realm = "Keenetic"
    try:
        opener.open(auth_req, timeout=timeout)
    except urllib.error.HTTPError as err:
        if err.code != 401:
            raise RuntimeError(f"Keenetic auth: HTTP {err.code}") from err
        challenge = err.headers.get("X-NDM-Challenge") or ""
        realm = err.headers.get("X-NDM-Realm") or realm
        www = err.headers.get("WWW-Authenticate") or ""
        if not challenge and "challenge=" in www:
            for part in www.replace(",", " ").split():
                if part.startswith("challenge="):
                    challenge = part.split("=", 1)[1].strip('"')
                if part.startswith("realm="):
                    realm = part.split("=", 1)[1].strip('"')
        err.read()
    if not challenge:
        raise RuntimeError("Keenetic не отдал challenge. Проверьте адрес роутера.")

    digest = _md5(f"{login}:{realm}:{password}")
    key = _sha256(challenge + digest)
    body = json.dumps({"login": login, "password": key}).encode("utf-8")
    post = urllib.request.Request(
        f"{base}/auth",
        data=body,
        method="POST",
        headers={"Content-Type": "application/json"},
    )
    try:
        opener.open(post, timeout=timeout)
    except urllib.error.HTTPError as err:
        err.read()
        raise RuntimeError("Неверный логин или пароль Keenetic") from err

    hotspot_req = urllib.request.Request(f"{base}/rci/show/ip/hotspot")
    try:
        with opener.open(hotspot_req, timeout=timeout) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as err:
        raise RuntimeError(f"Keenetic hotspot: HTTP {err.code}") from err

    hosts_raw = payload.get("host") or payload.get("hosts") or []
    if isinstance(payload, list):
        hosts_raw = payload
    hosts: list[HotspotHost] = []
    if isinstance(hosts_raw, dict):
        hosts_raw = [hosts_raw]
    for item in hosts_raw:
        if not isinstance(item, dict):
            continue
        mac = normalize_mac(str(item.get("mac") or ""))
        if not mac:
            continue
        active = bool(item.get("active") or item.get("link") == "up" or item.get("online"))
        name = str(item.get("name") or item.get("hostname") or mac)
        ip = str(item.get("ip") or "")
        hosts.append(HotspotHost(mac=mac, name=name, ip=ip, active=active))
    return hosts
