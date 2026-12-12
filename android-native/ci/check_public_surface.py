#!/usr/bin/env python3
"""Live health check for the public surface the app depends on at runtime.

`verify_assetlinks.py` validates the *contents* of the App Links trust file, but
nothing validated that the host serving it actually exists. A DNS outage in
early December broke App Links verification and Supabase auth email links while
CI stayed green. The owner has since confirmed that gagachat.app is restored;
this read-only probe keeps the official domain, auth callback, update manifest
and direct APK download under continuous release validation.

This script answers the question "is the surface the app talks to actually
reachable right now?" It is deliberately read-only and uses only the standard
library so it can run anywhere.

Checks, in order of severity:

  app-link-host   gagachat.app resolves and serves a valid assetlinks.json
  auth-callback   the Supabase auth redirect host answers
  update-manifest the version served matches the version in the repo
  download        the APK redirect resolves to a real asset whose SHA-256
                  matches the published manifest

Exit codes:
  0  everything reachable
  1  a required check failed
  2  a required check failed only because the App Link host is down, and
     --allow-app-link-outage was passed (degraded, not healthy)

Usage:
    python3 ci/check_public_surface.py
    python3 ci/check_public_surface.py --allow-app-link-outage
    python3 ci/check_public_surface.py --json
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import socket
import sys
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPO = ROOT.parent

# The official domain is the primary App Links and auth-callback host. The
# Firebase hostname remains a compatibility origin for existing links.
APP_LINK_HOST = "gagachat.app"
EXPECTED_IPS = {"199.36.158.100"}
FALLBACK_BASE = "https://gagachat.app"
TIMEOUT = 20
UA = "gaga-surface-check/1.0"


@dataclass
class Result:
    name: str
    ok: bool
    detail: str
    required: bool = True


@dataclass
class Report:
    results: list[Result] = field(default_factory=list)

    def add(self, name: str, ok: bool, detail: str, required: bool = True) -> None:
        self.results.append(Result(name, ok, detail, required))

    @property
    def failed_required(self) -> list[Result]:
        return [r for r in self.results if r.required and not r.ok]

    @property
    def healthy(self) -> bool:
        return not self.failed_required


def resolve(host: str) -> set[str]:
    """Return the set of IPv4 addresses `host` resolves to, or an empty set."""
    try:
        infos = socket.getaddrinfo(host, 443, socket.AF_INET, socket.SOCK_STREAM)
    except socket.gaierror:
        return set()
    return {info[4][0] for info in infos}


def fetch(url: str, *, follow: bool = True) -> tuple[int, bytes, str]:
    """GET `url`, returning (status, body, final_url). Raises on transport error."""
    opener = urllib.request.build_opener()
    if not follow:
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *a, **k):  # noqa: D102 - stdlib hook
                return None
        opener = urllib.request.build_opener(NoRedirect)
    request = urllib.request.Request(url, headers={"User-Agent": UA})
    with opener.open(request, timeout=TIMEOUT) as response:
        return response.status, response.read(), response.geturl()


def check_app_link_host(report: Report) -> None:
    addresses = resolve(APP_LINK_HOST)
    if not addresses:
        report.add(
            "app-link-host",
            False,
            f"{APP_LINK_HOST} does not resolve (no A record). App Links cannot be "
            f"verified and Supabase auth email links are dead. See "
            f"docs/DNS_AND_SEARCH_CONSOLE.md",
        )
        return
    unexpected = addresses - EXPECTED_IPS
    if unexpected:
        report.add(
            "app-link-host",
            False,
            f"{APP_LINK_HOST} resolves to {sorted(addresses)}, expected "
            f"{sorted(EXPECTED_IPS)} (Firebase Hosting)",
        )
        return

    url = f"https://{APP_LINK_HOST}/.well-known/assetlinks.json"
    try:
        status, body, _ = fetch(url)
    except (urllib.error.URLError, OSError) as error:
        report.add("app-link-host", False, f"{url} unreachable: {error}")
        return
    if status != 200:
        report.add("app-link-host", False, f"{url} returned HTTP {status}")
        return
    try:
        document = json.loads(body)
    except json.JSONDecodeError as error:
        report.add("app-link-host", False, f"{url} is not valid JSON: {error}")
        return
    if not isinstance(document, list) or not document:
        report.add("app-link-host", False, f"{url} is not a non-empty JSON array")
        return
    report.add(
        "app-link-host",
        True,
        f"{APP_LINK_HOST} -> {sorted(addresses)}, assetlinks.json has "
        f"{len(document)} statement(s)",
    )


def check_auth_callback(report: Report, host_down: bool = False) -> None:
    """The Supabase auth redirect host must answer, or emailed links are dead.

    When the App Link host already failed to resolve, this check is the same
    outage seen from a second angle, so it is recorded as non-required. That
    lets `--allow-app-link-outage` distinguish "DNS is down" from "the site is
    serving the wrong thing".
    """
    required = not host_down
    url = f"https://{APP_LINK_HOST}/auth-callback"
    try:
        status, _, _ = fetch(url, follow=False)
    except urllib.error.HTTPError as error:
        # A 3xx/4xx still proves the host answers; only transport failure is fatal.
        status = error.code
    except (urllib.error.URLError, OSError) as error:
        report.add(
            "auth-callback",
            False,
            f"{url} unreachable: {error}"
            + (" (same DNS outage as app-link-host)" if host_down else ""),
            required=required,
        )
        return
    report.add("auth-callback", True, f"{url} answered HTTP {status}", required=required)


def check_update_manifest(report: Report) -> None:
    url = f"{FALLBACK_BASE}/app-updates/android.json"
    try:
        status, body, _ = fetch(url)
    except (urllib.error.URLError, OSError) as error:
        report.add("update-manifest", False, f"{url} unreachable: {error}")
        return
    if status != 200:
        report.add("update-manifest", False, f"{url} returned HTTP {status}")
        return
    try:
        manifest = json.loads(body)
    except json.JSONDecodeError as error:
        report.add("update-manifest", False, f"{url} is not valid JSON: {error}")
        return
    version = manifest.get("latestVersionName")
    code = manifest.get("latestVersionCode")
    if not version or code is None:
        report.add("update-manifest", False, f"{url} lacks latestVersionName/latestVersionCode")
        return

    # The served manifest must match the one committed in the repo, otherwise a
    # release was published without updating the update channel (or vice versa).
    local_path = REPO / "hosting/public/app-updates/android.json"
    if local_path.is_file():
        try:
            local = json.loads(local_path.read_text())
        except (OSError, json.JSONDecodeError) as error:
            report.add("update-manifest", False, f"cannot read {local_path}: {error}")
            return
        for key in ("latestVersionName", "latestVersionCode"):
            if local.get(key) != manifest.get(key):
                report.add(
                    "update-manifest",
                    False,
                    f"served {key}={manifest.get(key)!r} but repo has "
                    f"{local.get(key)!r}",
                )
                return
    report.add("update-manifest", True, f"serving {version} (versionCode {code}), matches repo")


def asset_filename(final_url: str) -> str:
    """Best-effort filename from a redirect target.

    GitHub Releases answers with a 302 to blob storage whose path is an opaque
    UUID; the real name only appears in the query string, either as
    `response-content-disposition=attachment; filename=...` or `filename=...`.
    """
    parsed = urllib.parse.urlparse(final_url)
    query = urllib.parse.parse_qs(parsed.query)
    for value in query.get("response-content-disposition", []):
        match = re.search(r"filename=([^;]+)", value)
        if match:
            return urllib.parse.unquote(match.group(1)).strip().strip('"')
    for value in query.get("filename", []):
        return urllib.parse.unquote(value).strip().strip('"')
    return parsed.path.rsplit("/", 1)[-1]


def check_download(report: Report) -> None:
    """Follow the public APK redirect and confirm the bytes match the manifest."""
    # Derive the version from the committed manifest instead of hardcoding it.
    # A literal here silently rots: after a version bump the guard would keep
    # checking the previous release's checksum file and report a healthy
    # surface for a binary nobody is being offered any more.
    local_path = REPO / "hosting/public/app-updates/android.json"
    try:
        version = json.loads(local_path.read_text())["latestVersionName"]
    except (OSError, KeyError, json.JSONDecodeError) as error:
        report.add("download", False, f"cannot read {local_path}: {error}")
        return
    sums_url = f"{FALLBACK_BASE}/downloads/releases/{version}/SHA256SUMS.txt"
    try:
        status, body, _ = fetch(sums_url)
    except (urllib.error.URLError, OSError) as error:
        report.add("download", False, f"{sums_url} unreachable: {error}")
        return
    if status != 200:
        report.add("download", False, f"{sums_url} returned HTTP {status}")
        return
    expected: dict[str, str] = {}
    for line in body.decode("utf-8", "replace").splitlines():
        parts = line.split()
        if len(parts) == 2:
            expected[parts[1]] = parts[0].lower()
    if not expected:
        report.add("download", False, f"{sums_url} lists no digests")
        return

    apk_url = f"{FALLBACK_BASE}/downloads/gaga-latest.apk"
    try:
        status, data, final_url = fetch(apk_url)
    except (urllib.error.URLError, OSError) as error:
        report.add("download", False, f"{apk_url} unreachable: {error}")
        return
    if status != 200:
        report.add("download", False, f"{apk_url} returned HTTP {status}")
        return
    name = asset_filename(final_url)
    if name not in expected:
        report.add(
            "download",
            False,
            f"{apk_url} resolved to {name!r}, which is not listed in SHA256SUMS.txt",
        )
        return
    digest = hashlib.sha256(data).hexdigest()
    if digest != expected[name]:
        report.add(
            "download",
            False,
            f"{name} sha256 {digest} does not match published {expected[name]}",
        )
        return
    report.add(
        "download",
        True,
        f"{name} {len(data):,} bytes, sha256 matches ({digest[:12]}…)",
    )


def build_report() -> Report:
    report = Report()
    check_app_link_host(report)
    host_down = any(r.name == "app-link-host" and not r.ok for r in report.results)
    check_auth_callback(report, host_down=host_down)
    check_update_manifest(report)
    check_download(report)
    return report


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--allow-app-link-outage",
        action="store_true",
        help="treat an unreachable App Link host as degraded rather than fatal",
    )
    parser.add_argument("--json", action="store_true", help="emit JSON")
    args = parser.parse_args(argv)

    report = build_report()

    if args.json:
        print(json.dumps(
            {
                "healthy": report.healthy,
                "results": [
                    {"name": r.name, "ok": r.ok, "detail": r.detail, "required": r.required}
                    for r in report.results
                ],
            },
            indent=2,
        ))
    else:
        for result in report.results:
            print(f"{'PASS' if result.ok else 'FAIL'}  {result.name:16} {result.detail}")

    if report.healthy:
        return 0
    if args.allow_app_link_outage and all(
        r.name == "app-link-host" for r in report.failed_required
    ):
        print(
            "\nDegraded: only the official App Links host is unreachable. See "
            "docs/DNS_AND_SEARCH_CONSOLE.md",
            file=sys.stderr,
        )
        return 2
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
