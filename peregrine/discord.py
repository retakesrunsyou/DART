"""Send Minecraft activity to the local Discord client over IPC."""

import ipaddress
import json
import os
import re
import socket
import struct
import threading
import time
import uuid
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import quote

from . import DISCORD_APP_ID, NAME

OP_HANDSHAKE, OP_FRAME, OP_CLOSE, OP_PING, OP_PONG = range(5)

_ASSETS = "https://raw.githubusercontent.com/retakesrunsyou/DART/main/assets/discord/"
LOGO = _ASSETS + "dart-client.png?rev=dc"
GAME = _ASSETS + "minecraft.png"
SITE = "https://github.com/retakesrunsyou/DART"
SERVER_ICONS = "https://api.mcstatus.io/v2/icon/"
SHOW_DETAILS_IN_STATUS = 2  # Discord's member list shows the details field.

_PRIVATE_SUFFIXES = (".local", ".lan", ".home", ".internal", ".localhost", ".arpa",
                     ".test", ".invalid", ".example", ".onion")
_HOST_LABEL = re.compile(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
_GAME_MESSAGE = re.compile(
    r"^\[(?:DART Client|Peregrine(?: Client)?|Light Client)\] Playing: (.*)$"
)
_TEXT_LOG_PREFIX = re.compile(r"^\[\d{2}:\d{2}:\d{2}(?:\.\d+)?\] \[[^\]]+\]:?\s+")


def server_address(value: str) -> str:
    """Normalize a Minecraft host and optional port, without doing a network lookup."""
    address = value.strip()
    if not address or len(address) > 260 or any(c.isspace() for c in address) or "%" in address:
        return ""
    port = ""
    if address.startswith("["):
        host, end, tail = address[1:].partition("]")
        if not end or (tail and not tail.startswith(":")):
            return ""
        if tail:
            port = tail[1:]
            if not port:
                return ""
        if ":" not in host:
            return ""
    elif address.count(":") == 1:
        host, port = address.split(":")
        if not port:
            return ""
    else:
        host = address
    if port and (not port.isascii() or not port.isdecimal() or not 1 <= int(port) <= 65535):
        return ""
    try:
        ip = ipaddress.ip_address(host)
        host = f"[{ip.compressed}]" if isinstance(ip, ipaddress.IPv6Address) else str(ip)
    except ValueError:
        try:
            host = host.removesuffix(".").encode("idna").decode("ascii").lower()
        except UnicodeError:
            return ""
        if len(host) > 253 or not all(_HOST_LABEL.fullmatch(label) for label in host.split(".")):
            return ""
    return f"{host}:{int(port)}" if port and int(port) != 25565 else host


def _public_address(address: str) -> str:
    address = server_address(address)
    if not address:
        return ""
    from .servers import split_address
    host, _ = split_address(address)
    try:
        ip = ipaddress.ip_address(host)
        if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped:
            ip = ip.ipv4_mapped
        return address if ip.is_global and not (ip.is_multicast or ip.is_reserved) else ""
    except ValueError:
        # A single label or a numeric string that failed IP parsing is not a public hostname.
        if "." not in host or host.endswith(_PRIVATE_SUFFIXES) or host.rsplit(".", 1)[-1].isdigit():
            return ""
        return address


@dataclass(frozen=True)
class Location:
    mode: str
    address: str = ""


def location_from_log(line: str) -> Location | None:
    """Read stdout from current and older in-game builds, including XML console output."""
    line = line.strip()
    xml_start = "<log4j:Message><![CDATA["
    xml_end = "]]></log4j:Message>"
    if line.startswith(xml_start) and line.endswith(xml_end):
        line = line[len(xml_start):-len(xml_end)]
    line = _TEXT_LOG_PREFIX.sub("", line, count=1).removeprefix("[STDOUT]: ")
    match = _GAME_MESSAGE.fullmatch(line)
    if not match:
        return None
    event, _, rest = match[1].partition("|")
    if event in ("menu", "single") and not rest:
        return Location(event)
    if event == "server":
        return Location("server", server_address(rest.partition("|")[0]))
    return None


# Where Discord puts its socket: normal installs, Flatpak, Snap, and Vesktop.
_SUBDIRS = ["", "app/com.discordapp.Discord", "app/com.discordapp.DiscordCanary",
            "snap.discord", "snap.discord-canary", ".flatpak/dev.vencord.Vesktop/xdg-run",
            "app/dev.vencord.Vesktop"]


class _Pipe:
    """Windows: Discord listens on a named pipe; this gives it the socket calls used below."""

    def __init__(self, path):
        self.f = open(path, "r+b", buffering=0)

    def sendall(self, data):
        self.f.write(data)

    def recv(self, n):
        return self.f.read(n)

    def settimeout(self, _):
        pass

    def close(self):
        self.f.close()


def _socket_paths():
    bases = [os.environ.get(v) for v in ("XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP")]
    bases = [b for b in bases if b] + ["/tmp"]
    for base in dict.fromkeys(bases):
        for sub in _SUBDIRS:
            for i in range(10):
                yield Path(base) / sub / f"discord-ipc-{i}"


class Presence:
    def __init__(self, app_id: str = DISCORD_APP_ID):
        self.app_id = app_id
        self.sock = None
        self.lock = threading.Lock()

    # ---- low level

    def _send(self, op: int, payload: dict) -> None:
        data = json.dumps(payload).encode()
        self.sock.sendall(struct.pack("<II", op, len(data)) + data)

    def _recv(self) -> dict:
        for _ in range(16):
            header = self._read_exact(8)
            op, length = struct.unpack("<II", header)
            if length > 1 << 20:
                raise ValueError("Discord IPC frame is too large")
            data = self._read_exact(length)
            if op == OP_FRAME:
                reply = json.loads(data)
                if isinstance(reply, dict):
                    return reply
                raise ValueError("Invalid Discord IPC reply")
            if op == OP_CLOSE:
                raise ConnectionError("Discord closed the connection")
            if op == OP_PING:
                self.sock.sendall(struct.pack("<II", OP_PONG, length) + data)
        raise ConnectionError("Discord did not return an IPC frame")

    def _read_exact(self, n: int) -> bytes:
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise ConnectionError("Discord closed the connection")
            buf += chunk
        return buf

    def _connect(self) -> bool:
        if self.sock:
            return True
        if not self.app_id:
            return False
        windows = os.name == "nt"
        paths = [rf"\\.\pipe\discord-ipc-{i}" for i in range(10)] if windows else _socket_paths()
        for path in paths:
            s = None
            try:
                if windows:
                    s = _Pipe(path)
                else:
                    if not path.exists():
                        continue
                    s = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
                    s.settimeout(3)
                    s.connect(str(path))
                self.sock = s
                self._send(OP_HANDSHAKE, {"v": 1, "client_id": self.app_id})
                reply = self._recv()
                if reply.get("evt") == "READY":
                    return True
            except (OSError, ValueError, ConnectionError):
                pass
            if s is not None:
                try:
                    s.close()
                except OSError:
                    pass
            self.sock = None
        return False

    def _set(self, activity) -> bool:
        with self.lock:
            for _ in range(2):  # reconnect once if Discord restarted
                if not self._connect():
                    return False
                try:
                    nonce = str(uuid.uuid4())
                    self._send(OP_FRAME, {"cmd": "SET_ACTIVITY", "nonce": nonce,
                                          "args": {"pid": os.getpid(), "activity": activity}})
                    for _ in range(16):
                        reply = self._recv()
                        if reply.get("nonce") == nonce:
                            return reply.get("evt") != "ERROR"
                    raise ConnectionError("Discord did not acknowledge the activity")
                except (OSError, ValueError, ConnectionError):
                    self.close()
            return False

    # ---- what the launcher calls (all safe to call from any thread)

    def idle(self) -> bool:
        return self._set({
            "details": "In the DART Client launcher",
            "assets": {"large_image": LOGO, "large_text": NAME},
            "buttons": [{"label": f"Get {NAME}", "url": SITE}],
        })

    def playing(self, version: str, location: Location, started: float) -> bool:
        address = _public_address(location.address)
        if len(address) > 128:
            address = ""  # Discord can't display the full address.
        details = {
            "loading": "Starting Minecraft",
            "menu": "In the main menu",
            "single": "In a singleplayer world",
            "server": "Playing multiplayer",
            "realms": "Playing Minecraft Realms",
        }.get(location.mode, "Playing Minecraft")
        if address:
            details = address
        mode = "Multiplayer · Java" if location.mode == "server" else "Minecraft Java"
        default_art = {"large_image": GAME, "large_text": "Minecraft Java Edition",
                       "small_image": LOGO, "small_text": NAME}
        activity = {
            "details": details,
            "state": f"{mode} {version}" if version else mode,
            "timestamps": {"start": int(started or time.time())},
            "assets": default_art,
            "buttons": [{"label": f"Get {NAME}", "url": SITE}],
        }
        if address:
            icon = SERVER_ICONS + quote(address, safe=":")
            art = dict(default_art, large_image=icon, large_text=address)
            if self._set(dict(activity, assets=art, status_display_type=SHOW_DETAILS_IN_STATUS)):
                return True
        return self._set(activity)

    def clear(self) -> bool:
        return self._set(None)

    def close(self) -> None:
        if self.sock:
            try:
                self._send(OP_CLOSE, {})
            except OSError:
                pass
            try:
                self.sock.close()
            except OSError:
                pass
            finally:
                self.sock = None


_presence = Presence()
_condition = threading.Condition()
_pending = None
_worker = None


def update(kind: str, *args) -> None:
    """Queue the newest activity so slower IPC replies can't reorder transitions."""
    global _pending, _worker
    from . import config
    if kind == "clear" or not config.load().get("discord", True):
        kind, args = "clear", ()
    with _condition:
        _pending = (kind, args)
        if _worker is None:
            _worker = threading.Thread(target=_publish, name="discord-presence", daemon=True)
            _worker.start()
        _condition.notify()


def _publish() -> None:
    global _pending
    actions = {"idle": _presence.idle, "playing": _presence.playing, "clear": _presence.clear}
    while True:
        with _condition:
            _condition.wait_for(lambda: _pending is not None)
            kind, args = _pending
            _pending = None
        actions[kind](*args)
