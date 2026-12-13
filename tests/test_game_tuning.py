import unittest
from unittest.mock import patch

# Keep launcher initialization from moving any user files during test discovery.
with patch("peregrine.storage_migration.migrate"):
    from peregrine import game


class GameTuningTest(unittest.TestCase):
    def flags(self, memory, java=21, gc="g1", available=6000, threads=8):
        settings = dict(max_memory_mb=memory, min_memory_mb=1024, gc=gc)
        info = {"ram_available_mb": available, "cpu_threads": threads}
        with patch.object(game.hardware, "detect_system", return_value=info):
            return game.jvm_tuning(settings, java)

    def test_small_heaps_can_adapt_to_frame_budget(self):
        for memory in (2048, 2560, 3072):
            with self.subTest(memory=memory):
                flags = self.flags(memory)
                self.assertIn(f"-Xmx{memory}M", flags)
                self.assertIn("-XX:+UseG1GC", flags)
                self.assertIn("-XX:MaxGCPauseMillis=12", flags)
                self.assertFalse(any(f.startswith(("-XX:G1NewSizePercent=", "-XX:G1HeapRegionSize="))
                                     for f in flags))

    def test_four_threads_with_large_heap(self):
        flags = self.flags(4608, threads=4, gc="auto")
        self.assertIn("-XX:MaxGCPauseMillis=12", flags)
        self.assertIn("-Xmx4608M", flags)

    def test_no_pretouch_when_memory_is_tight(self):
        flags = self.flags(2048, available=2700)
        self.assertIn("-Xms1024M", flags)
        self.assertNotIn("-XX:+AlwaysPreTouch", flags)

    def test_other_profiles_keep_their_collector(self):
        zgc = self.flags(3072, gc="zgc")
        self.assertIn("-XX:+UseZGC", zgc)
        self.assertFalse(any("G1" in f or "MaxGCPauseMillis" in f for f in zgc))
        for memory, java in ((4096, 21), (2048, 17)):
            flags = self.flags(memory, java)
            self.assertIn("-XX:+UseG1GC", flags)
            self.assertIn("-XX:MaxGCPauseMillis=40", flags)
