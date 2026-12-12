"""Move existing user files into DART Client's storage folders without overwriting."""

import json
import os
from pathlib import Path


MARKER = ".dart-client-storage-v1.json"


def _move_or_merge(source: Path, target: Path) -> None:
    """Move a path when free; otherwise move only non-conflicting children."""
    if not source.exists():
        return
    if not target.exists():
        try:
            os.replace(source, target)
            return
        except OSError:
            # Different mounts can prevent an atomic move; merge below instead.
            pass
    if source.is_dir() and target.is_dir():
        try:
            children = list(source.iterdir())
        except OSError:
            return
        for child in children:
            _move_or_merge(child, target / child.name)


def migrate(data: Path, config: Path, legacy_data: Path, legacy_config: Path,
            media: tuple[tuple[Path, Path], ...]) -> None:
    """Move legacy folders once. Existing destination files always take precedence."""
    marker = config / MARKER
    if marker.is_file():
        return
    config.mkdir(parents=True, exist_ok=True)
    _move_or_merge(legacy_config, config)
    # Linux keeps the currently running install under the old data root until its
    # installer has completed the transition. Move user data alongside it.
    if legacy_data.is_dir():
        data.mkdir(parents=True, exist_ok=True)
        try:
            children = list(legacy_data.iterdir())
        except OSError:
            children = []
        for child in children:
            if child.name == "app":
                continue
            _move_or_merge(child, data / child.name)
    old_client_settings = data / "client" / "peregrine-client.json"
    new_client_settings = data / "client" / "dart-client.json"
    _move_or_merge(old_client_settings, new_client_settings)
    for old, new in media:
        _move_or_merge(old, new)
    temporary = marker.with_suffix(".tmp")
    temporary.write_text(json.dumps({"version": 1}, separators=(",", ":")), encoding="utf-8")
    os.replace(temporary, marker)
