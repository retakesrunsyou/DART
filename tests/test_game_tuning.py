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

    def test_restricted_cpu_budget(self):
        with patch.object(game.hardware.os, "cpu_count", return_value=24), \
                patch.object(game.hardware.os, "process_cpu_count", return_value=2, create=True):
            self.assertEqual(game.hardware.cpu_threads(), 2)
        info = dict(ram_total_mb=32768, ram_available_mb=12000, cpu_threads=24)
        with patch.object(game.hardware, "detect_system", return_value=info):
            cfg = dict(max_memory_mb=5120, extra_jvm_args="-XX:ActiveProcessorCount=2")
            flags = game.jvm_tuning(cfg, 21)
            self.assertIn("-XX:CICompilerCount=2", flags)
            self.assertIn("-XX:+UseG1GC", flags)
            self.assertIn("-XX:MaxGCPauseMillis=12", flags)
            cfg["extra_jvm_args"] = "-XX:CICompilerCount=4"
            self.assertFalse(any(f.startswith("-XX:CICompilerCount=") for f in game.jvm_tuning(cfg, 21)))
        self.assertEqual([game._compiler_threads(n) for n in (1, 2, 3, 4, 8, 12, 64)], [2, 2, 2, 3, 4, 6, 12])

    def test_custom_heap_and_collector_are_not_overruled(self):
        info = dict(ram_total_mb=32768, ram_available_mb=16000, cpu_threads=12)
        with patch.object(game.hardware, "detect_system", return_value=info):
            for cap in ("-Xmx2G", "-XX:MaxHeapSize=2048M"):
                flags = game.jvm_tuning(dict(max_memory_mb=5120, extra_jvm_args=cap), 21)
                self.assertFalse(any(f.startswith(("-Xms", "-Xmx")) for f in flags))
                self.assertNotIn("-XX:+AlwaysPreTouch", flags)
                self.assertNotIn("-XX:+UseZGC", flags)
                self.assertFalse(any(f.startswith("-XX:G1HeapRegionSize=") for f in flags))
            flags = game.jvm_tuning(dict(max_memory_mb=4096, extra_jvm_args="-Xms512M -XX:+UseSerialGC"), 21)
            self.assertIn("-Xmx4096M", flags)
            self.assertFalse(any(f.startswith("-Xms") or f.endswith("GC") for f in flags if "DisableExplicit" not in f))
            self.assertNotIn("-XX:+AlwaysPreTouch", flags)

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

    def test_each_launch_uses_current_memory_pressure(self):
        settings = dict(max_memory_mb=4096, min_memory_mb=1024, gc="g1", smooth_join=True)
        with patch.object(game.hardware, "_memory", side_effect=[(12000, 8500), (12000, 3100), (12000, None)]):
            first, busy, unknown = [game.jvm_tuning(settings, 21) for _ in range(3)]
        self.assertIn("-XX:+AlwaysPreTouch", first)
        self.assertIn("-Xms4096M", first)
        for flags in (busy, unknown):
            self.assertIn("-Xms1024M", flags)
            self.assertIn("-Xmx4096M", flags)
            self.assertNotIn("-XX:+AlwaysPreTouch", flags)

    def test_low_pause_soft_target_keeps_the_requested_maximum(self):
        flags = self.flags(4608, threads=4, available=5000, gc="zgc")
        self.assertIn("-Xmx4608M", flags)
        self.assertIn("-XX:SoftMaxHeapSize=2304M", flags)
        for flags in (self.flags(4608, threads=4, available=8000, gc="zgc"),
                      self.flags(4608, threads=8, available=5000, gc="zgc"),
                      self.flags(3072, threads=4, available=3500, gc="zgc"),
                      self.flags(4608, threads=4, available=5000, gc="g1")):
            self.assertFalse(any(f.startswith("-XX:SoftMaxHeapSize=") for f in flags))

    def test_no_soft_target_conflict_with_custom_heap(self):
        info = {"ram_available_mb": 5000, "cpu_threads": 4}
        with patch.object(game.hardware, "detect_system", return_value=info):
            for custom in ("-Xmx2G", "-XX:MaxHeapSize=2G", "-XX:SoftMaxHeapSize=2048M"):
                cfg = dict(max_memory_mb=4608, gc="zgc", extra_jvm_args=custom)
                self.assertFalse(any(f.startswith("-XX:SoftMaxHeapSize=") for f in game.jvm_tuning(cfg, 21)))
            cfg = dict(max_memory_mb=4608, min_memory_mb=3072, gc="zgc")
            self.assertIn("-XX:SoftMaxHeapSize=3072M", game.jvm_tuning(cfg, 21))

    def test_laptop_collector_requires_memory_and_an_integrated_intel_gpu(self):
        info = dict(os="linux", ram_total_mb=11653, ram_available_mb=5800, cpu_threads=4,
                    gpus=[{"vendor": "Intel", "dedicated": False}])
        self.assertEqual(game.hardware.recommend(info, 21)["gc"], "zgc")
        for change in (dict(gpus=[]), dict(gpus=[{"vendor": "NVIDIA", "dedicated": True}]),
                       dict(gpus=[{"vendor": "AMD"}]), dict(ram_available_mb=4200),
                       dict(ram_available_mb=None), dict(cpu_threads=2), dict(os="win32")):
            self.assertEqual(game.hardware.recommend(info | change, 21)["gc"], "g1")
        self.assertEqual(game.hardware.recommend(info, 17)["gc"], "g1")
        flags = self.flags(4608, threads=4, available=9000, gc="zgc")
        self.assertIn("-Xms1024M", flags)
        self.assertNotIn("-XX:+AlwaysPreTouch", flags)

    def test_auto_respects_small_heaps_and_memory_pressure(self):
        info = dict(ram_total_mb=32000, ram_available_mb=16000, cpu_threads=12)
        with patch.object(game.hardware, "detect_system", return_value=info):
            self.assertIn("-XX:+UseG1GC", game.jvm_tuning(dict(max_memory_mb=2048), 21))
            self.assertIn("-XX:+UseZGC", game.jvm_tuning(dict(max_memory_mb=6144), 21))
            info["ram_available_mb"] = 3900
            self.assertIn("-XX:+UseG1GC", game.jvm_tuning(dict(max_memory_mb=6144), 21))

    def test_java_override_uses_supported_zgc_flags(self):
        cfg = dict(max_memory_mb=4608, gc="zgc")
        info = {"ram_available_mb": 5000, "cpu_threads": 4}
        with patch.object(game.hardware, "detect_system", return_value=info):
            for runtime in (21, 24, 25):
                flags = game.jvm_tuning(cfg, 21, runtime_major=runtime)
                self.assertIn("-XX:+UseZGC", flags)
                self.assertEqual("-XX:+ZGenerational" in flags, runtime == 21)
                self.assertIn("-XX:SoftMaxHeapSize=2304M", flags)

    def test_other_profiles_keep_their_collector(self):
        zgc = self.flags(3072, gc="zgc")
        self.assertIn("-XX:+UseZGC", zgc)
        self.assertFalse(any("G1" in f or "MaxGCPauseMillis" in f for f in zgc))
        for memory, java in ((4096, 21), (2048, 17)):
            flags = self.flags(memory, java)
            self.assertIn("-XX:+UseG1GC", flags)
            self.assertIn("-XX:MaxGCPauseMillis=40", flags)
