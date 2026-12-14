import base64
import json
import urllib.error
import urllib.parse
import urllib.request
from http.cookiejar import CookieJar

from app.hotspot import HotspotHost, normalize_mac, normalize_router_url


def fetch_hotspot_hosts(base_url: str, login: str, password: str, timeout: float = 4.0) -> list[HotspotHost]:
    base = normalize_router_url(base_url)
    if not base:
        raise RuntimeError("Не задан адрес роутера")
    jar = CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    _warm_session(opener, base, timeout)

    auth = _get_json(opener, f"{base}/goform/getHomePageInfo?random=1&modules=loginAuth", timeout) or {}
    login_auth = auth.get("loginAuth") if isinstance(auth, dict) else {}
    needs_password = str((login_auth or {}).get("hasLoginPwd") or "").lower() == "true"
    if needs_password:
        if not password.strip():
            raise RuntimeError("У Tenda включён пароль админки. Укажите его в Настройках.")
        _login(opener, base, login.strip() or "admin", password, timeout)

    payload = _get_json(
        opener,
        f"{base}/goform/getNAT?random=1&modules={urllib.parse.quote('onlineList,macFilter,localhost')}",
        timeout,
    )
    if not isinstance(payload, dict) or not payload.get("onlineList"):
        payload = _get_json(opener, f"{base}/goform/getQos?random=1&modules=onlineList", timeout)
    if not isinstance(payload, dict):
        raise RuntimeError("Tenda не отдал список устройств. Проверьте адрес роутера.")

    hosts_raw = payload.get("onlineList") or []
    if isinstance(hosts_raw, dict):
        hosts_raw = [hosts_raw]
    hosts: list[HotspotHost] = []
    for item in hosts_raw:
        if not isinstance(item, dict):
            continue
        mac = normalize_mac(str(item.get("qosListMac") or item.get("mac") or ""))
        if not mac:
            continue
        # onlineList — текущие клиенты; qosListAccess это доступ в интернет, не «в сети».
        active = True
        name = str(item.get("qosListRemark") or item.get("qosListHostname") or item.get("hostname") or mac)
        ip = str(item.get("qosListIP") or item.get("ip") or "")
        hosts.append(HotspotHost(mac=mac, name=name, ip=ip, active=active))
    return hosts


def looks_like_tenda(base_url: str, timeout: float = 3.0) -> bool:
    base = normalize_router_url(base_url)
    if not base:
        return False
    opener = urllib.request.build_opener()
    payload = _get_json(opener, f"{base}/goform/getHomePageInfo?random=1&modules=loginAuth", timeout)
    return isinstance(payload, dict) and ("loginAuth" in payload or "productInfo" in payload)


def _login(opener: urllib.request.OpenerDirector, base: str, username: str, password: str, timeout: float) -> None:
    encoded = base64.b64encode(password.encode("utf-8")).decode("ascii")
    body = urllib.parse.urlencode({"username": username, "password": encoded}).encode("utf-8")
    req = urllib.request.Request(
        f"{base}/login/Auth",
        data=body,
        method="POST",
        headers={"Content-Type": "application/x-www-form-urlencoded"},
    )
    try:
        opener.open(req, timeout=timeout)
    except urllib.error.HTTPError as err:
        err.read()
        raise RuntimeError("Не удалось войти в админку Tenda") from err


def _warm_session(opener: urllib.request.OpenerDirector, base: str, timeout: float) -> None:
    try:
        opener.open(urllib.request.Request(f"{base}/index.html"), timeout=timeout)
    except (urllib.error.HTTPError, OSError):
        pass


def _get_json(opener: urllib.request.OpenerDirector, url: str, timeout: float) -> dict | list | None:
    req = urllib.request.Request(
        url,
        headers={
            "Referer": url.split("/goform/", 1)[0] + "/index.html" if "/goform/" in url else url,
            "User-Agent": "Mozilla/5.0",
        },
    )
    try:
        with opener.open(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", "replace").strip()
    except urllib.error.HTTPError as err:
        err.read()
        return None
    except OSError:
        return None
    if not raw:
        return None
    try:
        return json.loads(raw)
    except json.JSONDecodeError:
        return None
