"""Fail-fast GaGa Firebase production Android client configuration audit.

This script verifies the generated PUBLIC google-services.json against the
checked-in, non-secret backend configuration. It NEVER reads or imports an
Admin SDK service-account private key.

The audit is capability-driven. `ci/backend-public.json` declares, in
`firebase_capabilities`, which Firebase products the target project actually
provides. A project on the free Spark plan cannot provision Firestore, a
Realtime Database instance, Cloud Storage or Identity Platform, so demanding
those artifacts would make a perfectly valid FCM + Crashlytics build fail its
own gate. Conversely, the moment a capability is switched on, the matching
artifact becomes mandatory -- so enabling Google Sign-In without an OAuth client
is caught here rather than at runtime.

Successful checks do not prove that FCM delivery, Crashlytics uploads or
security rules are deployed and working.
"""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REPO_ROOT = ROOT.parent
EXPECTED_PACKAGE = "gagachat.app"

# Capabilities that require a specific artifact to exist in the public config.
REQUIRED_ARTIFACTS = {
    "realtime_database": "firebase_database_url",
}


def _load() -> tuple[dict, dict, dict]:
    public = json.loads((ROOT / "ci/backend-public.json").read_text(encoding="utf-8"))
    return public, public["firebase"], public.get("firebase_capabilities", {})


def verify() -> dict[str, str]:
    public, expected, capabilities = _load()
    actual = json.loads((ROOT / "app/google-services.json").read_text(encoding="utf-8"))
    project_id = expected["project_id"]

    project = actual.get("project_info", {})
    identity_fields = {
        "project_id": "project_id",
        "project_number": "gcm_defaultSenderId",
        "storage_bucket": "google_storage_bucket",
    }
    for firebase_key, public_key in identity_fields.items():
        assert project.get(firebase_key) == expected[public_key], (
            f"Firebase configuration mismatch: {firebase_key}"
        )
    assert re.fullmatch(r"1:[0-9]+:android:[0-9a-f]+", expected["google_app_id"]), (
        "google_app_id is not a Firebase Android app id"
    )
    assert re.fullmatch(r"[0-9]+", str(expected["gcm_defaultSenderId"])), (
        "gcm_defaultSenderId must be the numeric Firebase project number"
    )

    # A declared capability must be backed by a real artifact, and an artifact
    # must not be present for a capability the project does not provide.
    for capability, field_name in REQUIRED_ARTIFACTS.items():
        enabled = bool(capabilities.get(capability, False))
        present = bool(expected.get(field_name))
        assert enabled == present, (
            f"firebase_capabilities.{capability}={enabled} but "
            f"firebase.{field_name}={'set' if present else 'empty'}"
        )

    clients = [
        c for c in actual.get("client", [])
        if c.get("client_info", {}).get("android_client_info", {}).get("package_name")
        == EXPECTED_PACKAGE
    ]
    assert len(clients) == 1, "Expected exactly one release Android package configuration"
    release_client = clients[0]
    assert release_client["client_info"]["mobilesdk_app_id"] == expected["google_app_id"]
    assert any(x.get("current_key") == expected["google_api_key"]
               for x in release_client.get("api_key", [])), "Release API key missing"
    # Both build variants must resolve a client or the google-services plugin
    # fails with "No matching client found" for the debug applicationId.
    assert any(
        c["client_info"]["android_client_info"]["package_name"] == f"{EXPECTED_PACKAGE}.debug"
        for c in actual.get("client", [])
    ), "Debug variant client missing from google-services.json"

    if capabilities.get("google_sign_in", False):
        assert any(x.get("client_type") == 3
                   and x.get("client_id") == expected["oauth_client_id"]
                   for x in release_client.get("oauth_client", [])), (
            "Web OAuth client missing from the release Android config"
        )
        expected_oauth = {
            (entry["client_id"], entry["certificate_hash"].lower())
            for entry in expected["android_oauth_clients"]
        }
        registered_oauth = {
            (entry["client_id"], entry["android_info"]["certificate_hash"].lower())
            for entry in release_client["oauth_client"]
            if entry.get("client_type") == 1
            and entry.get("android_info", {}).get("package_name") == EXPECTED_PACKAGE
        }
        assert registered_oauth == expected_oauth, (
            "Registered Android OAuth SHA-1 clients do not match"
        )
        signing_identity = json.loads(
            (ROOT / "ci/release-signing-public.json").read_text(encoding="utf-8")
        )
        approved_release_sha1 = signing_identity["sha1"].lower().replace(":", "")
        assert approved_release_sha1 in {
            certificate for _, certificate in registered_oauth
        }, "Pinned GaGa release signing certificate SHA-1 missing from Firebase Android config"
        assert all(re.fullmatch(r"[0-9a-f]{40}", digest) for _, digest in registered_oauth)
    else:
        # Android OAuth certificate registrations are Firebase project metadata
        # used by the signing-identity gate. Their presence does not enable the
        # Google Sign-In product capability. Only a web OAuth client would expose
        # the sign-in integration to the Android client configuration.
        assert not any(x.get("client_type") == 3 for x in release_client.get("oauth_client", [])), (
            "google_sign_in is disabled but a web OAuth client is configured"
        )

    if capabilities.get("realtime_database", False):
        assert project.get("firebase_url") == expected["firebase_database_url"]
    else:
        assert "firebase_url" not in project, (
            "realtime_database is disabled but google-services.json declares a database URL"
        )

    app_gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    assert f'applicationId = "{EXPECTED_PACKAGE}"' in app_gradle
    assert 'pluginManager.apply("com.google.gms.google-services")' in app_gradle
    assert 'pluginManager.apply("com.google.firebase.crashlytics")' in app_gradle
    assert 'implementation(libs.firebase.messaging)' in app_gradle
    manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
    assert ".push.GagaFirebaseMessagingService" in manifest

    # Hosting is deployed from a separate project until the new one provisions
    # a site, so the deploy mapping is asserted against its own field rather than
    # against the Android client project.
    hosting_project = public.get("firebase_hosting_project", project_id)
    assert (REPO_ROOT / ".firebaserc").exists(), "Missing Firebase project mapping"
    assert json.loads((REPO_ROOT / ".firebaserc").read_text())["projects"]["default"] == (
        hosting_project
    ), "Firebase deploy project mapping drifted from firebase_hosting_project"
    assert json.loads((REPO_ROOT / "firebase.json").read_text())["hosting"]["site"] == (
        hosting_project
    ), "Hosting site drifted from firebase_hosting_project"

    assert not (ROOT / "app/firebase-adminsdk.json").exists(), (
        "Private Admin SDK JSON must NEVER be bundled with the client"
    )
    assert "private_key" not in json.dumps(actual)
    assert "service_account" not in json.dumps(actual)

    enabled = sorted(name for name, on in capabilities.items() if on is True)
    return {
        "firebase_project": project_id,
        "android_package": EXPECTED_PACKAGE,
        "firebase_app_id": expected["google_app_id"],
        "plan": str(capabilities.get("plan", "unknown")),
        "capabilities": ",".join(enabled),
        "status": "PUBLIC_CLIENT_CONFIG_VALIDATED",
        "limitations": "Not a live FCM delivery, Crashlytics upload or Rules test",
    }


if __name__ == "__main__":
    # Deliberately do not print Android client API keys or OAuth credentials.
    result = verify()
    print(f"GaGa Firebase: {result['status']} "
          f"(project={result['firebase_project']}, package={result['android_package']}, "
          f"plan={result['plan']}).")
    print(f"Enabled capabilities: {result['capabilities']}")
    print("Live FCM delivery and Crashlytics upload remain required.")
