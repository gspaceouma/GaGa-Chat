"""Google Play Advertising ID policy for the GaGa Android release."""
from pathlib import Path
import unittest

MANIFEST = Path(__file__).resolve().parents[1] / "app/src/main/AndroidManifest.xml"


class PlayAdvertisingIdPolicyTests(unittest.TestCase):
    def test_transitive_advertising_id_permission_is_removed(self) -> None:
        manifest = MANIFEST.read_text(encoding="utf-8")
        self.assertIn(
            'android:name="com.google.android.gms.permission.AD_ID"',
            manifest,
        )
        self.assertIn(
            'tools:node="remove"',
            manifest,
            "GaGa does not use Advertising ID; SDK-contributed permission must be removed",
        )

    def test_analytics_collection_is_opt_in_by_default(self) -> None:
        manifest = MANIFEST.read_text(encoding="utf-8")
        self.assertIn('android:name="firebase_analytics_collection_enabled"', manifest)
        self.assertIn('android:value="false"', manifest)


if __name__ == "__main__":
    unittest.main()
