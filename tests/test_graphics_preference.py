import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

with patch("peregrine.storage_migration.migrate"):
    from peregrine.instances import Instance, GRAPHICS_API_OPTION
    from peregrine.performance import write_game_settings


class GraphicsPreferenceTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        (self.folder / "instance.json").write_text(json.dumps({"loader": "fabric", "mc_version": "26.3"}))
        self.instance = Instance(self.folder)
        write_game_settings(self.instance.game_dir, {"version": "4671", "enableVsync": "true"})

    def test_choice_survives_an_unrelated_edit_for_one_startup(self):
        self.instance.save_video_settings({GRAPHICS_API_OPTION: '"vulkan"'})
        self.instance.save_video_settings({"enableVsync": "false"})
        self.assertEqual(Instance(self.folder)._take_graphics_api(), "vulkan")
        self.assertIsNone(Instance(self.folder)._take_graphics_api())
        self.assertIn("version:4671", (self.instance.game_dir / "options.txt").read_text())

    def test_intervening_game_edit_wins(self):
        self.instance.save_video_settings({GRAPHICS_API_OPTION: '"opengl"'})
        write_game_settings(self.instance.game_dir, {GRAPHICS_API_OPTION: '"vulkan"'})
        self.assertIsNone(self.instance._take_graphics_api())
        write_game_settings(self.instance.game_dir, {GRAPHICS_API_OPTION: '"opengl"'})
        self.assertIsNone(self.instance._take_graphics_api())

    def test_default_and_unsupported_choices(self):
        for choice in ('"default"', '"unsupported"'):
            self.instance.save_video_settings({GRAPHICS_API_OPTION: choice})
            self.assertIsNone(self.instance._take_graphics_api())
        self.instance.update(mc_version="1.21.11")
        self.instance.save_video_settings({GRAPHICS_API_OPTION: '"vulkan"'})
        self.assertIsNone(self.instance._take_graphics_api())
