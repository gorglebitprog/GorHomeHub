import ipaddress
import socket
import subprocess


def _is_tailscale(ip: str) -> bool:
    try:
        addr = ipaddress.ip_address(ip)
    except ValueError:
        return False
    return addr in ipaddress.ip_network("100.64.0.0/10")


def tailscale_ipv4() -> str | None:
    try:
        raw = subprocess.check_output(
            ["tailscale", "ip", "-4"],
            timeout=2,
            text=True,
            stderr=subprocess.DEVNULL,
        )
        ip = raw.strip().split()[0]
        if _is_tailscale(ip):
            return ip
    except (OSError, subprocess.SubprocessError):
        pass

    try:
        hostname = socket.gethostname()
        for info in socket.getaddrinfo(hostname, None, socket.AF_INET):
            ip = info[4][0]
            if _is_tailscale(ip):
                return ip
    except OSError:
        return None
    return None
