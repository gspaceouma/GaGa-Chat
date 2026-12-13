"""Ensure Google Services includes only approved PUBLIC client config.

The assertions are capability-driven: OAuth certificate checks only run when
`firebase_capabilities.google_sign_in` is true, because a project without
Identity Platform has no OAuth clients to compare against. The secret-leak and
identity checks always run.
"""
from pathlib import Path
import json
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "ci"))
# Run the separate Firebase Firestore rules regression suite as part of
# the already-enabled Android CI public-Firebase-config test gate.
sys.path.insert(0, str(ROOT.parent / "firebase" / "tests"))
from test_firestore_security_rules import FirebaseRulesHardeningTests  # noqa: F401
# Same reason: the Edge Function auth posture lives in supabase/config.toml,
# and this gate is what runs on `supabase/functions/**` changes.
sys.path.insert(0, str(ROOT.parent / "supabase" / "tests"))
from test_function_auth_posture import FunctionAuthPostureTests  # noqa: F401
# Same reason again: `supabase/migrations/**` is a trigger path for this
# workflow, and the SQL suites in supabase/tests are what assert the storage
# and RLS invariants those migrations are supposed to establish. The suites
# themselves need Docker, so this gate checks the properties that decide
# whether they are safe and whether they are wired up at all.
from test_supabase_sql_suites import (  # noqa: F401
    MediaInvariantTests,
    RunnerRegistryTests,
    SuiteDiscoveryTests,
    SuiteSafetyTests,
)


def setUpModule() -> None:
    """Generate the public Firebase config if the checkout is clean.

    `app/google-services.json` is gitignored and produced by `ci/prepare.py`.
    CI runs prepare first, but a bare `python3 -m unittest discover -s ci` used
    to fail with FileNotFoundError instead of exercising the real assertions.
    Generating it here keeps the gate meaningful and order-independent.
    """
    if not (ROOT / "app/google-services.json").is_file():
        subprocess.run(
            [sys.executable, str(ROOT / "ci/prepare.py")],
            check=True,
            stdout=subprocess.DEVNULL,
        )


def _public() -> dict:
    return json.loads((ROOT / "ci/backend-public.json").read_text())


def _release_client() -> dict:
    clients = json.loads((ROOT / "app/google-services.json").read_text())["client"]
    return next(
        c
        for c in clients
        if c["client_info"]["android_client_info"]["package_name"] == "gagachat.app"
    )


class FirebaseStorageIsNotAProductionDependencyTest(unittest.TestCase):
    """Firebase Storage must stay inert: GaGa media lives in Supabase Storage.

    `storage.rules` previously named the retired `oumagachat` project and
    described a participant check against a Firestore collection this
    deployment does not mirror. That made the file read as an active media
    backend. These assertions keep it honest: the rules must deny everything
    and must not name the retired project, so enabling Blaze cannot quietly
    turn Firebase Storage into a live, mis-governed bucket.
    """

    def setUp(self):
        self.root = ROOT.parent
        self.rules = (self.root / "storage.rules").read_text(encoding="utf-8")

    def test_rules_do_not_target_the_retired_project(self):
        # Comments may recount the history; the executable rules must not be
        # scoped to a project that is no longer the deployment target.
        code = "\n".join(line.split("//", 1)[0] for line in self.rules.splitlines())
        self.assertNotIn(
            "oumagachat",
            code,
            "storage.rules still targets the retired `oumagachat` project; "
            "the live project is `oumaga-chat-app`",
        )
        self.assertIn(
            "oumaga-chat-app",
            self.rules,
            "storage.rules must name the live project so the Spark/Blaze status "
            "is checkable against backend-public.json",
        )

    def test_rules_deny_every_path(self):
        code = "\n".join(line.split("//", 1)[0] for line in self.rules.splitlines())
        allows = [line.strip() for line in code.splitlines() if "allow " in line]
        self.assertTrue(allows, "storage.rules declares no rules at all")
        for allow in allows:
            self.assertRegex(
                allow,
                r"allow read, write: if false;$",
                "storage.rules must fail closed while Firebase Storage is not a "
                f"production dependency, found: {allow!r}",
            )

    def test_firebase_config_still_resolves_the_rules_file(self):
        config = json.loads((self.root / "firebase.json").read_text())
        self.assertEqual(config.get("storage", {}).get("rules"), "storage.rules")

    def test_no_android_source_uses_firebase_storage(self):
        offenders = []
        for source in (ROOT / "app").rglob("*.kt"):
            text = source.read_text(encoding="utf-8", errors="replace")
            if "com.google.firebase.storage" in text or "FirebaseStorage" in text:
                offenders.append(str(source.relative_to(self.root)))
        self.assertEqual(
            offenders,
            [],
            "Android code started using Firebase Storage while storage.rules is "
            "inert; GaGa media is served by Supabase Storage",
        )


class FirebaseClientConfigTest(unittest.TestCase):
    def test_android_oauth_certificate_matches_public_manifest(self):
        config = _public()
        firebase = config["firebase"]
        registered = {
            (x["client_id"], x["android_info"]["certificate_hash"])
            for x in _release_client()["oauth_client"]
            if x["client_type"] == 1
        }
        expected = {
            (x["client_id"], x["certificate_hash"])
            for x in firebase["android_oauth_clients"]
        }
        self.assertEqual(registered, expected)
        expected_hashes = {digest.lower() for _, digest in expected}
        self.assertTrue(expected_hashes, "Firebase Android OAuth certificate registrations are missing")
        self.assertTrue(all(len(digest) == 40 for digest in expected_hashes))
        if not config.get("firebase_capabilities", {}).get("google_sign_in"):
            self.assertFalse(
                any(x.get("client_type") == 3 for x in _release_client()["oauth_client"]),
                "Google Sign-In is disabled; web OAuth client must not be exposed",
            )

    def test_no_admin_sdk_secrets_in_android_client_config(self):
        root = json.loads((ROOT / "app/google-services.json").read_text())
        raw = json.dumps(root).lower()
        for forbidden in ("private_key", "service_account", "firebase-adminsdk", "-----begin private key-----"):
            self.assertNotIn(forbidden, raw)
        self.assertEqual(
            root["project_info"]["project_id"],
            _public()["firebase"]["project_id"],
        )
        self.assertTrue(any(
            c["client_info"]["android_client_info"]["package_name"] == "gagachat.app.debug"
            for c in root["client"]
        ))

    def test_generated_config_mirrors_the_public_source_of_truth(self):
        """prepare.py must not invent or drop identity fields."""
        firebase = _public()["firebase"]
        project = json.loads((ROOT / "app/google-services.json").read_text())["project_info"]
        self.assertEqual(project["project_id"], firebase["project_id"])
        self.assertEqual(project["project_number"], firebase["gcm_defaultSenderId"])
        self.assertEqual(project["storage_bucket"], firebase["google_storage_bucket"])
        if firebase.get("firebase_database_url"):
            self.assertEqual(project["firebase_url"], firebase["firebase_database_url"])
        else:
            self.assertNotIn("firebase_url", project)


    def test_android_firebase_project_and_hosting_are_both_oumaga_chat_app(self):
        """Hosting was migrated to oumaga-chat-app; the repo must agree."""
        public = _public()
        firebase = public["firebase"]
        self.assertEqual(firebase["project_id"], "oumaga-chat-app")
        self.assertEqual(str(firebase["gcm_defaultSenderId"]), "685284450078")
        self.assertEqual(
            firebase["google_app_id"],
            "1:685284450078:android:5c09355b760faa9fa5730f",
        )

        hosting_project = public.get("firebase_hosting_project")
        self.assertEqual(hosting_project, "oumaga-chat-app")
        root_config = json.loads((ROOT.parent / "firebase.json").read_text())
        hosting_config = json.loads((ROOT.parent / "hosting/firebase.json").read_text())
        firebaserc = json.loads((ROOT.parent / ".firebaserc").read_text())
        self.assertEqual(root_config["hosting"]["site"], hosting_project)
        self.assertEqual(hosting_config["hosting"]["site"], hosting_project)
        self.assertEqual(firebaserc["projects"]["default"], hosting_project)

    def test_migration_keeps_supabase_as_the_app_backend_source(self):
        """Firebase project changes must not silently replace Supabase config."""
        public = _public()
        self.assertEqual(
            public["SUPABASE_URL"],
            "https://fcjgbbmfqdkucfpqjxae.supabase.co",
        )
        self.assertTrue(public["SUPABASE_ANON_KEY"])
        self.assertTrue(public["SUPABASE_REALTIME_ANON_KEY"])


class ProvisionedOAuthRegistrationTest(unittest.TestCase):
    """The Firebase console already holds the Google OAuth clients.

    They are recorded in `provisioned_*` rather than `oauth_client_id` /
    `android_oauth_clients` because Supabase Auth's Google provider is still
    disabled, so the app must not advertise a sign-in it cannot complete.
    These tests keep that split honest in both directions.
    """

    def setUp(self) -> None:
        self.public = _public()
        self.firebase = self.public["firebase"]
        self.capabilities = self.public.get("firebase_capabilities", {})

    def test_android_certificate_registrations_match_provisioned_firebase_clients(self):
        actual = {
            (entry["client_id"], entry["android_info"]["certificate_hash"].lower())
            for entry in _release_client().get("oauth_client", [])
            if entry.get("client_type") == 1
        }
        expected = {
            (entry["client_id"], entry["certificate_hash"].lower())
            for entry in self.firebase["provisioned_android_oauth_clients"]
        }
        self.assertEqual(actual, expected)
        if not self.capabilities.get("google_sign_in"):
            self.assertFalse(
                any(entry.get("client_type") == 3 for entry in _release_client().get("oauth_client", [])),
                "web OAuth client must stay out of the app while Google Sign-In is disabled",
            )

    def test_provisioned_clients_cover_every_shipping_certificate(self):
        """Enabling sign-in later must not strand a channel without a client."""
        registered = {
            e["certificate_hash"].lower()
            for e in self.firebase["provisioned_android_oauth_clients"]
        }
        registry = json.loads((ROOT / "ci/signing-identities.json").read_text())
        for name, channel in registry["channels"].items():
            if channel.get("status") not in {"verified", "pending"}:
                continue
            if not channel.get("applies_to"):
                continue
            sha1 = channel.get("sha1", "").lower()
            if not sha1:
                continue
            self.assertIn(
                sha1,
                registered,
                f"signing channel {name!r} (sha1 {sha1}) has no Firebase OAuth client; "
                "Google Sign-In would fail with DEVELOPER_ERROR (10) on that channel",
            )

    def test_provisioned_web_client_is_a_google_client_id(self):
        web = self.firebase.get("provisioned_oauth_client_id", "")
        self.assertTrue(web.endswith(".apps.googleusercontent.com"), web)
        self.assertTrue(web.startswith(self.firebase["gcm_defaultSenderId"] + "-"), web)

    def test_provisioned_clients_are_public_configuration_only(self):
        raw = json.dumps(self.firebase).lower()
        for forbidden in ("private_key", "-----begin private key-----", "client_secret"):
            self.assertNotIn(forbidden, raw)


if __name__ == "__main__":
    unittest.main()
