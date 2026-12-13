import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile, ZIP_DEFLATED

sys.path.insert(0, str(Path(__file__).parent))
import verify_compact_apk


class CompactApkVerifierTest(unittest.TestCase):
    def write_apk(self, path: Path, profile_metadata: bytes, dex: bytes = b"dex-payload") -> None:
        with ZipFile(path, "w", compression=ZIP_DEFLATED) as apk:
            apk.writestr("lib/arm64-v8a/libgaga.so", b"arm64-native")
            apk.writestr("lib/armeabi-v7a/libgaga.so", b"arm32-native")
            apk.writestr("classes.dex", dex)
            apk.writestr("assets/dexopt/baseline.profm", profile_metadata)

    def test_generated_dexopt_metadata_may_differ_but_payload_must_match(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal")
            self.write_apk(compact, b"profile-compact")
            def fake_aapt(args, text=True):
                if args[1:3] == ["dump", "xmltree"]:
                    return "A: android:extractNativeLibs (type 0x12)0xffffffff"
                return "package: name='app.gagachat' versionCode='93' versionName='2.11.2'"
            with patch.object(verify_compact_apk.subprocess, "check_output", side_effect=fake_aapt):
                result = verify_compact_apk.verify(normal, compact, "aapt")
            self.assertEqual(result["native_libraries"], 2)
            self.assertEqual(result["abi"], ["arm64-v8a", "armeabi-v7a"])

    def test_changed_executable_payload_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            normal = Path(temp) / "normal.apk"
            compact = Path(temp) / "compact.apk"
            self.write_apk(normal, b"profile-normal", dex=b"dex-original")
            self.write_apk(compact, b"profile-compact", dex=b"dex-changed")
            with self.assertRaisesRegex(AssertionError, "Payload changed: classes.dex"):
                verify_compact_apk.verify(normal, compact, "aapt")


if __name__ == "__main__":
    unittest.main()
