"""Launcher previews using the Qt offscreen platform and disposable pictures."""

import os
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

from PySide6.QtCore import QEvent, QSize, Qt
from PySide6.QtGui import QImage, QPainter
from PySide6.QtWidgets import QApplication, QLabel, QScrollArea

from peregrine.ui import clips_page, locker_page, profile_page
from peregrine.ui.theme import Theme


class LauncherPreviewTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = QApplication.instance() or QApplication(["test", "-platform", "offscreen"])

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.addCleanup(self.settle)

    def settle(self):
        for _ in range(3):
            self.app.processEvents()
            self.app.sendPostedEvents(None, QEvent.DeferredDelete)

    def picture(self, w, h):
        path = self.root / "picture.png"
        image = QImage(w, h, QImage.Format_RGB32)
        image.fill(Qt.black)
        p = QPainter(image)
        p.fillRect(w // 4, h // 4, w // 2, h // 2, Qt.yellow)
        p.end()
        self.assertTrue(image.save(str(path)))
        return path

    def pause_preview_pool(self):
        pool = patch.object(clips_page, "QThreadPool")
        self.addCleanup(pool.stop)
        jobs = []
        pool.start().globalInstance.return_value.start.side_effect = jobs.append
        return jobs

    def test_clip_resize_keeps_cards_and_bounds_background_jobs(self):
        jobs = self.pause_preview_pool()
        video = self.root / "sample.mp4"
        video.touch()
        page = clips_page.ClipsPage()
        self.addCleanup(page.deleteLater)
        with patch.object(clips_page, "clip_files", return_value=[video] * 6) as scan, \
                patch.object(clips_page.ffmpeg_tool, "find", return_value=True):
            page.resize(760, 600)
            page.show()
            self.settle()
            original = tuple(page.cards)
            narrow = original[2].pos()
            self.assertGreater(narrow.y(), 0)
            page.resize(1280, 600)
            self.settle()
            self.assertEqual(original[2].y(), 0)
            page.resize(760, 600)
            self.settle()
            self.assertEqual(original[2].pos(), narrow)
            self.assertEqual(tuple(page.cards), original)
            scan.assert_called_once()
            self.assertEqual(len(jobs), 2)
        with patch.object(clips_page, "make_thumb", side_effect=OSError), \
                patch.object(clips_page.ffmpeg_tool, "duration", return_value=65):
            jobs.pop(0)()
            self.settle()
            self.assertEqual(original[0].badge, "1:05")
            self.assertEqual(len(jobs), 2)

    def test_only_visible_screenshots_load_and_stale_jobs_are_ignored(self):
        jobs = self.pause_preview_pool()
        shot = self.picture(64, 32)
        page = clips_page.ClipsPage()
        self.addCleanup(page.deleteLater)
        page.resize(760, 580)
        page.tab = "shots"
        with patch.object(clips_page, "screenshot_files", return_value=[(shot, "Test")] * 24), \
                patch.object(clips_page, "clip_files", return_value=[]), \
                patch.object(clips_page.ffmpeg_tool, "find", return_value=True), \
                patch.object(clips_page, "_thumbnail", wraps=clips_page._thumbnail) as decode:
            page.show()
            self.settle()
            self.assertEqual(len(jobs), 2)
            self.assertFalse(page.cards[-1].requested)
            bar = page.findChild(QScrollArea).verticalScrollBar()
            bar.setValue(bar.maximum())
            self.settle()
            jobs.pop(0)()
            jobs.pop(0)()
            self.settle()
            decode.assert_not_called()
            self.assertEqual(len(jobs), 2)
            self.assertTrue(all(not card.visibleRegion().isEmpty() for card in page._active.values()))
            jobs.pop(0)()
            self.settle()
            self.assertTrue(any(c.pix for c in page.cards[-6:]))
            page.show_tab("clips")
            self.settle()
            for run in jobs:
                run()
            self.settle()
            decode.assert_called_once()
            self.assertFalse(page._active)
            page.show_tab("shots")
            jobs.clear()
            self.settle()
            self.assertEqual(len(jobs), 2)
            page.hide()
            for run in jobs:
                run()
            self.settle()
            self.assertFalse(page._waiting)
            self.assertFalse(page._active)
            decode.assert_called_once()

    def test_offscreen_previews_are_bounded_and_reload_when_exposed(self):
        jobs = self.pause_preview_pool()
        shot = self.picture(64, 32)
        page = clips_page.ClipsPage()
        self.addCleanup(page.deleteLater)
        page.resize(760, 580)
        page.tab = "shots"

        def drain():
            self.settle()
            for _ in range(len(page.cards)):
                if not jobs:
                    return
                jobs.pop(0)()
                self.settle()
            self.assertFalse(jobs)

        with patch.object(clips_page, "OFFSCREEN_PREVIEWS", 2), \
                patch.object(clips_page, "screenshot_files", return_value=[(shot, "Test")] * 24):
            page.show()
            drain()
            first = page.cards[0]
            self.assertIsNotNone(first.pix)
            bar = page.findChild(QScrollArea).verticalScrollBar()
            bar.setValue(bar.maximum())
            drain()
            self.assertIsNone(first.pix)
            hidden = [c for c in page.cards if c.visibleRegion().isEmpty() and c.pix is not None]
            self.assertEqual(len(hidden), 2)
            self.assertTrue(all(c.pix is not None for c in page.cards if not c.visibleRegion().isEmpty()))
            bar.setValue(0)
            drain()
            self.assertIsNotNone(first.pix)
            page.hide()
            self.assertTrue(all(c.pix is None for c in page.cards))

    def test_clip_thumbnail_cache_refreshes_replaced_video(self):
        video = self.root / "changed.mp4"
        video.write_bytes(b"before")

        def fake_ffmpeg(args, **_):
            Path(args[-1]).write_bytes(video.read_bytes())

        with patch.object(clips_page, "THUMBS", self.root / "cache"), \
                patch.object(clips_page.ffmpeg_tool, "run", side_effect=fake_ffmpeg) as ffmpeg:
            self.assertEqual(clips_page.make_thumb(video).read_bytes(), b"before")
            clips_page.make_thumb(video)
            ffmpeg.assert_called_once()
            video.write_bytes(b"after")
            os.utime(video, (100000, 100000))
            self.assertEqual(clips_page.make_thumb(video).read_bytes(), b"after")
            self.assertEqual(ffmpeg.call_count, 2)

    def test_thumbnail_keeps_center_and_leaves_full_picture_intact(self):
        for w, h in ((1440, 720), (720, 1440)):
            path = self.picture(w, h)
            thumb = clips_page._thumbnail(path, QSize(428, 232))
            self.assertEqual(thumb.size(), QSize(428, 232))
            self.assertEqual(thumb.pixelColor(214, 116), Qt.yellow)
            self.assertEqual(QImage(str(path)).size(), QSize(w, h))

    def test_cape_uses_front_panels_and_pauses_when_hidden(self):
        path = self.picture(512, 256)
        with patch.object(Theme, "animations", True):
            card = locker_page.CapeCard("Test", "", None, [path, path], 100)
            self.addCleanup(card.deleteLater)
            self.assertEqual(card.frames[0].size(), QSize(80, 128))
            self.assertFalse(card._timer.isActive())
            for _ in range(2):
                card.show()
                self.settle()
                self.assertTrue(card._timer.isActive())
                card.hide()
                self.assertFalse(card._timer.isActive())
        with patch.object(Theme, "animations", False):
            card.show()
            self.settle()
            self.assertFalse(card._timer.isActive())

    def test_locker_keeps_selection_and_focus_while_reflowing(self):
        page = locker_page.LockerPage()
        self.addCleanup(page.deleteLater)
        with patch.object(Theme, "animations", False), patch.object(page, "render") as rebuild:
            cards = [locker_page.CapeCard(str(i), "", None) for i in range(8)]
            page._grid("", cards)
            page.grid_col.addStretch()
            page.resize(800, 600)
            page.show()
            self.settle()
            cards[1].set_selected(True)
            cards[1].setFocus()
            self.assertGreater(cards[3].y(), 0)
            page.resize(1100, 600)
            self.settle()
            self.assertEqual(cards[3].y(), 0)
            self.assertIs(page.focusWidget(), cards[1])
            self.assertTrue(cards[1].selected)
            rebuild.assert_not_called()

    def test_player_preview_waits_for_a_skin(self):
        view = locker_page.SkinView()
        self.addCleanup(view.deleteLater)
        with patch.object(Theme, "animations", True):
            view.show()
            self.assertFalse(view.timer.isActive())
            view.set_skin(self.picture(64, 64).read_bytes(), False)
            self.assertTrue(view.timer.isActive())
            view.hide()
            self.assertFalse(view.timer.isActive())

    def test_collector_selection_round_trip(self):
        from peregrine import config
        from peregrine.ui.pages import SettingsPage
        from peregrine.ui.widgets import Segmented

        saved = dict(config.DEFAULTS, gc="g1")
        with patch.object(config, "load", side_effect=saved.copy), patch.object(config, "save", side_effect=saved.update):
            page = SettingsPage()
            self.addCleanup(page.deleteLater)
            collector = next(s for s in page.findChildren(Segmented) if "zgc" in s.buttons)
            self.assertTrue(collector.buttons["g1"].isChecked())
            for choice in ("zgc", "auto", "g1"):
                collector.buttons[choice].click()
                self.assertEqual(saved["gc"], choice)

    def test_library_labels_the_low_and_tolerates_incomplete_stats(self):
        inst = SimpleNamespace(folder=self.root, game_dir=self.root, data={}, name="Test")
        stats = self.root / "peregrine-stats.json"
        for contents in ('{"avg_fps": 140}', '[]', '{"avg_fps": 120, "low_fps": null}'):
            stats.write_text(contents)
            self.assertIsNone(profile_page._stats(inst))
        stats.write_text('{"avg_fps": 140, "low_fps": 80}')
        with patch.object(profile_page.instances, "all_instances", return_value=[inst]), \
                patch.object(profile_page.performance, "MODS", []):
            page = profile_page.LibraryPage()
            self.addCleanup(page.deleteLater)
            page.show_instance(inst)
            self.assertIn("Sampled low", [w.text() for w in page.findChildren(QLabel)])
            stats.write_text('{"avg_fps":140,"low_fps":80,"frames":8400,"measured_ms":60000,'
                             '"frames_25ms":9,"frames_50ms":2}')
            page.show_instance(inst)
            labels = page.findChildren(QLabel)
            self.assertIn("Average FPS 140", [w.accessibleName() for w in labels])
            label = next(w for w in labels if w.accessibleName() == "1% low 80")
            self.assertIn("8,400 frames measured over 1m 00s", label.toolTip())
            self.assertIn("9 took at least 25 ms, including 2 at 50 ms", label.toolTip())

    def test_library_counts_files_and_keeps_switches_visible(self):
        mods = self.root / "mods"
        mods.mkdir()
        (mods / "one.jar").touch()
        (mods / "two.jar.disabled").touch()
        data = {"loader": "fabric", "perf_files": {k: k + ".jar" for k in ("one", "two", "three")}}
        inst = SimpleNamespace(folder=self.root, game_dir=self.root, data=data, name="Test")
        entries = [(key, key.title(), "Long description " * 10) for key in data["perf_files"]]
        with patch.object(profile_page.instances, "all_instances", return_value=[inst]), \
                patch.object(profile_page.performance, "MODS", entries), patch.object(profile_page.workers, "run"):
            page = profile_page.LibraryPage()
            self.addCleanup(page.deleteLater)
            page.show_instance(inst)
            page.resize(640, 516)
            page.show()
            self.settle()
            self.assertIn("1 ready · 1 pending", [w.text() for w in page.findChildren(QLabel)])
            rows = page.findChildren(profile_page.ModRow)
            self.assertEqual([r.check.isChecked() for r in rows], [True, False, True])
            for row in rows:
                self.assertFalse(row.version.isVisible())
                self.assertTrue(row.check.isVisible())
                self.assertLess(row.check.geometry().right(), page.list_body.width())
            page.resize(936, 644)
            self.settle()
            self.assertTrue(all(r.version.isVisible() for r in rows))
