"""Validate the Fabric artifacts before attaching a full release."""
import filecmp
import json
import re
from pathlib import Path
from zipfile import ZipFile

client = Path(__file__).resolve().parent
launcher = (client.parent / "peregrine/__init__.py").read_text(encoding="utf-8")
version = re.search(r'^VERSION = "([^"]+)"', launcher, re.MULTILINE).group(1)
targets = {
    line.split()[0]
    for path in (client / "versions").glob("*/targets.txt")
    for line in path.read_text(encoding="utf-8").splitlines()
    if line.strip() and not line.lstrip().startswith("#")
}
dist = client / "dist"
expected = {f"{prefix}-client-{mc}.jar" for prefix in ("dart", "peregrine") for mc in targets}
actual = {path.name for path in dist.glob("*.jar")}
if not targets or expected != actual:
    raise SystemExit(f"Missing {sorted(expected - actual)}, unexpected {sorted(actual - expected)}")

for mc in sorted(targets):
    jar = dist / f"dart-client-{mc}.jar"
    alias = dist / f"peregrine-client-{mc}.jar"
    with ZipFile(jar) as archive:
        meta = json.loads(archive.read("fabric.mod.json"))
        if meta["version"] != version or meta["depends"]["minecraft"] != mc:
            raise SystemExit(f"{jar.name} does not target DART {version} and Minecraft {mc}")
        if "net/peregrine/client/core/TitleMenu.class" not in archive.namelist() or archive.testzip():
            raise SystemExit(f"Incomplete or corrupt archive {jar.name}")
    if not filecmp.cmp(jar, alias, shallow=False):
        raise SystemExit(f"{alias.name} differs from {jar.name}")
print(f"Verified all {len(targets)} Minecraft versions for DART {version}")
