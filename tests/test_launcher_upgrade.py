"""One-time upgrades and later updates, using only temporary player data."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from peregrine import VERSION, updater
from peregrine.storage_migration import migrate


class LauncherUpgradeTest(unittest.TestCase):
    def test_migration_preserves_worlds_layouts_and_conflicts(self):
        for old, new in (("peregrine", "dart-client"), ("Peregrine", "DART Client")):
            with self.subTest(new=new), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                old_data, data = root / "data" / old, root / "data" / new
                old_config, config = root / "config" / old, root / "config" / new
                world = Path("instances/Test/minecraft/saves/World/level.dat")
                layout = Path("instances/Test/minecraft/config/title-layout.txt")
                for file, contents in (
                    (old_data / world, "sample world"),
                    (old_data / layout, "header 0 0.5 0.1"),
                    (old_data / "client/peregrine-client.json", "{}"),
                    (old_config / "accounts.json", "[]"),
                    (old_config / "config.json", "old settings"),
                    (config / "config.json", "new settings"),
                    (old_data / "app/launcher", "old install"),
                ):
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_text(contents, encoding="utf-8")

                migrate(data, config, old_data, old_config, ())
                self.assertEqual((data / world).read_text(), "sample world")
                self.assertEqual((data / layout).read_text(), "header 0 0.5 0.1")
                self.assertEqual((data / "client/dart-client.json").read_text(), "{}")
                self.assertEqual((config / "accounts.json").read_text(), "[]")
                self.assertEqual((config / "config.json").read_text(), "new settings")
                self.assertEqual((old_config / "config.json").read_text(), "old settings")
                self.assertEqual((old_data / "app/launcher").read_text(), "old install")

                # A second launch must leave files created since the first migration alone.
                (old_data / "later.txt").write_text("leave here")
                migrate(data, config, old_data, old_config, ())
                self.assertTrue((old_data / "later.txt").exists())
                self.assertEqual((data / world).read_text(), "sample world")

    def test_dart_checks_its_own_release_and_finds_each_package(self):
        repo = "retakesrunsyou/DART"
        version = f"{int(VERSION.split('.')[0]) + 1}.0.0"
        packages = {
            "windows": "DART-Client-Setup.exe",
            "appimage": "DART-Client-x86_64.AppImage",
            "script": "dart-client-launcher.zip",
        }
        base = f"https://github.com/{repo}/releases/download/v{version}/"
        release = {
            "tag_name": f"v{version}",
            "assets": [{"name": name, "browser_download_url": base + name} for name in packages.values()],
        }
        for kind, filename in packages.items():
            with self.subTest(kind=kind), patch.object(updater, "kind", return_value=kind), \
                    patch.object(updater.net, "get_json", return_value=release) as get:
                self.assertEqual(updater.check()["url"], base + filename)
                self.assertEqual(get.call_args.args[0], f"https://api.github.com/repos/{repo}/releases/latest")
                get.return_value = dict(release, tag_name=f"v{VERSION}")
                self.assertIsNone(updater.check())
