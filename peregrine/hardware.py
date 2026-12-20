"""Local, best-effort hardware detection for DART Client's optimizer.

No system details leave the machine. Missing or ambiguous GPU data makes the
recommendation more conservative rather than guessing at a device class.
"""

import ctypes
import json
import os
import re
import shlex
import subprocess
import sys
from functools import lru_cache
from pathlib import Path


def cpu_threads() -> int:
    """Use processors available to the game when the launcher has a restricted CPU mask."""
    total = os.cpu_count()
    try:
        if hasattr(os, "process_cpu_count"):
            allowed = os.process_cpu_count()
        elif hasattr(os, "sched_getaffinity"):
            allowed = len(os.sched_getaffinity(0))
        else:
            allowed = None
    except (OSError, NotImplementedError):
        allowed = None
    if allowed:
        return min(total, allowed) if total else allowed
    return total or 4


def detect_system(include_gpus=True) -> dict:
    """Sample free memory on each launch. Only the slower GPU inventory is stable."""
    total, available = _memory()
    return {
        "os": sys.platform,
        "cpu_threads": cpu_threads(),
        "ram_total_mb": total,
        "ram_available_mb": available,
        "gpus": _gpus() if include_gpus else [],
    }


def _memory():
    if sys.platform.startswith("linux"):
        try:
            values = {}
            for line in Path("/proc/meminfo").read_text().splitlines():
                key, value = line.split(":", 1)
                if key in ("MemTotal", "MemAvailable"):
                    values[key] = int(value.split()[0]) // 1024
            return values.get("MemTotal"), values.get("MemAvailable")
        except (OSError, ValueError):
            return None, None
    if sys.platform == "win32":
        class MemoryStatus(ctypes.Structure):
            _fields_ = [("length", ctypes.c_ulong), ("load", ctypes.c_ulong),
                        ("total_phys", ctypes.c_ulonglong), ("avail_phys", ctypes.c_ulonglong),
                        ("total_page", ctypes.c_ulonglong), ("avail_page", ctypes.c_ulonglong),
                        ("total_virtual", ctypes.c_ulonglong), ("avail_virtual", ctypes.c_ulonglong),
                        ("avail_extended", ctypes.c_ulonglong)]
        try:
            status = MemoryStatus()
            status.length = ctypes.sizeof(status)
            if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(status)):
                return status.total_phys // (1024 * 1024), status.avail_phys // (1024 * 1024)
        except (AttributeError, OSError):
            pass
        return None, None
    if sys.platform == "darwin":
        total = _command_int(["sysctl", "-n", "hw.memsize"])
        return (total // (1024 * 1024), None) if total else (None, None)
    return None, None


def _run(command, timeout=3):
    try:
        result = subprocess.run(command, capture_output=True, text=True,
                                timeout=timeout, check=False)
        return result.stdout.strip() if result.returncode == 0 else ""
    except (OSError, subprocess.SubprocessError):
        return ""


def _command_int(command):
    text = _run(command, timeout=2)
    try:
        return int(text)
    except ValueError:
        return None


@lru_cache(maxsize=1)
def _gpus():
    if sys.platform == "win32":
        return _windows_gpus()
    if sys.platform == "darwin":
        return _mac_gpus()
    if sys.platform.startswith("linux"):
        return _linux_gpus()
    return []


def _nvidia_gpus():
    output = _run(["nvidia-smi", "--query-gpu=name,memory.total", "--format=csv,noheader,nounits"])
    out = []
    for line in output.splitlines():
        parts = [part.strip() for part in line.split(",", 1)]
        if not parts or not parts[0]:
            continue
        try:
            vram = int(float(parts[1])) if len(parts) > 1 else None
        except ValueError:
            vram = None
        out.append({"name": parts[0], "vendor": "NVIDIA", "vram_mb": vram, "dedicated": True})
    return out


def _linux_gpus():
    nvidia = _nvidia_gpus()
    if nvidia:
        return nvidia
    output = _run(["lspci", "-mm", "-nn"], timeout=2)
    out = []
    for line in output.splitlines():
        try:
            fields = shlex.split(line)
        except ValueError:
            continue
        if len(fields) < 4 or not re.search(r"(VGA compatible|3D controller|Display controller)", fields[1], re.I):
            continue
        vendor = re.sub(r"\s*\[[0-9a-fA-F]{4}\]", "", fields[2]).strip()
        device = re.sub(r"\s*\[[0-9a-fA-F]{4}\]", "", fields[3]).strip()
        vram = _linux_vram(fields[0])
        out.append({"name": f"{vendor} {device}".strip(), "vendor": vendor,
                    "vram_mb": vram, "dedicated": bool(vram and vram >= 1024)})
    return out


def _linux_vram(address):
    path = Path("/sys/bus/pci/devices") / address / "mem_info_vram_total"
    try:
        return int(path.read_text().strip()) // (1024 * 1024)
    except (OSError, ValueError):
        return None


def _windows_gpus():
    script = ("Get-CimInstance Win32_VideoController | "
              "Select-Object Name,AdapterRAM | ConvertTo-Json -Compress")
    output = _run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script], timeout=4)
    if not output:
        return []
    try:
        entries = json.loads(output)
    except ValueError:
        return []
    if isinstance(entries, dict):
        entries = [entries]
    out = []
    for item in entries if isinstance(entries, list) else []:
        name = str(item.get("Name") or "").strip()
        if not name:
            continue
        try:
            vram = int(item.get("AdapterRAM") or 0) // (1024 * 1024)
        except (TypeError, ValueError):
            vram = 0
        vendor = "NVIDIA" if "nvidia" in name.lower() else (
            "AMD" if "amd" in name.lower() or "radeon" in name.lower() else (
                "Intel" if "intel" in name.lower() else "Unknown"))
        integrated = bool(re.search(r"intel.*(uhd|iris xe)|radeon\s*(\(tm\)\s*)?graphics|vega [0-9]+ graphics",
                                    name, re.I))
        out.append({"name": name, "vendor": vendor, "vram_mb": vram or None,
                    "dedicated": vram >= 1024 and not integrated})
    return out


def _mac_gpus():
    output = _run(["system_profiler", "SPDisplaysDataType", "-json"], timeout=5)
    try:
        entries = json.loads(output).get("SPDisplaysDataType", [])
    except (ValueError, AttributeError):
        return []
    out = []
    for item in entries:
        name = str(item.get("sppci_model") or item.get("_name") or "").strip()
        if not name:
            continue
        vendor = str(item.get("spdisplays_vendor") or "Apple").strip()
        match = re.search(r"([0-9]+)\s*(GB|MB)", str(item.get("spdisplays_vram") or ""), re.I)
        vram = int(match.group(1)) * (1024 if match.group(2).lower() == "gb" else 1) if match else None
        out.append({"name": name, "vendor": vendor, "vram_mb": vram,
                    "dedicated": bool(vram and vram >= 1024)})
    return out


def summary(info=None) -> str:
    info = info or detect_system()
    ram = info.get("ram_total_mb")
    memory = f"{ram / 1024:.0f} GB RAM" if ram else "RAM unknown"
    cpu = f"{info.get('cpu_threads', 0)} CPU threads"
    gpus = info.get("gpus") or []
    gpu = ", ".join(_display_gpu_name(g.get("name", "GPU")) for g in gpus[:2]) if gpus else "GPU unknown"
    return f"Detected {cpu} · {memory} · {gpu}"


def _display_gpu_name(name):
    """Drop PCI vendor boilerplate while keeping the useful graphics model name."""
    name = str(name).strip()
    lowered = name.lower()
    match = re.search(r"\[([^\]]+)\]", name)
    if match and any(vendor in lowered for vendor in ("intel", "amd", "radeon", "advanced micro devices")):
        model = match.group(1).strip()
        vendor = "Intel" if "intel" in lowered else "AMD"
        return f"{vendor} {model}"
    return re.sub(r"^(Intel Corporation|Advanced Micro Devices, Inc\. \[AMD/ATI\])\s*", "", name,
                  flags=re.I)


def java_major_for_minecraft(version):
    """Java major required by the supported Minecraft release families."""
    try:
        parts = tuple(int(part.split("-", 1)[0]) for part in version.split(".")[:3])
    except ValueError:
        return 21
    if parts and parts[0] >= 26:
        return 25
    if parts >= (1, 20, 5):
        return 21
    if parts >= (1, 18):
        return 17
    if parts >= (1, 17):
        return 16
    return 8


def recommend(info=None, java_major=21):
    """Return conservative video, heap and collector choices for this machine."""
    info = info or detect_system()
    ram = info.get("ram_total_mb") or 8192
    threads = info.get("cpu_threads") or 4
    gpus = info.get("gpus") or []
    known_gpu = bool(gpus)
    dedicated_gpu = any(gpu.get("dedicated") for gpu in gpus)

    if ram <= 8192 or threads <= 4 or (known_gpu and not dedicated_gpu):
        tier, render, simulation, particle = "low", 8, 5, "2"
    elif ram >= 16384 and threads >= 8 and dedicated_gpu:
        tier, render, simulation, particle = "high", 12, 8, "1"
    else:
        tier, render, simulation, particle = "balanced", 10, 6, "1"

    if ram <= 6144:
        heap = 2048
    elif ram <= 8192:
        heap = 3072
    elif ram <= 12288:
        heap = 4096
    else:
        heap = 5120
    available = info.get("ram_available_mb")
    if available:
        heap = max(2048, min(heap, ((max(2048, available - 1536)) // 512) * 512))
    heap = min(5632, heap)
    platform = info.get("os", sys.platform)
    # The 12-chunk flight improved on a four-thread Intel iGPU with ZGC.
    # Make this a recommendation only after a GPU scan, and keep room for the desktop.
    intel_laptop = (platform == "linux" and threads == 4 and ram >= 10240
                    and (available or 0) >= 5632 and heap >= 4096 and not dedicated_gpu
                    and any("intel" in str(gpu.get("vendor", "")).lower() for gpu in gpus))
    ample_memory = ram >= 16384 and threads >= 8 and (available is None or available >= 6144)
    gc = "zgc" if java_major >= 21 and (ample_memory or intel_laptop) else "g1"
    gpu_preference = "high" if dedicated_gpu and platform in ("win32", "linux") else "global"
    return {"tier": tier, "render_distance": render, "simulation_distance": simulation,
            "particles": particle, "memory_mb": heap, "gc": gc,
            "gpu_preference": gpu_preference}


def mod_hardware_tags(info=None) -> set:
    """Capabilities used to match discovered mods to this device."""
    info = info or detect_system()
    tags = set()
    ram = info.get("ram_total_mb") or 8192
    threads = info.get("cpu_threads") or 4
    gpus = info.get("gpus") or []
    if ram <= 8192:
        tags.add("limited_memory")
    if threads <= 4:
        tags.add("limited_cpu")
    if gpus and not any(gpu.get("dedicated") for gpu in gpus):
        tags.add("integrated_graphics")
    for gpu in gpus:
        name = str(gpu.get("name", ""))
        vendor = str(gpu.get("vendor", ""))
        identity = (name + " " + vendor).lower()
        for token, tag in (("nvidia", "nvidia_gpu"), ("geforce", "nvidia_gpu"),
                           ("amd", "amd_gpu"), ("radeon", "amd_gpu"),
                           ("intel", "intel_gpu")):
            if token in identity:
                tags.add(tag)
        if not gpu.get("dedicated") or "nvidia" not in identity:
            continue
        # GTX 16xx and GeForce RTX 20xx onward have the mesh shader capability
        # used by a subset of NVIDIA-only rendering optimizations.
        if re.search(r"\bGTX\s*16\d{2}\b|\bRTX\s*[2-9]\d{3}\b", name, re.I):
            tags.add("nvidia_mesh_shaders")
    return tags
