"""Performance first: every instance gets the right speed-up mods for its exact
Minecraft version and fast game settings, kept up to date automatically.

- Mods come from Modrinth, picked for the instance's version and loader each
  time the version changes (and checked for updates once a day).
- A mod the player already has (their own copy, or one they switched off in
  Content) is left alone, so nothing is ever installed twice.
- If one of these mods crashes the game, it's switched off for that instance
  and the player is told; the next Play works without it.
- Fast settings are written to options.txt once per instance (and again when
  the preset improves); anything the player changes afterwards is kept.
"""

import json
import io
import re
import shutil
import tempfile
import time
import zipfile
from pathlib import Path

from . import hardware, modrinth, net

# Client-side performance mods. Hardware-specific render backends are selected only
# when detection confirms the required GPU; the common set remains loader/version checked.
MODS = [
    ("sodium", "Sodium", "a much faster renderer: the biggest FPS gain"),
    ("c2me-fabric", "C2ME", "loads and builds chunks on every CPU core"),
    ("lithium", "Lithium", "faster game logic: mobs, physics, block ticks"),
    ("ferrite-core", "FerriteCore", "less memory, so fewer garbage-collector stutters"),
    # ModernFix switches off its own memory tweaks that FerriteCore already does, so the two
    # don't overlap: what it adds is a much faster game start and faster resource reloads.
    ("modernfix", "ModernFix", "the game starts and reloads resources much faster"),
    ("iris", "Iris Shaders", "shader packs, fast (with Sodium)"),
    ("entityculling", "Entity Culling", "skips mobs and chests hidden behind walls"),
    ("immediatelyfast", "ImmediatelyFast", "batches entities, text, particles and HUD drawing"),
    ("scalablelux", "ScalableLux", "faster lighting while chunks load: smoother joining"),
    ("clumps", "Clumps", "groups XP orbs together, so piles of XP don't drag FPS down"),
]
SLUGS = [m[0] for m in MODS]
BASE_SLUGS = list(SLUGS)

# Bump when MODS changes: instances set up with an older list are moved to this one the
# next time they're checked (mods dropped from the list are taken out; the player's own
# copies are never touched, since only files we put there are tracked).
SET_VERSION = 6
# Mods that used to come with the extras and now come from here: their files move over
# instead of being downloaded again.
FROM_EXTRAS = ("iris",)

CHECK_EVERY = 24 * 3600  # look for newer versions of the mods once a day
DISCOVERY_EVERY = 7 * 24 * 3600
GRAPHICS_API_OPTION = "preferredGraphicsBackend"


def graphics_api_choices(version: str) -> tuple[tuple[str, str], ...]:
    """Minecraft's native backend setting on the release families we know support it."""
    match = re.fullmatch(r"26\.([234])(?:\.\d+)?", version)
    if not match:
        return ()
    vulkan = "Prefer Vulkan (experimental)" if match[1] in ("2", "3") else "Prefer Vulkan"
    return (("Minecraft default", "default"), ("Prefer OpenGL", "opengl"), (vulkan, "vulkan"))


# Fast settings. Keys a Minecraft version doesn't know are ignored by it, so one
# list covers 1.21 to 26.x (graphicsMode before 1.21.11, the preset after).
PRESET_VERSION = 4
FAST_SETTINGS = {
    "enableVsync": "false",            # don't cap FPS to the monitor
    "maxFps": "260",                   # 260 = unlimited
    "graphicsMode": "0",               # Fast (1.21 - 1.21.10)
    # 1.21.11 and later: a named preset is applied over the settings every time the game
    # loads, so mark ours "custom" and let the individual settings below do the work.
    "graphicsPreset": '"custom"',
    "cutoutLeaves": "false",           # solid leaves
    "improvedTransparency": "false",
    "renderClouds": '"false"',         # no clouds
    "entityShadows": "false",
    "biomeBlendRadius": "0",           # no colour blending between biomes: much faster chunk building
    "particles": "1",                  # decreased
    "entityDistanceScaling": "0.75",
    "weatherRadius": "5",
    "chunkSectionFadeInTime": "0.0",   # chunks appear at once
    "menuBackgroundBlurriness": "0",
    "ao": "false",                     # smooth lighting off
}
# ------------------------------------------------------------------ settings

def apply_fast_settings(game_dir: Path, force: bool = False) -> list:
    """Write the fast settings into options.txt. Returns the keys changed."""
    return write_game_settings(game_dir, recommended_settings(game_dir))


def read_game_settings(game_dir: Path) -> dict:
    """Read Minecraft's current options.txt values, preserving their serialized form."""
    opts = game_dir / "options.txt"
    current = {}
    if opts.exists():
        for line in opts.read_text(errors="replace").splitlines():
            if ":" in line:
                key, value = line.split(":", 1)
                current[key] = value
    return current


def recommended_settings(game_dir: Path, system=None, java_major=21) -> dict:
    """The hardware-aware FPS preset, keeping render distances lower than its recommendations."""
    profile = hardware.recommend(system, java_major)
    current = read_game_settings(game_dir)
    selected = dict(FAST_SETTINGS)
    selected["particles"] = profile["particles"]
    for key, cap in (("renderDistance", profile["render_distance"]),
                     ("simulationDistance", profile["simulation_distance"])):
        have = current.get(key, "")
        selected[key] = have if have.isdigit() and int(have) <= cap else str(cap)
    return selected


_AUTO_FEATURE_SEARCH = {
    "gpu": ("NVIDIA GeForce mesh shader optimization",
            ("nvidia", "geforce", "mesh shader", "gpu-driven", "gpu driven")),
    "particles": ("particle optimization",
                  ("particle",)),
    "memory": ("Minecraft memory optimization",
               ("memory", "ram", "allocation", "memory leak")),
    "cpu": ("Minecraft chunk world generation tick optimization",
            ("chunk", "world generation", "game logic", "tick")),
    "rendering": ("Minecraft renderer FPS optimization",
                  ("rendering", "renderer", "frame rate", "fps", "culling", "block entity")),
}


def discover_optimizations(mc_version: str, loader: str, system: dict, progress=None) -> list:
    """Find hardware-relevant, client-safe performance mods directly from Modrinth.

    Discovery uses Modrinth's optimization category and exact game/loader filters,
    then requires a current release and client-side environment metadata. Hardware
    matching uses project titles/descriptions and local capability tags; it does not
    maintain a second list of project IDs.
    """
    tags = hardware.mod_hardware_tags(system)
    tier = hardware.recommend(system)["tier"]
    targets = []
    if "nvidia_mesh_shaders" in tags:
        targets.append("gpu")
    if "integrated_graphics" in tags or tier == "low":
        targets.extend(("particles", "rendering"))
    if "limited_memory" in tags:
        targets.append("memory")
    if "limited_cpu" in tags:
        targets.append("cpu")
    if not targets:
        targets.append("rendering")

    static = set(BASE_SLUGS)
    chosen = []
    used = set()
    vendors = {tag for tag in ("nvidia_gpu", "amd_gpu", "intel_gpu") if tag in tags}
    for feature in dict.fromkeys(targets):
        query, terms = _AUTO_FEATURE_SEARCH[feature]
        hits = modrinth.search(query=query, game_version=mc_version, loader=loader,
                               category="optimization", sort="relevance", limit=100,
                               environment=("client_only", "client_only_server_optional"),
                               open_source=True)
        ranked = []
        for hit in hits:
            slug = str(hit.get("slug") or "")
            title = str(hit.get("title") or "")
            description = str(hit.get("description") or "")
            text = f"{title} {description}".lower()
            if not slug or slug in static or slug in used:
                continue
            if hit.get("project_type") != "mod" or not hit.get("license"):
                continue
            if hit.get("client_side") not in ("required", "optional"):
                continue
            if hit.get("server_side") not in ("unsupported", "optional"):
                continue
            if "archived" in (hit.get("categories") or []):
                continue
            if any(token in text for token in ("nvidia", "geforce", "mesh shader")):
                if "nvidia_mesh_shaders" not in tags:
                    continue
            if "intel" in text and "intel_gpu" not in vendors:
                continue
            if "amd" in text and "amd_gpu" not in vendors:
                continue
            if not any(term in text for term in terms):
                continue
            downloads = int(hit.get("downloads") or 0)
            follows = int(hit.get("follows") or 0)
            if downloads < 50_000 and follows < 100:
                continue
            relevance = sum(2 for term in terms if term in text)
            popularity = min(downloads, 100_000_000) / 100_000_000 + min(follows, 20_000) / 20_000
            ranked.append((relevance + popularity, hit))
        for _, hit in sorted(ranked, key=lambda pair: pair[0], reverse=True):
            slug = hit["slug"]
            try:
                version = modrinth.best_version(slug, mc_version, loader, release_only=True)
            except Exception:
                continue
            if not version:
                continue
            candidate = {"slug": slug, "title": hit["title"],
                         "description": hit.get("description", ""), "feature": feature,
                         "version": version.get("version_number", "")}
            chosen.append(candidate)
            used.add(slug)
            if progress:
                progress(len(chosen), max(1, len(targets)), f"Found {candidate['title']} for {feature}")
            break
    return chosen


def write_game_settings(game_dir: Path, values: dict) -> list:
    """Merge selected values into options.txt atomically. Returns keys that changed."""
    current = read_game_settings(game_dir)
    changed = [key for key, value in values.items() if current.get(key) != str(value)]
    current.update({key: str(value) for key, value in values.items()})
    game_dir.mkdir(parents=True, exist_ok=True)
    opts = game_dir / "options.txt"
    tmp = opts.with_suffix(".tmp")
    tmp.write_text("\n".join(f"{k}:{v}" for k, v in current.items()) + "\n")
    tmp.replace(opts)
    return changed


# ------------------------------------------------------------------ mods

def mod_id(jar: Path):
    """The Fabric mod id inside a jar, or None."""
    try:
        with zipfile.ZipFile(jar) as z:
            return json.loads(z.read("fabric.mod.json").decode("utf-8", "replace"), strict=False).get("id")
    except (OSError, KeyError, ValueError, zipfile.BadZipFile):
        return None


def _installed_ids(mods: Path, skip=()) -> dict:
    """{mod id: file} for every jar in the folder, switched-off ones included."""
    out = {}
    if mods.is_dir():
        for f in mods.iterdir():
            if f.name in skip or not (f.name.endswith(".jar") or f.name.endswith(".jar.disabled")):
                continue
            mid = mod_id(f)
            if mid:
                out.setdefault(mid, f)
    return out


def _meta(jar: Path):
    try:
        with zipfile.ZipFile(jar) as z:
            return json.loads(z.read("fabric.mod.json").decode("utf-8", "replace"), strict=False)
    except (OSError, KeyError, ValueError, zipfile.BadZipFile):
        return None


def _bundled(jar: Path) -> list:
    """The fabric.mod.json of every library a mod carries inside itself (Fabric's
    jar-in-jar, e.g. MixinExtras inside Lithium): those count as installed."""
    out = []
    try:
        with zipfile.ZipFile(jar) as z:
            for name in z.namelist():
                if name.startswith("META-INF/jars/") and name.endswith(".jar"):
                    try:
                        with zipfile.ZipFile(io.BytesIO(z.read(name))) as inner:
                            m = json.loads(inner.read("fabric.mod.json").decode("utf-8", "replace"), strict=False)
                        if isinstance(m, dict) and m.get("id"):
                            out.append(m)
                    except (KeyError, ValueError, zipfile.BadZipFile):
                        pass
    except (OSError, zipfile.BadZipFile):
        pass
    return out


# ---- the version rules mods declare in fabric.mod.json ("depends", "breaks")

def _version(text: str):
    """'0.6.13+mc1.21.1' -> ((0, 6, 13), pre) where pre sorts a pre-release first.
    None if it isn't a version we can read (snapshots and such: assume it's fine)."""
    text = str(text).split("+", 1)[0].strip()
    core, _, pre = text.partition("-")
    parts = core.split(".")
    if not parts or not all(p.isdigit() for p in parts):
        return None
    nums = tuple(int(p) for p in parts)
    return nums, (0, pre) if pre else (1, "")


def _cmp(a, b) -> int:
    an, bn = a[0], b[0]
    width = max(len(an), len(bn))
    an, bn = an + (0,) * (width - len(an)), bn + (0,) * (width - len(bn))
    if an != bn:
        return -1 if an < bn else 1
    if a[1] != b[1]:
        return -1 if a[1] < b[1] else 1
    return 0


def _matches(have: str, rule) -> bool:
    """Does version `have` satisfy a Fabric version rule? Unreadable rules count as yes."""
    if isinstance(rule, list):
        return any(_matches(have, r) for r in rule) if rule else True
    rule = str(rule).strip()
    if rule in ("", "*"):
        return True
    v = _version(have)
    if v is None:
        return True
    for part in rule.split():
        op = next((o for o in (">=", "<=", ">", "<", "=", "~", "^") if part.startswith(o)), "")
        target = part[len(op):]
        if target.endswith((".x", ".X", ".*")) and not op:
            prefix = _version(target[:-2])
            if prefix is None:
                return True
            if v[0][:len(prefix[0])] != prefix[0]:
                return False
            continue
        t = _version(target)
        if t is None:
            return True
        c = _cmp(v, t)
        if op == ">=" and c < 0 or op == "<=" and c > 0 or op == ">" and c <= 0 or op == "<" and c >= 0:
            return False
        if op in ("", "=") and c != 0:
            return False
        if op in ("~", "^"):
            if c < 0:
                return False
            n = t[0]
            if op == "~" and len(n) >= 2 and v[0][:2] != n[:2] or op == "^" and v[0][:1] != n[:1]:
                return False
    return True


def conflicts(mods: Path, mc: str, ours: set, ignore=(), protected=()) -> dict:
    """Mods of ours that the game would refuse to start with: they need another
    Minecraft or library version, or another mod says it breaks with them.
    Returns {filename: reason}."""
    jars = {}
    for f in mods.iterdir() if mods.is_dir() else []:
        if f.name.endswith(".jar"):
            m = _meta(f)
            if m and m.get("id"):
                jars[f.name] = m
    versions = {m["id"]: str(m.get("version", "")) for m in jars.values()}
    for f in list(jars):
        for b in _bundled(mods / f):
            versions.setdefault(b["id"], str(b.get("version", "")))
            for p in b.get("provides", []) or []:
                versions.setdefault(p, str(b.get("version", "")))
    for m in jars.values():
        for p in m.get("provides", []) or []:
            versions.setdefault(p, str(m.get("version", "")))
    versions["minecraft"] = mc
    bad = {}
    for name, m in jars.items():
        for dep, rule in (m.get("depends") or {}).items():
            if name in ours and dep in versions and not _matches(versions[dep], rule):
                bad[name] = f"needs {dep} {rule}"
        for dep, rule in (m.get("breaks") or {}).items():
            if dep in versions and _matches(versions[dep], rule):
                theirs = next((o for o, om in jars.items() if om.get("id") == dep), None)
                if name in ours and theirs in ours:
                    # Both are ours (Sodium saying this Iris doesn't work with it): the mod
                    # named in "breaks" is the one that's behind, so that's the one that goes.
                    # Taking out the other would also strand whatever needs it (Iris needs Sodium).
                    if name in protected and theirs not in protected:
                        bad[theirs] = f"{m.get('id')} {versions.get(m.get('id'), '')} doesn't work with it"
                    elif theirs in protected and name not in protected:
                        bad[name] = f"doesn't work with {dep} {versions[dep]}"
                    else:
                        bad[theirs] = f"{m.get('id')} {versions.get(m.get('id'), '')} doesn't work with it yet"
                elif name in ours:
                    bad[name] = f"doesn't work with {dep} {versions[dep]}"
                elif name not in ignore:  # someone else's mod says it breaks with one of ours: ours goes
                    for other, om in jars.items():
                        if om.get("id") == dep and other in ours:
                            bad[other] = f"{m.get('id')} doesn't work with it"
    return bad


# Mod ids a mod may need that aren't separate downloads (or come from elsewhere).
_BUILT_IN = {"minecraft", "java", "fabricloader", "fabric", "fabric-api", "fabric-api-base",
             "mixinextras"}  # MixinExtras comes with Fabric Loader itself


def unmet(mods: Path, names) -> dict:
    """Of these jars, the ones that need a mod that isn't in the folder: {filename: reason}."""
    have = set()
    for f in mods.glob("*.jar") if mods.is_dir() else []:
        m = _meta(f)
        if m and m.get("id"):
            have.add(m["id"])
            have.update(m.get("provides", []) or [])
            for b in _bundled(f):
                have.add(b["id"])
                have.update(b.get("provides", []) or [])
    bad = {}
    for name in names:
        m = _meta(mods / name) if (mods / name).exists() else None
        for dep in (m or {}).get("depends") or {}:
            if dep not in have and dep not in _BUILT_IN and not dep.startswith("fabric-"):
                bad[name] = f"needs {dep}, which isn't there"
    return bad


def _best(project: str, mc: str):
    return modrinth.best_version(project, mc, "fabric")


def _fetch_with_deps(project: str, mc: str, mods: Path, have: dict, ours: set, progress):
    """Download a mod and its required libraries, skipping any mod id that's
    already in the folder (unless it's an older copy we put there ourselves,
    which is replaced). Returns (main filename or None, [(mod id, filename)])."""
    added, queue, seen, main = [], [project], set(), None
    placed = []   # files this call put in the folder: taken out again if a library can't be had
    tmp = Path(tempfile.mkdtemp(prefix="peregrine-mods-"))
    try:
        while queue:
            p = queue.pop(0)
            version = _best(p, mc)
            if version is None or version["project_id"] in seen:
                continue
            seen.add(version["project_id"])
            file = next((f for f in version["files"] if f.get("primary")), version["files"][0])
            dest = mods / file["filename"]
            if dest.exists():
                mid = mod_id(dest)
            else:
                dl = tmp / file["filename"]
                net.fetch_all([net.Download(file["url"], dl, file.get("hashes", {}).get("sha1"),
                                            size=file.get("size"))], "Mods", progress)
                mid = mod_id(dl)
                old = have.get(mid) if mid else None
                if old is not None and old.name not in ours:
                    continue  # the player's own copy (or Fabric API from the in-game menu)
                if old is not None and old.exists():
                    old.unlink()  # our older copy
                shutil.move(str(dl), dest)
                placed.append(dest)
            if mid:
                have[mid] = dest
            if p == project:
                main = dest.name
            added.append((mid or p, dest.name))
            for dep in version.get("dependencies", []):
                if dep.get("dependency_type") == "required" and dep.get("project_id"):
                    queue.append(dep["project_id"])
    except Exception:
        # A mod without the library it needs stops the game from starting (Iris without
        # Sodium): leave nothing half-installed behind; it's tried again on the next check.
        for f in placed:
            try:
                f.unlink()
            except OSError:
                pass
        raise
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    return main, added


def _remove(mods: Path, names) -> None:
    for name in names:
        for f in (mods / name, mods / (name + ".disabled")):
            if f.exists():
                f.unlink()


def migrate(inst) -> bool:
    """Moves an instance set up with an older list of performance mods to the current one.
    Returns True when something changed (the next sync then checks at once)."""
    data = inst.data
    if data.get("perf_set", 1) >= SET_VERSION:
        return False
    mods = inst.game_dir / "mods"
    tracked = dict(data.get("perf_files") or {})
    extra = dict(data.get("extra_files") or {})
    # Libraries are fetched again as needed. Discovered project slugs aren't in a
    # fixed list, so keep all tracked projects through migration; sync_set reconciles
    # them against the current search result afterwards.
    auto_slugs = {m.get("slug") for m in data.get("perf_auto") or [] if isinstance(m, dict)}
    gone = {k: v for k, v in tracked.items() if k.startswith("dep:")}
    keep_files = set(extra.values())
    for slug in FROM_EXTRAS:
        if slug in extra:
            tracked[slug] = extra.pop(slug)
    tracked = {k: v for k, v in tracked.items() if k not in gone}
    _remove(mods, [n for n in gone.values() if n not in keep_files and n not in tracked.values()])
    managed = set(SLUGS) | auto_slugs
    skip = data.get("perf_skip") or {}
    skip = {s: v for s, v in skip.items() if s in managed} if isinstance(skip, dict) else {}
    off = [s for s in data.get("perf_off") or [] if s in managed]
    extra_skip = data.get("extra_skip") or {}
    extra_off = list(data.get("extra_off") or [])
    for slug in FROM_EXTRAS:
        if isinstance(extra_skip, dict) and slug in extra_skip:
            skip[slug] = extra_skip.pop(slug)
        if slug in extra_off:
            extra_off.remove(slug)
            off.append(slug)
    inst.update(perf_files=tracked, perf_skip=skip, perf_off=sorted(set(off)), perf_checked=0,
                extra_files=extra, extra_skip=extra_skip, extra_off=extra_off, perf_set=SET_VERSION)
    print(f"[DART Client] performance mods updated to the new set for {data.get('name', 'an instance')}"
          f" (took out: {', '.join(k for k in gone if not k.startswith('dep:')) or 'nothing'})")
    return True


def sync(inst, progress=None, force: bool = False) -> dict:
    """Make the instance's performance mods match its version. Returns a summary."""
    if migrate(inst):
        force = True
    on = inst.data.get("performance", True) and inst.data.get("loader") == "fabric"
    extras = set((inst.data.get("extra_files") or {}).values())  # the extras give way to these, not the reverse
    if not on:
        return sync_set(inst, BASE_SLUGS, "perf", on, progress, force, ignore=extras)
    system = hardware.detect_system()
    tags = sorted(hardware.mod_hardware_tags(system))
    device = {
        "cpu_threads": system.get("cpu_threads"),
        "ram_total_mb": system.get("ram_total_mb"),
        "gpus": sorted(({
            "name": gpu.get("name", ""), "vendor": gpu.get("vendor", ""),
            "vram_mb": gpu.get("vram_mb"), "dedicated": bool(gpu.get("dedicated")),
        } for gpu in system.get("gpus") or []), key=lambda gpu: (gpu["vendor"], gpu["name"])),
    }
    device_key = json.dumps({"tags": tags, "device": device}, sort_keys=True)
    mc = inst.data["mc_version"]
    saved = inst.data.get("perf_auto") or []
    same_profile = (inst.data.get("perf_auto_device") == device_key and
                    inst.data.get("perf_auto_mc") == mc)
    search_due = (force or not same_profile or
                  time.time() - float(inst.data.get("perf_auto_checked") or 0) >= DISCOVERY_EVERY)
    if search_due:
        try:
            auto = discover_optimizations(mc, "fabric", system, progress)
            inst.update(perf_auto=auto, perf_auto_tags=tags, perf_auto_device=device_key, perf_auto_mc=mc,
                        perf_auto_checked=time.time())
        except Exception as e:  # discovery must never prevent a stable performance set from starting
            print(f"[DART Client] couldn't discover hardware-specific mods: {e}")
            auto = saved if same_profile else []
    else:
        auto = saved
    selected = {m.get("slug") for m in auto if isinstance(m, dict) and m.get("slug")}
    slugs = list(BASE_SLUGS) + sorted(selected - set(BASE_SLUGS))
    if {m.get("slug") for m in saved if isinstance(m, dict)} != selected:
        force = True
    allowed_off = set(slugs)
    inst.update(perf_off=[slug for slug in (inst.data.get("perf_off") or []) if slug in allowed_off])
    protected = set(BASE_SLUGS)
    result = sync_set(inst, slugs, "perf", on, progress, force, ignore=extras, protect=protected)
    return result


def shared_files(inst, prefix: str) -> set:
    """The files the other set of mods we look after (performance mods / extras) tracks."""
    other = {"perf": "extra", "extra": "perf"}.get(prefix)
    return set((inst.data.get(f"{other}_files") or {}).values()) if other else set()


def sync_set(inst, slugs, prefix: str, on: bool, progress=None, force: bool = False,
             ignore=(), protect=()) -> dict:
    """Keeps one set of mods we look after (performance mods, the bundled extras) in
    step with the instance's version. Their files are tracked under <prefix>_files."""
    data = inst.data
    mods = inst.game_dir / "mods"
    # slug -> filename for the mods, "dep:<mod id>" -> filename for their libraries
    tracked = dict(data.get(f"{prefix}_files") or {})
    # Files the other set looks after (a library both need, like Sodium for Iris): never
    # delete those from here, or one set would take away a mod the other relies on.
    shared = shared_files(inst, prefix)

    if not on:
        _remove(mods, [n for n in tracked.values() if n not in shared])
        inst.update(**{f"{prefix}_files": {}, f"{prefix}_checked": 0})  # on again later: fetch at once
        return {"removed": [k for k in tracked if not k.startswith("dep:")]}

    mc = data["mc_version"]
    now = time.time()
    fresh = (data.get(f"{prefix}_mc") == mc and now - data.get(f"{prefix}_checked", 0) < CHECK_EVERY
             and all((mods / n).exists() or (mods / (n + ".disabled")).exists() for n in tracked.values()))
    if fresh and not force:
        return {"checked": False}

    mods.mkdir(parents=True, exist_ok=True)
    if data.get(f"{prefix}_mc") not in (None, mc):
        # New Minecraft version: everything we added was built for the old one.
        disabled = {k for k, n in tracked.items() if (mods / (n + ".disabled")).exists()}
        _remove(mods, [n for n in tracked.values() if n not in shared])
        tracked = {}
        off = sorted(set(data.get(f"{prefix}_off") or []) | {k for k in disabled if not k.startswith("dep:")})
        inst.update(**{f"{prefix}_off": off})
    # Retire launcher-managed add-ons that no longer match this hardware profile.
    # User-installed mods are never in `tracked`, so they remain untouched.
    selected = set(slugs)
    stale = {slug: name for slug, name in tracked.items()
             if not slug.startswith("dep:") and slug not in selected}
    _remove(mods, [name for name in stale.values() if name not in shared])
    for slug in stale:
        tracked.pop(slug, None)
    skip = data.get(f"{prefix}_skip") or {}
    if isinstance(skip, list):
        skip = {}
    skip = {s: v for s, v in skip.items() if v == mc}  # a crash on an older version doesn't count
    off = set(data.get(f"{prefix}_off") or [])               # switched off by the player
    summary = {"added": [], "updated": [], "unavailable": [], "kept": []}
    for slug in slugs:
        if slug in skip or slug in off:
            continue
        mine = tracked.get(slug)
        if mine and (mods / (mine + ".disabled")).exists():
            off.add(slug)  # switched off in Content: leave it off
            continue
        try:
            version = _best(slug, mc)
        except Exception:
            summary["kept"].append(slug)  # offline: keep what's there
            continue
        if version is None:
            summary["unavailable"].append(slug)
            continue
        file = next((f for f in version["files"] if f.get("primary")), version["files"][0])
        if mine == file["filename"] and (mods / mine).exists():
            continue  # up to date
        have = _installed_ids(mods)
        try:
            main, added = _fetch_with_deps(slug, mc, mods, have, set(tracked.values()), progress)
        except Exception as e:
            print(f"[DART Client] {slug} not installed: {e}")
            continue
        for mid, fn in added:
            if fn != main and mid != "fabric-api":  # Fabric API belongs to the in-game menu too
                tracked[f"dep:{mid}"] = fn
        if main:
            if mine and mine != main and (mods / mine).exists() and mine not in shared:
                (mods / mine).unlink()
            tracked[slug] = main
            (summary["updated"] if mine else summary["added"]).append(slug)
        else:
            summary["kept"].append(slug)  # the player already has their own copy
    # Mods sometimes declare they don't work with a particular version of each other
    # (or of Minecraft). Take out ours until the game would start; the next daily
    # check tries them again, so a fixed release comes back by itself.
    for _ in range(len(tracked) + 1):
        protected = {tracked[slug] for slug in protect if slug in tracked}
        bad = conflicts(mods, mc, set(tracked.values()), ignore, protected) or unmet(mods, list(tracked.values()))
        if not bad:
            break
        for key, fn in list(tracked.items()):
            if fn in bad:
                print(f"[DART Client] not using {fn}: {bad[fn]}")
                if fn not in shared:
                    # missing_ok: one file can be tracked twice (Sodium as a mod and as Iris's library)
                    (mods / fn).unlink(missing_ok=True)
                tracked.pop(key)
                if not key.startswith("dep:"):
                    summary["unavailable"].append(key)
    if prefix == "perf":
        _park_stranded(mods, set(tracked.values()))
    tracked = {k: v for k, v in tracked.items() if (mods / v).exists() or (mods / (v + ".disabled")).exists()}
    inst.update(**{f"{prefix}_files": tracked, f"{prefix}_mc": mc, f"{prefix}_checked": now,
                   f"{prefix}_skip": skip, f"{prefix}_off": sorted(off)})
    if progress and summary["unavailable"]:
        progress(1, 1, f"Not out yet for {mc}: {', '.join(summary['unavailable'])}")
    return summary


# The mod ids of the mods in MODS, for spotting a copy left behind that we no longer track.
OUR_IDS = {"sodium", "c2me", "lithium", "ferritecore", "modernfix", "iris", "entityculling",
           "immediatelyfast", "scalablelux", "clumps"}


def _park_stranded(mods: Path, tracked: set) -> list:
    """One of the FPS pack's mods sitting in the folder untracked (left over from a failed
    install) without a library it needs would stop the game starting: it gets .disabled
    added to its name (nothing is deleted), and comes back once the pack has what it needs."""
    names = [f.name for f in mods.glob("*.jar") if f.name not in tracked]
    parked = []
    for fn, why in unmet(mods, names).items():
        m = _meta(mods / fn) or {}
        if m.get("id") in OUR_IDS:
            try:
                (mods / fn).rename(mods / (fn + ".disabled"))
                parked.append(fn)
                print(f"[DART Client] put aside {fn}: {why}")
            except OSError:
                pass
    return parked


# ------------------------------------------------------------------ crashes

def after_crash(inst, prefix: str = "perf", names=None) -> list:
    """After the game crashed: if a performance mod is named in the crash, switch it
    off for this instance (it'll be tried again when it or the game updates).
    Returns the names of the mods switched off."""
    texts = []
    for f in [inst.log_file] + sorted((inst.game_dir / "crash-reports").glob("*.txt"))[-1:]:
        try:
            texts.append(f.read_text(errors="replace")[-200000:])
        except OSError:
            pass
    text = "\n".join(texts).lower()
    if not text:
        return []
    tracked = dict(inst.data.get(f"{prefix}_files") or {})
    mods = inst.game_dir / "mods"
    blamed = []
    # Fabric's "incompatible mods" message names the mod at fault first:
    # "Mod 'More Culling' (moreculling) 1.0 is incompatible with ... 'Sodium' (sodium)".
    subjects = set(re.findall(r"mod '[^'\n]*' \(([a-z0-9_\-]+)\)[^\n]*?(?:is incompatible|requires)", text))
    text = "\n".join(l for l in text.splitlines()
                     if not re.search(r"mod '[^'\n]*' \([a-z0-9_\-]+\)[^\n]*?(?:is incompatible|requires)", l))
    for slug, name in tracked.items():
        if slug.startswith("dep:"):
            continue
        mid = mod_id(mods / name) if (mods / name).exists() else None
        keys = {k for k in (mid, slug) if k}
        if keys & subjects or any(re.search(rf"(mod|caused by|from|mixin|by) [^\n]{{0,40}}\b{re.escape(k)}\b", text)
               or f"{k}.mixins.json" in text or f"/{k}-" in text for k in keys):
            blamed.append(slug)
    if not blamed:
        return []
    for slug in blamed:
        f = mods / tracked.pop(slug)
        if f.exists():
            f.unlink()
    skip = inst.data.get(f"{prefix}_skip") or {}
    if isinstance(skip, list):
        skip = {}
    for slug in blamed:
        skip[slug] = inst.data["mc_version"]  # tried again on the next Minecraft version
    inst.update(**{f"{prefix}_files": tracked, f"{prefix}_skip": skip})
    labels = {s: n for s, n, _ in (names or MODS)}
    labels.update({m.get("slug"): m.get("title", m.get("slug"))
                   for m in inst.data.get("perf_auto") or [] if isinstance(m, dict)})
    return [labels.get(s, s) for s in blamed]
