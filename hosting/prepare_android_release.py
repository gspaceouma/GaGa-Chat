"""Prepare Hosting metadata and immutable download files from verified signed outputs."""
import argparse
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
from datetime import datetime, timezone

ROOT = pathlib.Path(__file__).resolve().parents[1]


def prepare(artifacts: pathlib.Path, apksigner: pathlib.Path, include_bundle=False):
    if include_bundle:
        raise ValueError('Play bundles contain private build metadata; upload them only to Play Console')
    gradle = (ROOT / 'android-native/app/build.gradle.kts').read_text()
    version = re.search(r'versionName\s*=\s*"([0-9.]+)"', gradle).group(1)
    code = int(re.search(r'versionCode\s*=\s*(\d+)', gradle).group(1))
    pin = json.loads((ROOT / 'android-native/ci/direct-apk-signing-public.json').read_text())
    apk = artifacts / f'GaGa-{version}-release.apk'
    report = subprocess.check_output(['java', '-jar', str(apksigner), 'verify', '--verbose', '--print-certs', str(apk)], text=True)
    # Accept both apksigner report shapes: `Signer #1 certificate SHA-256 digest:`
    # (older build-tools) and `V3.0 Signer: certificate SHA-256 digest:` (35+).
    digests = re.findall(r'certificate SHA-256 digest:\s*([0-9a-fA-F]+)', report)
    assert len(digests) == 1 and digests[0].lower() == pin['sha256'], 'APK signer does not match the pinned identity'
    selected = [apk]
    hashes = {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in selected}
    directory = ROOT / 'hosting/public/downloads/releases' / version
    directory.mkdir(parents=True, exist_ok=True)
    # Spark Hosting disallows APK executables. Binaries live in the existing
    # public APK bucket. The development repository remains private.
    sums = ''.join(f'{digest}  {name}\n' for name, digest in hashes.items())
    (directory / 'SHA256SUMS.txt').write_text(sums)
    (directory / 'signature-verification.txt').write_text(report)
    public_base = f'https://zgahmufhyiioewsxotjr.supabase.co/storage/v1/object/public/gaga-app-releases/{version}/'
    manifest = json.loads((ROOT / 'hosting/public/app-updates/android.json').read_text())
    assert code >= manifest['latestVersionCode'], 'Refusing version rollback'
    manifest.update(latestVersionName=version, latestVersionCode=code,
                    publishedAt=datetime.now(timezone.utc).isoformat(),
                    releaseNotes=f'GaGa {version}: signed Android update. Update installation requires your confirmation.')
    manifest['channels']['apk'] = dict(versionCode=code, url=public_base + apk.name,
                                       sha256=hashes[apk.name],
                                       # Written from the digest just verified against the
                                       # APK itself, not copied from the previous manifest.
                                       # The client uses it to detect a signing-key rotation
                                       # and warn that a fresh install is required instead of
                                       # attempting an update Android will reject.
                                       signingCertSha256=pin['sha256'],
                                       sizeBytes=apk.stat().st_size)
    manifest.pop('artifacts', None)
    (ROOT / 'hosting/public/app-updates/android.json').write_text(json.dumps(manifest, indent=2) + '\n')
    firebase = json.loads((ROOT / 'firebase.json').read_text())
    for source in ['/downloads/gaga-latest*', '/downloads/SHA256SUMS.txt', '/download', '/download.html']:
        row = next((item for item in firebase['hosting']['headers'] if item['source'] == source), None)
        if row is None:
            row = dict(source=source, headers=[])
            firebase['hosting']['headers'].append(row)
        row['headers'] = [item for item in row['headers'] if item['key'].lower() != 'cache-control']
        row['headers'].append(dict(key='Cache-Control', value='no-store, max-age=0'))
    targets = {'/downloads/gaga-latest.apk': apk.name,
               '/downloads/SHA256SUMS.txt': 'SHA256SUMS.txt', '/downloads/gaga-latest-consolidated.apk': apk.name}
    firebase['hosting']['redirects'] = [r for r in firebase['hosting']['redirects'] if r['source'] != '/downloads/gaga-latest.aab']
    for redirect in firebase['hosting']['redirects']:
        if redirect['source'] in targets:
            redirect['destination'] = (
                f'/downloads/releases/{version}/SHA256SUMS.txt'
                if redirect['source'] == '/downloads/SHA256SUMS.txt'
                else public_base + targets[redirect['source']]
            )
    (ROOT / 'firebase.json').write_text(json.dumps(firebase, indent=2) + '\n')
    local = dict(firebase['hosting'], public='public')
    (ROOT / 'hosting/firebase.json').write_text(json.dumps({'hosting': local}, indent=2) + '\n')
    size_label = f'{apk.stat().st_size / 1000000:.1f} MB'
    for name in ['index.html', 'download.html']:
        path = ROOT / 'hosting/public' / name
        text = path.read_text()
        text = re.sub(r'Version \d+\.\d+\.\d+(?: \(build \d+\))?', f'Version {version} (build {code})', text)
        text = re.sub(r'"softwareVersion":"[0-9.]+"', f'"softwareVersion":"{version}"', text)
        # Only the download card carries the APK size, and it is the one size
        # written as `<span><b>NN MB</b></span>`. The old pattern matched any
        # `NN MB` on the page, which silently rewrote the 50 MB file-sharing
        # limit to the APK size on every release.
        text = re.sub(r'<span><b>[0-9.]+ MB</b></span>', f'<span><b>{size_label}</b></span>', text)
        # The download page prints the APK checksum so a user can verify the
        # file they just fetched. Nothing used to rewrite it, so it still named
        # the 2.9.0 build four releases later.
        text = re.sub(r'(<b>SHA-256</b><br />\s*\n\s*)[0-9a-fA-F]{64}',
                      lambda m: m.group(1) + hashes[apk.name], text)
        text = text.replace('Want the newest features (GaGa Today shop + hardened wallet)?', 'Includes the latest chat, Today, QR and notification improvements.')
        text = text.replace('Download the all-features build', 'Download the same verified release')
        path.write_text(text)
    print(f'Prepared GaGa {version} ({code}); selected artifacts match their channel signing pins')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--artifacts', required=True, type=pathlib.Path)
    parser.add_argument('--apksigner', required=True, type=pathlib.Path)
    parser.add_argument('--include-bundle', action='store_true', help='Unsupported: Play bundles must remain private')
    args = parser.parse_args()
    prepare(args.artifacts, args.apksigner, args.include_bundle)
