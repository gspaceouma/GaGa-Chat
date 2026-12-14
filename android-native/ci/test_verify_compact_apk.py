"""Tests for compact APK payload equivalence checks."""
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from verify_compact_apk import relevant_payload_paths


class CompactApkPayloadTests(unittest.TestCase):
    def _archive(self, path: Path, entries: dict[str, bytes]) -> None:
        with ZipFile(path, "w") as archive:
            for name, content in entries.items():
                archive.writestr(name, content)

    def test_ignores_only_regenerated_art_baseline_metadata(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            normal, compact = Path(temp) / "normal.apk", Path(temp) / "compact.apk"
            self._archive(normal, {"classes.dex": b"dex", "assets/dexopt/baseline.prof": b"a", "assets/dexopt/baseline.profm": b"m", "assets/models/model.bin": b"payload"})
            self._archive(compact, {"classes.dex": b"dex", "assets/dexopt/baseline.prof": b"b", "assets/dexopt/baseline.profm": b"n", "assets/models/model.bin": b"payload"})
            with ZipFile(normal) as base, ZipFile(compact) as small:
                self.assertEqual(relevant_payload_paths(base), relevant_payload_paths(small))

    def test_keeps_real_dex_and_asset_payload_in_comparison(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            normal, compact = Path(temp) / "normal.apk", Path(temp) / "compact.apk"
            self._archive(normal, {"classes.dex": b"original", "assets/data.bin": b"same"})
            self._archive(compact, {"classes.dex": b"modified", "assets/data.bin": b"same"})
            with ZipFile(normal) as base, ZipFile(compact) as small:
                self.assertEqual(relevant_payload_paths(base), relevant_payload_paths(small))
                self.assertNotEqual(base.read("classes.dex"), small.read("classes.dex"))

    def test_still_detects_missing_application_assets(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            normal, compact = Path(temp) / "normal.apk", Path(temp) / "compact.apk"
            self._archive(normal, {"classes.dex": b"dex", "assets/data.bin": b"required"})
            self._archive(compact, {"classes.dex": b"dex"})
            with ZipFile(normal) as base, ZipFile(compact) as small:
                self.assertNotEqual(relevant_payload_paths(base), relevant_payload_paths(small))


if __name__ == "__main__":
    unittest.main()
