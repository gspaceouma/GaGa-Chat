"""Invalid public artifacts must fail before Firebase credentials are used."""
import hashlib
import importlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
# These tests stop before OAuth; do not require its optional crypto dependency.
with mock.patch.dict(sys.modules, {"google_release_identity": mock.Mock()}):
    deployment = importlib.import_module("deploy_verified_release")


class DeploymentGateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "hosting/public/app-updates").mkdir(parents=True)
        (self.root / "android-native/ci").mkdir(parents=True)
        self.payload = b"downloaded artifact fixture"
        self.pin = "d" * 64
        self.manifest = {
            "packageName": "gagachat.app", "latestVersionName": "2.8.20", "latestVersionCode": 75,
            "channels": {"apk": {
                "versionCode": 75,
                "url": "https://github.com/omarouma/GaGa/releases/download/android-2.8.20/GaGa-2.8.20-release.apk",
                "sha256": hashlib.sha256(self.payload).hexdigest(), "sizeBytes": len(self.payload),
            }},
        }
        (self.root / "firebase.json").write_text(json.dumps({"hosting": {"site": "oumaga-chat-app", "public": "hosting/public"}}))
        (self.root / "android-native/ci/direct-apk-signing-public.json").write_text(json.dumps({"sha256": self.pin}))

    def run_rejected(self, outputs=()):
        (self.root / "hosting/public/app-updates/android.json").write_text(json.dumps(self.manifest))
        with mock.patch.object(deployment, "ROOT", self.root), \
                mock.patch.object(deployment.urllib.request, "urlopen", return_value=io.BytesIO(self.payload)), \
                mock.patch.object(deployment.shutil, "which", side_effect=lambda name: name), \
                mock.patch.object(deployment.subprocess, "check_output", side_effect=outputs), \
                mock.patch.object(deployment, "google_token") as credential:
            with self.assertRaises(AssertionError):
                deployment.deploy(publish=True)
            credential.assert_not_called()

    def test_tampered_download_cannot_reach_authenticated_deployment(self):
        self.manifest["channels"]["apk"]["sha256"] = "a" * 64
        self.run_rejected()

    def test_correct_hash_with_wrong_signing_key_cannot_publish(self):
        self.run_rejected(["Signer #1 certificate SHA-256 digest: " + "a" * 64])

    def test_correct_signer_with_wrong_package_cannot_publish(self):
        self.run_rejected([
            "Signer #1 certificate SHA-256 digest: " + self.pin,
            "package: name='other.app' versionCode='75' versionName='2.8.20'",
        ])

    # ---- Rollback guard ----

    def run_guard(self, live):
        """Drive deploy() past artifact verification with the given live manifests."""
        (self.root / "hosting/public/app-updates/android.json").write_text(json.dumps(self.manifest))

        def fake_urlopen(url, timeout=0):
            if "app-updates" in url:
                if url in live:
                    return io.BytesIO(json.dumps(live[url]).encode())
                raise deployment.urllib.error.URLError("name does not resolve")
            return io.BytesIO(self.payload)

        outputs = [
            "Signer #1 certificate SHA-256 digest: " + self.pin,
            "package: name='gagachat.app' versionCode='75' versionName='2.8.20'",
        ]
        with mock.patch.object(deployment, "ROOT", self.root), \
                mock.patch.object(deployment.urllib.request, "urlopen", side_effect=fake_urlopen), \
                mock.patch.object(deployment.shutil, "which", side_effect=lambda name: name), \
                mock.patch.object(deployment.subprocess, "check_output", side_effect=outputs), \
                mock.patch.object(deployment, "google_token") as credential:
            try:
                deployment.deploy(publish=True)
            except AssertionError as raised:
                credential.assert_not_called()
                return str(raised)
            except KeyError as raised:
                # The guard passed and execution reached credential loading,
                # which is as far as a test without Firebase auth can go.
                credential.assert_not_called()
                return f"passed-guard: {raised}"
            raise AssertionError("deploy() neither published nor refused")

    def test_rollback_guard_fails_closed_when_no_live_manifest_is_reachable(self):
        """The guard used to read only the retired custom domain, which has no DNS.

        That made every deploy die with a URLError. It must now say so plainly
        instead of publishing blind.
        """
        message = self.run_guard({})
        self.assertIn("no live manifest reachable", message)

    def test_rollback_guard_compares_against_the_live_version(self):
        """A live manifest newer than the repo copy must block the deploy."""
        message = self.run_guard({
            deployment.LIVE_MANIFEST_URLS[0]: {"latestVersionCode": 90},
        })
        self.assertIn("rollback", message)
        self.assertIn("90", message)

    def test_rollback_guard_allows_a_forward_deploy(self):
        """A live manifest at or below the repo version is not a rollback."""
        message = self.run_guard({
            deployment.LIVE_MANIFEST_URLS[0]: {"latestVersionCode": 74},
        })
        self.assertNotIn("rollback", message)
        self.assertIn("passed-guard", message)

    def test_only_the_canonical_origin_is_consulted(self):
        """The retired custom domain must be gone from the guard's host list."""
        self.assertEqual(
            deployment.LIVE_MANIFEST_URLS,
            ("https://gagachat.app/app-updates/android.json",),
        )


if __name__ == "__main__":
    unittest.main()
