import os
import unittest

import memory_probe


class MemoryProbeTest(unittest.TestCase):
    def test_vm_stat_excludes_file_cache(self):
        data = """Mach Virtual Memory Statistics: (page size of 16384 bytes)
Anonymous pages: 100.
Pages purgeable: 10.
Pages wired down: 20.
Pages occupied by compressor: 5.
File-backed pages: 900.
"""
        used, compressed = memory_probe.parse_vm_stat(data)
        self.assertEqual(used, 115 * 16384)
        self.assertEqual(compressed, 5 * 16384)

    def test_swap_units_and_missing(self):
        self.assertEqual(memory_probe.parse_swap("total = 4G used = 1.5G free = 2.5G"), 1610612736)
        self.assertIsNone(memory_probe.parse_swap("unavailable"))

    def test_footprint_bytes_and_formatted(self):
        self.assertEqual(memory_probe.parse_footprint("phys_footprint: 9000 MB"), 9000 * 1024**2)
        self.assertEqual(memory_probe.parse_footprint("phys_footprint: 9,437,184,000 bytes"), 9437184000)
        self.assertIsNone(memory_probe.parse_footprint("no permission"))

    def test_summary_keeps_unknown_swap_unknown(self):
        samples = [dict(process_rss_bytes=100, system_used_bytes=500, system_available_bytes=500,
                        system_total_bytes=1000, compressed_bytes=None, swap_used_bytes=None, pressure=None),
                   dict(error="OSError")]
        result = memory_probe.summarize(samples)
        self.assertEqual(result["errors"], 1)
        self.assertEqual(result["min_available_fraction"], .5)
        self.assertIsNone(result["swap_growth_bytes"])
        self.assertFalse(result["pressure_observed"])

    def test_swap_peak_growth_includes_recovered_spike(self):
        rows = [dict(swap_used_bytes=v, pressure="normal") for v in (100, 300, 150)]
        self.assertEqual(memory_probe.summarize(rows)["swap_growth_bytes"], 200)

    def test_native_self_process_snapshot(self):
        row = memory_probe.snapshot(os.getpid())
        self.assertNotIn("error", row)
        self.assertGreater(row["process_rss_bytes"], 0)
        self.assertGreater(row["system_total_bytes"], 0)
        self.assertLessEqual(row["system_available_bytes"], row["system_total_bytes"])


if __name__ == "__main__":
    unittest.main()
