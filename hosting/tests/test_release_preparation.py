"""Public APK preparation must work while the development repository is private."""
import importlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
preparation = importlib.import_module('prepare_android_release')
from release_policy import validate_manifest


class PrivateRepositoryReleaseTest(unittest.TestCase):
    def test_prepares_public_apk_without_publishing_private_bundle(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for folder in ['android-native/app', 'android-native/ci', 'hosting/public/app-updates', 'artifacts']:
                (root / folder).mkdir(parents=True)
            (root / 'android-native/app/build.gradle.kts').write_text('versionCode = 76\nversionName = "2.8.21"\n')
            pin = 'd' * 64
            (root / 'android-native/ci/direct-apk-signing-public.json').write_text(json.dumps({'sha256': pin}))
            (root / 'artifacts/GaGa-2.8.21-release.apk').write_bytes(b'signed apk fixture')
            play = {'versionCode': 0, 'url': 'https://oumaga-chat-app.web.app/download'}
            path = root / 'hosting/public/app-updates/android.json'
            path.write_text(json.dumps({'packageName': 'gagachat.app', 'latestVersionName': '2.8.20', 'latestVersionCode': 75, 'channels': {'play': play}, 'artifacts': {'aab': {'url': 'private'}}}))
            config = {'hosting': {'public': 'hosting/public', 'headers': [], 'redirects': [
                {'source': source, 'destination': 'old', 'type': 302}
                for source in ['/downloads/gaga-latest.apk', '/downloads/gaga-latest.aab', '/downloads/SHA256SUMS.txt']
            ]}}
            (root / 'firebase.json').write_text(json.dumps(config))
            (root / 'hosting/public/index.html').write_text(
                'Version 2.8.20 (build 75) <span><b>50 MB</b> file sharing</span>'
                '<p>Share PDFs and files up to 50 MB.</p>'
            )
            (root / 'hosting/public/download.html').write_text(
                'Version 2.8.20 (build 75)'
                '<div class="meta"><span><b>31.0 MB</b></span></div>'
                '<b>SHA-256</b><br />' + chr(10) + '        ' + 'e' * 64
            )
            with mock.patch.object(preparation, 'ROOT', root), mock.patch.object(preparation.subprocess, 'check_output', return_value='Signer #1 certificate SHA-256 digest: ' + pin):
                preparation.prepare(root / 'artifacts', Path('apksigner.jar'))
            manifest = json.loads(path.read_text())
            validate_manifest(manifest)
            self.assertEqual(manifest['channels']['play'], play)
            self.assertEqual(manifest['channels']['apk']['url'], 'https://zgahmufhyiioewsxotjr.supabase.co/storage/v1/object/public/gaga-app-releases/2.8.21/GaGa-2.8.21-release.apk')
            self.assertNotIn('artifacts', manifest)
            # The client needs the signing certificate to detect a key rotation.
            # It must be written from the digest verified against the APK, never
            # carried over blindly from the previous manifest.
            self.assertEqual(manifest['channels']['apk']['signingCertSha256'], pin)
            redirects = {r['source']: r['destination'] for r in json.loads((root / 'firebase.json').read_text())['hosting']['redirects']}
            self.assertNotIn('/downloads/gaga-latest.aab', redirects)
            self.assertEqual(redirects['/downloads/SHA256SUMS.txt'], '/downloads/releases/2.8.21/SHA256SUMS.txt')
            self.assertFalse(list((root / 'hosting/public').rglob('*.apk')))
            # The download card carries the real APK size and the real checksum.
            download = (root / 'hosting/public/download.html').read_text()
            self.assertIn('<span><b>0.0 MB</b></span>', download)
            self.assertIn(manifest['channels']['apk']['sha256'], download)
            self.assertNotIn('e' * 64, download)
            # The 50 MB file-sharing limit is a product constant, not the APK
            # size, and must survive a release preparation untouched.
            home = (root / 'hosting/public/index.html').read_text()
            self.assertIn('<span><b>50 MB</b> file sharing</span>', home)
            self.assertIn('files up to 50 MB', home)

    def test_bundle_publication_is_rejected_before_reading_or_signing_files(self):
        with mock.patch.object(preparation.subprocess, 'check_output') as signer:
            with self.assertRaisesRegex(ValueError, 'private build metadata'):
                preparation.prepare(Path('missing'), Path('missing'), include_bundle=True)
            signer.assert_not_called()


if __name__ == '__main__':
    unittest.main()
