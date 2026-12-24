#!/usr/bin/env python3
"""Fail-closed GaGa release identity gate.

This is the check that was missing when the 2.8.22 and 2.8.24 APKs were built:
both were signed with freshly generated throwaway keystores, so they could not
upgrade-install over the published app and Google Sign-In failed because the
signing SHA-1 was never registered with Firebase.

Two modes:

  # Validate the registry itself (no Android SDK required)
  python3 verify_apk_identity.py --registry-only

  # Validate a real artifact against the registry
  python3 verify_apk_identity.py --apk GaGa-2.8.24-release.apk \
      --expect-version 2.8.24 --expect-code 79

Exit status is non-zero on any mismatch. Nothing here needs private key material.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_REGISTRY = ROOT / "ci/signing-identities.json"
BACKEND = ROOT / "ci/backend-public.json"
RELEASE_PIN = ROOT / "ci/release-signing-public.json"
DIRECT_PIN = ROOT / "ci/direct-apk-signing-public.json"


class IdentityError(RuntimeError):
    pass


def _norm(value: str) -> str:
    return value.replace(":", "").replace(" ", "").lower()


def load_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def active_identity(registry: dict) -> dict:
    channel = registry.get("active_channel")
    channels = registry.get("channels", {})
    if channel not in channels:
        raise IdentityError(f"active_channel {channel!r} is not defined in channels")
    identity = channels[channel]
    if identity.get("status") != "verified":
        raise IdentityError(
            f"active channel {channel!r} has status {identity.get('status')!r}; "
            "only a byte-verified identity may sign a release"
        )
    return identity


def google_sign_in_enabled() -> bool:
    """Whether the configured Firebase project provides Google Sign-In."""
    capabilities = load_json(BACKEND).get("firebase_capabilities", {})
    return bool(capabilities.get("google_sign_in", False))


def firebase_oauth_sha1s() -> set[str]:
    """Every SHA-1 the app may legitimately be signed with.

    Includes certificates that are registered with Firebase today *and* those
    queued in ``pending_android_oauth_clients`` (a rotation that has been
    prepared but not yet completed in the Firebase console).
    """
    data = load_json(BACKEND)
    firebase = data.get("firebase", {})
    hashes = {
        _norm(c["certificate_hash"])
        for c in firebase.get("android_oauth_clients", [])
        if c.get("certificate_hash")
    }
    hashes |= firebase_pending_sha1s()
    return hashes


def firebase_pending_sha1s() -> set[str]:
    """Certificates awaiting manual registration in the Firebase console."""
    data = load_json(BACKEND)
    pending = data.get("firebase", {}).get("pending_android_oauth_clients", [])
    return {_norm(c["certificate_hash"]) for c in pending if c.get("certificate_hash")}


def validate_registry(registry: dict) -> list[str]:
    """Structural + cross-file checks. Raises IdentityError on a hard failure."""
    problems: list[str] = []
    package = registry.get("package")
    if not package:
        raise IdentityError("registry has no package")

    identity = active_identity(registry)
    sha256, sha1 = _norm(identity.get("sha256", "")), _norm(identity.get("sha1", ""))
    if not re.fullmatch(r"[0-9a-f]{64}", sha256):
        raise IdentityError("active identity sha256 is not a 64-char hex digest")
    if not re.fullmatch(r"[0-9a-f]{40}", sha1):
        raise IdentityError("active identity sha1 is not a 40-char hex digest")

    # Certificate registration is Firebase project metadata, independent of
    # whether the app currently exposes Google Sign-In. Keep the production
    # signing identity registered so a later opt-in to Google Sign-In does not
    # ship with a missing SHA-1. The capability flag controls feature exposure,
    # not whether valid OAuth client registrations may exist.
    registered = firebase_oauth_sha1s()
    if sha1 not in registered:
        raise IdentityError(
            "active signing SHA-1 is not registered as a Firebase Android OAuth "
            "client; Google Sign-In would fail if enabled"
        )
    pending = firebase_pending_sha1s()

    # The two legacy pin files must agree with the single active identity.
    for path in (RELEASE_PIN, DIRECT_PIN):
        if not path.is_file():
            problems.append(f"{path.name} is missing")
            continue
        pin = load_json(path)
        if _norm(pin.get("sha256", "")) != sha256:
            problems.append(
                f"{path.name} pins {pin.get('sha256')!r}, expected the active {sha256}"
            )
        if pin.get("sha1") and _norm(pin["sha1"]) != sha1:
            problems.append(
                f"{path.name} pins SHA-1 {pin.get('sha1')!r}, expected {sha1}"
            )
        if pin.get("package") and pin["package"] != package:
            problems.append(f"{path.name} pins package {pin['package']!r}, expected {package}")
        if pin.get("alias") and pin["alias"] != identity.get("alias"):
            problems.append(
                f"{path.name} pins alias {pin['alias']!r}, expected {identity.get('alias')!r}"
            )

    # A rejected throwaway certificate must never equal the active one.
    for rejected in registry.get("rejected_candidates", []):
        if _norm(rejected.get("sha256", "")) == sha256:
            raise IdentityError(
                "a rejected throwaway certificate is registered as the active identity"
            )

    if problems:
        raise IdentityError("; ".join(problems))
    lines = [
        f"registry OK: package={package} active={registry['active_channel']}",
        f"active sha256={sha256}",
    ]
    if sha1 in pending:
        lines.append(
            f"WARNING: active sha1={sha1} is only PENDING registration with Firebase "
            "(ci/backend-public.json -> firebase.pending_android_oauth_clients). "
            "Register it in Firebase console > Project settings > Your apps before "
            "shipping, or Google Sign-In will fail with DEVELOPER_ERROR (10)."
        )
    else:
        lines.append(f"active sha1={sha1} (registered with Firebase OAuth)")
    return lines


def _tool(name: str) -> str | None:
    found = shutil.which(name)
    if found:
        return found
    sdk = None
    import os

    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    if sdk:
        build_tools = Path(sdk) / "build-tools"
        if build_tools.is_dir():
            for directory in sorted(build_tools.iterdir(), reverse=True):
                candidate = directory / name
                if candidate.is_file():
                    return str(candidate)
    return None


def apk_signer_sha256(apk: Path) -> tuple[str, str]:
    """Return (sha256, sha1) of the APK signer certificate, or raise."""
    apksigner = _tool("apksigner")
    if apksigner:
        report = subprocess.check_output(
            [apksigner, "verify", "--verbose", "--print-certs", str(apk)],
            text=True,
            stderr=subprocess.STDOUT,
        )
        sha256 = re.findall(r"certificate SHA-256 digest:\s*([0-9a-fA-F]+)", report)
        sha1 = re.findall(r"certificate SHA-1 digest:\s*([0-9a-fA-F]+)", report)
        if len(set(map(_norm, sha256))) != 1:
            raise IdentityError("APK is not signed by exactly one certificate")
        return _norm(sha256[0]), (_norm(sha1[0]) if sha1 else "")

    keytool = _tool("keytool")
    if keytool:
        report = subprocess.check_output(
            [keytool, "-printcert", "-jarfile", str(apk)],
            text=True,
            stderr=subprocess.STDOUT,
        )
        sha256 = re.findall(r"SHA256:\s*([0-9A-Fa-f:]+)", report)
        sha1 = re.findall(r"SHA1:\s*([0-9A-Fa-f:]+)", report)
        if len(set(map(_norm, sha256))) != 1:
            raise IdentityError("APK is not signed by exactly one certificate")
        return _norm(sha256[0]), (_norm(sha1[0]) if sha1 else "")

    # Last-resort pure-Python PKCS#7 parse of META-INF/*.RSA.
    try:
        from cryptography.hazmat.primitives.serialization import Encoding
        from cryptography.hazmat.primitives.serialization.pkcs7 import (
            load_der_pkcs7_certificates,
        )
    except ImportError as exc:  # pragma: no cover - environment dependent
        raise IdentityError(
            "no apksigner/keytool available and the cryptography package is not "
            "installed; cannot verify the APK signer"
        ) from exc

    with zipfile.ZipFile(apk) as archive:
        blobs = [
            name
            for name in archive.namelist()
            if name.startswith("META-INF/") and name.upper().endswith((".RSA", ".DSA", ".EC"))
        ]
        if not blobs:
            raise IdentityError("APK has no v1 signature block")
        certs = load_der_pkcs7_certificates(archive.read(blobs[0]))
    if len(certs) != 1:
        raise IdentityError("APK signature block does not contain exactly one certificate")
    der = certs[0].public_bytes(Encoding.DER)
    return hashlib.sha256(der).hexdigest(), hashlib.sha1(der).hexdigest()


def apk_identity(apk: Path) -> tuple[str, str]:
    """Return (versionName, versionCode) for the APK."""
    aapt = _tool("aapt")
    if aapt:
        badging = subprocess.check_output(
            [aapt, "dump", "badging", str(apk)], text=True, stderr=subprocess.STDOUT
        )
        match = re.search(
            r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'",
            badging,
            re.MULTILINE,
        )
        if not match:
            raise IdentityError("could not read package identity from APK")
        return match.group(3), match.group(2)

    try:
        import logging

        logging.disable(logging.CRITICAL)
        # androguard 4.x logs through loguru, which ignores logging.disable().
        try:
            from loguru import logger as _loguru  # type: ignore

            _loguru.remove()
        except Exception:  # pragma: no cover - loguru optional
            pass
        from androguard.core.apk import APK  # type: ignore
    except ImportError as exc:  # pragma: no cover
        raise IdentityError(
            "no aapt available and androguard is not installed; cannot read the "
            "APK package identity"
        ) from exc
    parsed = APK(str(apk))
    return parsed.get_androidversion_name(), str(parsed.get_androidversion_code())


def verify_artifact(
    apk: Path,
    registry: dict,
    expect_version: str | None = None,
    expect_code: str | None = None,
) -> list[str]:
    if not apk.is_file():
        raise IdentityError(f"artifact not found: {apk}")
    identity = active_identity(registry)
    expected_sha256 = _norm(identity["sha256"])
    expected_sha1 = _norm(identity["sha1"])

    actual_sha256, actual_sha1 = apk_signer_sha256(apk)
    if actual_sha256 != expected_sha256:
        raise IdentityError(
            "APK signing certificate does not match the production identity.\n"
            f"  expected sha256: {expected_sha256}\n"
            f"  actual   sha256: {actual_sha256}\n"
            "This artifact must not be distributed: it cannot upgrade an existing "
            "install and Google Sign-In will fail."
        )
    if actual_sha1 and actual_sha1 != expected_sha1:
        raise IdentityError(
            f"APK signer SHA-1 {actual_sha1} does not match pinned {expected_sha1}"
        )

    version, code = apk_identity(apk)
    if expect_version and version != expect_version:
        raise IdentityError(f"APK versionName {version!r} != expected {expect_version!r}")
    if expect_code and code != expect_code:
        raise IdentityError(f"APK versionCode {code!r} != expected {expect_code!r}")

    return [
        f"artifact OK: {apk.name}",
        f"versionName={version} versionCode={code}",
        f"signer sha256={actual_sha256}",
    ]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--registry", default=str(DEFAULT_REGISTRY))
    parser.add_argument("--registry-only", action="store_true")
    parser.add_argument("--apk")
    parser.add_argument("--expect-version")
    parser.add_argument("--expect-code")
    opts = parser.parse_args(argv)

    try:
        registry = load_json(Path(opts.registry))
        lines = validate_registry(registry)
        if opts.apk:
            lines += verify_artifact(
                Path(opts.apk), registry, opts.expect_version, opts.expect_code
            )
        elif not opts.registry_only:
            parser.error("pass --apk or --registry-only")
    except IdentityError as exc:
        print(f"RELEASE IDENTITY GATE FAILED: {exc}", file=sys.stderr)
        return 1

    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
