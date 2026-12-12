"""Launcher settings saved in the DART Client configuration folder."""

import json
import os

from . import CLIENT_ID, paths

DEFAULTS = {
    # Override for the built-in client ID (developers only). Empty = use the built-in one.
    "client_id": "",
    "max_memory_mb": 5120,
    "min_memory_mb": 1024,
    "use_gamemode": True,
    "java_path": "",          # empty = let DART Client pick (Mojang runtime, then system java)
    "extra_jvm_args": "",
    "show_snapshots": False,
    # Appearance
    "theme": "light",         # light, dusk, midnight, day
    "accent": "#ffffff",      # white: DART Client
    "featured_server": "bunnymc.org",   # Home's big Play button joins this server ("" for none)
    "featured_name": "BunnyMC",
    "look_light": True,
    "look_1_1": True,         # set once settings have seen the 1.1 look (see load)
    "rail_open": True,        # the side panel
    "seasonal": False,        # holiday themes in the launcher's background, by the date
    "animations": True,       # the animated night sky behind the launcher
    # Game window
    "window_mode": "screen",  # screen = fill this screen, size = width x height, default = Minecraft's
    "width": 0,               # 0 = Minecraft's default
    "height": 0,
    "fullscreen": False,
    # Launcher behavior
    "on_launch": "tray",      # keep, minimize, tray (hide to the system tray until the game closes)
    "close_to_tray": True,    # closing the window keeps DART Client in the system tray
    "open_console": False,
    "check_updates": True,
    # Performance
    "performance_first": True,  # performance mode for every instance (each can opt out)
    "extras": True,             # AppleSkin, voice chat, Iris and friends on every Fabric instance
    "gc": "auto",             # auto (tuned G1) or zgc
    "smooth_join": True,      # the whole heap from the start, touched up front: no stutter while joining
    "driver_boost": True,     # threaded OpenGL for Mesa / NVIDIA
    "dedicated_gpu": False,   # laptops with two GPUs
    "fast_start": True,       # Java class snapshot for quicker game startup
    "compact_objects": True,  # Java 25+: smaller objects (less memory, fewer GC pauses)
    "game_priority": True,    # Windows: the game gets the CPU before background apps
    # Extras
    "discord": True,          # show what you're playing on Discord
    "show_badge": True,       # other DART Client players see the falcon by your name and your cape
    "badge_sent": {},         # account id -> {"cape", "at"}: when it was last told to the service
    "ingame_menu": True,
    # Calls with friends
    "call_mic": "",           # microphone id ("" = the system's default)
    "call_noise": True,       # noise suppression on your microphone
    "call_ring": True,        # ring out loud for incoming calls
    "share_game_settings": True,  # FOV, keys, sound... follow you to every instance      # install DART Client (Right Shift menu) in Fabric instances
}


# Minecraft gets no more than this: past about 5 GB the garbage collector has more to sweep
# each time, and the pauses get longer rather than rarer.
MAX_MEMORY_MB = 5632
MIN_MEMORY_MB = 2048


def load() -> dict:
    cfg = dict(DEFAULTS)
    try:
        saved = json.loads(paths.CONFIG_FILE.read_text())
        cfg.update(saved)
        if "window_mode" not in saved:  # settings from before the size menu: keep a chosen size
            cfg["window_mode"] = "size" if saved.get("width") else "screen"
        if not saved.get("look_1_1") and saved.get("accent", "").lower() == "#e8a33d":
            cfg["accent"] = DEFAULTS["accent"]  # the old default amber moves to the new violet once
        if not saved.get("memory_5g") and saved.get("max_memory_mb") == 4096:
            cfg["max_memory_mb"] = DEFAULTS["max_memory_mb"]  # the old 4 GB default moves to 5 GB once
        if not saved.get("look_light"):  # the Light look: old default theme/accent move over once
            old = saved.get("theme", "dusk")
            if old == "light":
                cfg["theme"] = "day"             # the pale theme is now called Day
            elif old in ("dusk", "bunny"):
                cfg["theme"] = DEFAULTS["theme"]
            if str(cfg.get("accent", "")).lower() in ("#7c5cff", "#e8a33d", "#ff5fa8"):
                cfg["accent"] = DEFAULTS["accent"]
            cfg["seasonal"] = False  # holiday colours would override the pink
    except (FileNotFoundError, json.JSONDecodeError):
        pass
    if cfg.get("theme") == "bunny":
        cfg["theme"] = "light"
    cfg["look_light"] = True
    cfg["memory_5g"] = True
    cfg["max_memory_mb"] = max(MIN_MEMORY_MB, min(MAX_MEMORY_MB, int(cfg.get("max_memory_mb") or DEFAULTS["max_memory_mb"])))
    if not cfg["client_id"]:
        cfg["client_id"] = CLIENT_ID  # the one built into this release
    return cfg


def save(cfg: dict) -> None:
    paths.ensure()
    cfg = dict(cfg)
    if cfg.get("client_id") == CLIENT_ID:
        cfg["client_id"] = ""  # don't pin the built-in ID; a future release may change it
    tmp = paths.CONFIG_FILE.with_suffix(".tmp")
    tmp.write_text(json.dumps(cfg, indent=2))
    os.replace(tmp, paths.CONFIG_FILE)


def write_private(path, data) -> None:
    """Write JSON readable only by the current user (used for login tokens)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + f".{os.getpid()}.tmp")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as f:
        json.dump(data, f, indent=2)
    os.replace(tmp, path)  # all at once, so a crash can't leave a half-written file
