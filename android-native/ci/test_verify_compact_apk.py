"""Regression tests for compact APK payload equivalence checks."""
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile, ZIP_DEFLATED

sys.path.insert(0, str(Path(__file__).parent))
import verify_compact_apk


class CompactApkVerifierTest(unittest.TestCase):
    def write_apk(
        self,
        path: Path,
        profile: bytes,
        profm: bytes,
        dex: bytes = b"dex-payload",
        include_asset: bool = True,
    ) -> None:
        with ZipFile(path, "w", compression=ZIP_DEFLATED) as apk:
            apk.writestr("lib/arm64-v8a/libgaga.so", b"arm64-native")
            apk.writestr("lib/armeabi-v7a/libgaga.so", b"arm32-native")
            apk.writestr("classes.dex", dex)
            apk.writestr("assets/dexopt/baseline.prof", profile)
            apk.writestr("assets/dexopt/baseline.profm", profm)
            if include_asset:
                apk.writestr("assets/models/model.bin", b"application-payload")

    @staticmethod
    def fake_aapt(args, text=True):
        if args[1:3] == ["dump", "xmltree"]:
            return "A: android:extractNativeLibs (type 0x12)0xffffffff"
        return "package: name='app.gagachat' versionCode='93' versionName='2.11.2'"

    def test_generated_art_metadata_may_differ_but_application_payload_matches(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal", b"profm-normal")
            self.write_apk(compact, b"profile-compact", b"profm-compact")
            with patch.object(verify_compact_apk.subprocess, "check_output", side_effect=self.fake_aapt):
                result = verify_compact_apk.verify(normal, compact, "aapt")
            self.assertEqual(result["native_libraries"], 2)
            self.assertEqual(result["abi"], ["arm64-v8a", "armeabi-v7a"])

    def test_changed_executable_payload_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal", b"profm-normal", dex=b"dex-original")
            self.write_apk(compact, b"profile-compact", b"profm-compact", dex=b"dex-changed")
            with patch.object(verify_compact_apk.subprocess, "check_output", side_effect=self.fake_aapt):
                with self.assertRaisesRegex(AssertionError, "Payload changed: classes.dex"):
                    verify_compact_apk.verify(normal, compact, "aapt")

    def test_only_regenerated_art_metadata_is_ignored_by_payload_path_comparison(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal", b"profm-normal")
            self.write_apk(compact, b"profile-compact", b"profm-compact")
            with ZipFile(normal) as base, ZipFile(compact) as small:
                base_paths = verify_compact_apk.relevant_payload_paths(base)
                compact_paths = verify_compact_apk.relevant_payload_paths(small)
            self.assertEqual(base_paths, compact_paths)
            self.assertIn("classes.dex", base_paths)
            self.assertIn("assets/models/model.bin", base_paths)
            self.assertNotIn("assets/dexopt/baseline.prof", base_paths)
            self.assertNotIn("assets/dexopt/baseline.profm", base_paths)

    def test_missing_application_asset_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal", b"profm-normal", include_asset=True)
            self.write_apk(compact, b"profile-compact", b"profm-compact", include_asset=False)
            with patch.object(verify_compact_apk.subprocess, "check_output", side_effect=self.fake_aapt):
                with self.assertRaisesRegex(AssertionError, "Compact APK lost payload files"):
                    verify_compact_apk.verify(normal, compact, "aapt")


if __name__ == "__main__":
    unittest.main()
