"""Guard approved versioned artifact locations and the live release registry."""
import pathlib
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
NEW_REPOSITORY = "gspaceouma/GaGa"
LEGACY_REPOSITORY = "omarouma/GaGa"
OLD_REPOSITORY = "omarouma/app"
sys.path.insert(0, str(ROOT / "hosting"))
from release_policy import validate_manifest, validate_artifact_url


class FirebaseReleasePathsTest(unittest.TestCase):
    def test_future_release_publishers_use_current_repository(self):
        paths = [
            ROOT / "hosting/deploy_verified_release.py",
            ROOT / ".github/workflows/publish-signed-android.yml",
        ]
        for path in paths:
            with self.subTest(path=path.name):
                data = path.read_text()
                if path.name.startswith("publish-"):
                    self.assertIn("GITHUB_REPOSITORY", data)
                else:
                    self.assertIn("validate_manifest", data)
                self.assertNotIn(OLD_REPOSITORY + "/releases/download", data)
        policy = (ROOT / "hosting/release_policy.py").read_text()
        self.assertIn(NEW_REPOSITORY, policy)

    def test_only_a_verified_manifest_change_auto_runs_release_publisher(self):
        workflow = (ROOT / ".github/workflows/publish-signed-android.yml").read_text()
        self.assertIn("'hosting/public/app-updates/android.json'", workflow)
        # Editing the workflow must never accidentally re-publish the obsolete
        # previous manifest. A manual workflow dispatch remains available.
        self.assertNotIn("- '.github/workflows/publish-signed-android.yml'", workflow)
        self.assertIn("workflow_dispatch:", workflow)

    def test_publisher_downloads_the_manifest_approved_asset_urls(self):
        workflow = (ROOT / ".github/workflows/publish-signed-android.yml").read_text()
        self.assertIn("apk_config['url']", workflow)
        self.assertIn("bundle_config['url']", workflow)

    def test_update_registry_references_an_immutable_versioned_asset(self):
        import json
        import re
        manifest = json.loads(
            (ROOT / "hosting/public/app-updates/android.json").read_text()
        )
        version = manifest["latestVersionName"]
        channel = manifest["channels"]["apk"]
        self.assertRegex(version, r"^\d+\.\d+\.\d+$")
        self.assertEqual(channel["versionCode"], manifest["latestVersionCode"])
        validate_manifest(manifest)
        self.assertTrue(re.fullmatch(r"[0-9a-f]{64}", channel["sha256"]))

    def test_release_paths_cannot_redirect_to_another_project_or_version(self):
        version = "2.8.20"
        good = "https://zgahmufhyiioewsxotjr.supabase.co/storage/v1/object/public/gaga-app-releases/2.8.20/GaGa-2.8.20-release.apk"
        self.assertEqual(validate_artifact_url(good, version, "apk"), good)
        for bad in [good.replace("2.8.20/", "2.8.19/"), good.replace("zgahmufhyiioewsxotjr", "anotherproject"), good + "?redirect=https://example.com", good.replace("https://", "http://"), good.replace(".co/", ".co:443/"), good.replace("https://", "https://user@")]:
            with self.subTest(url=bad), self.assertRaises(ValueError):
                validate_artifact_url(bad, version, "apk")

    def test_build_numbered_release_tag_is_accepted(self):
        """2.9.1 ships under `android-2.9.1-build83`; that tag is still immutable."""
        version = "2.9.1"
        for tag, ext in [("android-2.9.1-build83", "apk"), ("bundle-2.9.1-build83", "aab")]:
            url = (f"https://github.com/{NEW_REPOSITORY}/releases/download/"
                   f"{tag}/GaGa-{version}-release.{ext}")
            with self.subTest(tag=tag):
                self.assertEqual(validate_artifact_url(url, version, ext), url)
        # A tag for a different version must still be refused.
        wrong = (f"https://github.com/{NEW_REPOSITORY}/releases/download/"
                 f"android-2.9.0-build82/GaGa-2.9.1-release.apk")
        with self.assertRaises(ValueError):
            validate_artifact_url(wrong, version, "apk")

    def test_legacy_and_current_github_release_hosts_are_accepted(self):
        version = "2.9.5"
        for repository in (NEW_REPOSITORY, LEGACY_REPOSITORY):
            url = (
                f"https://github.com/{repository}/releases/download/"
                f"android-{version}/GaGa-{version}-release.apk"
            )
            with self.subTest(repository=repository):
                self.assertEqual(validate_artifact_url(url, version, "apk"), url)

    def test_apk_only_manifest_preserves_the_independent_play_channel(self):
        import copy
        import json
        manifest = json.loads((ROOT / "hosting/public/app-updates/android.json").read_text())
        apk_only = copy.deepcopy(manifest)
        apk_only.pop("artifacts", None)
        validate_manifest(apk_only)
        self.assertEqual(apk_only["channels"]["play"], manifest["channels"]["play"])

    def test_manifest_rejects_wrong_package_channel_or_integrity_data(self):
        import copy
        import json
        manifest = json.loads((ROOT / "hosting/public/app-updates/android.json").read_text())
        mutations = [lambda m: m.update(packageName="other.app"), lambda m: m["channels"]["apk"].update(versionCode=1), lambda m: m["channels"]["apk"].update(sha256="bad"), lambda m: m["channels"]["apk"].update(sizeBytes=0)]
        for mutate in mutations:
            broken = copy.deepcopy(manifest)
            mutate(broken)
            with self.assertRaises(ValueError):
                validate_manifest(broken)

    def test_checked_in_manifest_never_advertises_a_mutable_alias(self):
        """The registry must name the exact bytes, not a moving redirect.

        `https://oumaga-chat-app.web.app/downloads/gaga-latest.apk` was in this file once.
        It resolves through a redirect that still pointed at the *previous*
        release, so every client was offered a binary whose hash did not match
        the manifest, and the privacy gate rejected it. An immutable URL is the
        only shape that can be verified end to end.
        """
        import json
        manifest = json.loads((ROOT / "hosting/public/app-updates/android.json").read_text())
        version = manifest["latestVersionName"]

        apk_url = manifest["channels"]["apk"]["url"]
        self.assertEqual(validate_artifact_url(apk_url, version, "apk"), apk_url)
        self.assertNotIn("/downloads/", apk_url, "manifest must not use the mutable download alias")
        self.assertNotIn("latest", apk_url)

        aab = manifest.get("artifacts", {}).get("aab")
        if aab is not None:
            self.assertEqual(validate_artifact_url(aab["url"], version, "aab"), aab["url"])
            self.assertNotIn("/downloads/", aab["url"])

    def test_mutable_download_alias_is_rejected_outright(self):
        version = "2.9.0"
        for alias in [
            "https://oumaga-chat-app.web.app/downloads/gaga-latest.apk",
            "https://oumaga-chat-app.web.app/downloads/releases/2.9.0/GaGa-2.9.0-release.apk",
        ]:
            with self.subTest(url=alias), self.assertRaises(ValueError):
                validate_artifact_url(alias, version, "apk")


if __name__ == "__main__":
    unittest.main()
