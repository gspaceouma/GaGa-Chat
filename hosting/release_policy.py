"""Validate immutable GaGa artifacts without granting trust to arbitrary URLs."""
import re
from urllib.parse import urlparse

REPOSITORIES = {"gspaceouma/GaGa", "omarouma/GaGa", "gspaceouma/GaGa-Chat"}
RELEASE_HOST = "zgahmufhyiioewsxotjr.supabase.co"


def validate_artifact_url(url, version, extension):
    if not isinstance(version, str) or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        raise ValueError("Invalid release version")
    if extension not in ("apk", "aab"):
        raise ValueError("Invalid artifact type")
    parsed = urlparse(url)
    tag = "android" if extension == "apk" else "bundle"
    filename = f"GaGa-{version}-release.{extension}"
    # GitHub release tags may carry the build number, e.g. `android-2.9.1-build83`.
    # The suffix is still immutable: a tag is a fixed ref, unlike a download alias.
    tag_pattern = rf"{tag}-{re.escape(version)}(?:-build[0-9]+)?"
    allowed = {
        ("github.com", rf"/{repository}/releases/download/{tag_pattern}/{re.escape(filename)}")
        for repository in REPOSITORIES
    }
    allowed.add(
        (RELEASE_HOST, rf"/storage/v1/object/public/gaga-app-releases/{re.escape(version)}/{re.escape(filename)}")
    )
    if (parsed.scheme != "https" or parsed.netloc != parsed.hostname
            or parsed.query or parsed.fragment
            or not any(parsed.hostname == host and re.fullmatch(pattern, parsed.path)
                       for host, pattern in allowed)):
        raise ValueError("Artifact URL is not an approved immutable release path")
    return url


def validate_manifest(manifest):
    if manifest.get("packageName") != "gagachat.app":
        raise ValueError("Android package mismatch")
    version, code = manifest["latestVersionName"], manifest["latestVersionCode"]
    if type(code) is not int or code <= 0:
        raise ValueError("Invalid Android version code")
    apk = manifest["channels"]["apk"]
    if apk.get("versionCode") != code:
        raise ValueError("APK channel version mismatch")
    for extension, artifact in [("apk", apk), ("aab", manifest.get("artifacts", {}).get("aab"))]:
        if artifact is None:
            continue
        validate_artifact_url(artifact["url"], version, extension)
        if not re.fullmatch(r"[0-9a-f]{64}", artifact.get("sha256", "")):
            raise ValueError("Invalid artifact checksum")
        if type(artifact.get("sizeBytes")) is not int or artifact["sizeBytes"] <= 0:
            raise ValueError("Invalid artifact size")
    return manifest
