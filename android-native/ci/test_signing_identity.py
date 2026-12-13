"""Regression tests for the GaGa release identity gate.

These tests run without an Android SDK. They lock in the invariants that the
2.8.22 and 2.8.24 builds violated: one production identity, registered with
Firebase, and never a throwaway certificate.
"""
from __future__ import annotations

import json
import unittest
from pathlib import Path

import verify_apk_identity as gate

ROOT = Path(__file__).resolve().parents[1]


class RegistryTests(unittest.TestCase):
    def setUp(self) -> None:
        self.registry = gate.load_json(gate.DEFAULT_REGISTRY)

    def test_registry_is_valid(self) -> None:
        lines = gate.validate_registry(self.registry)
        self.assertTrue(any("registry OK" in line for line in lines))

    def test_active_identity_matches_both_pin_files(self) -> None:
        identity = gate.active_identity(self.registry)
        for pin_path in (gate.RELEASE_PIN, gate.DIRECT_PIN):
            pin = gate.load_json(pin_path)
            self.assertEqual(gate._norm(pin["sha256"]), gate._norm(identity["sha256"]), pin_path.name)
            self.assertEqual(gate._norm(pin["sha1"]), gate._norm(identity["sha1"]), pin_path.name)
            self.assertEqual(pin["alias"], identity["alias"], pin_path.name)

    def test_active_signing_sha1_is_registered_with_firebase(self) -> None:
        # Firebase certificate registration is project metadata; it remains
        # valid even when Google Sign-In is not enabled as an app capability.
        identity = gate.active_identity(self.registry)
        self.assertIn(gate._norm(identity["sha1"]), gate.firebase_oauth_sha1s())

    def test_registered_oauth_clients_do_not_enable_google_sign_in(self) -> None:
        # OAuth client metadata alone must not silently turn on the feature.
        self.assertFalse(gate.google_sign_in_enabled())
        self.assertTrue(gate.firebase_oauth_sha1s())

    def test_throwaway_certificates_are_never_active(self) -> None:
        active = gate._norm(gate.active_identity(self.registry)["sha256"])
        rejected = {gate._norm(c["sha256"]) for c in self.registry["rejected_candidates"]}
        self.assertNotIn(active, rejected)
        # The two known bad builds must stay documented.
        self.assertIn(
            "1fcdeb9fc47a0642a794232f78e84696936b3ebac472046d57f480d284fa60a3", rejected
        )
        self.assertIn(
            "4f23340f7a22cb6c26e4efda653fa57c1af2d976b6f830d1927848c4c2806230", rejected
        )
        # The supplied 2.8.26 / versionCode 81 APK used a fourth throwaway key
        # that reuses the production Dhaka distinguished name. It must stay
        # recorded as rejected so it is never mistaken for the release identity.
        self.assertIn(
            "1b7c2dc75dbcdd5a9b10330cf4b1f54363bda94a8e3e8237f7d4787811edaf9a", rejected
        )

    def test_supplied_2_8_26_apk_identity_is_not_production(self) -> None:
        active = gate._norm(gate.active_identity(self.registry)["sha256"])
        supplied = "1b7c2dc75dbcdd5a9b10330cf4b1f54363bda94a8e3e8237f7d4787811edaf9a"
        self.assertNotEqual(active, supplied)
        # Its SHA-1 must not be registered with Firebase; that is exactly why
        # Google Sign-In fails on that build.
        self.assertNotIn(
            "fc5b1e8fbdaa1c088524f001e8fa14d460bdb713", gate.firebase_oauth_sha1s()
        )

    def test_phantom_pin_is_gone(self) -> None:
        pin = gate.load_json(gate.RELEASE_PIN)
        self.assertNotEqual(gate._norm(pin["sha256"]), "a51b9841779b2bcfd655a46904ca7735355414f2b0842d690981bf68d62020e9")

    def test_unverified_active_channel_is_rejected(self) -> None:
        broken = json.loads(json.dumps(self.registry))
        broken["channels"]["production"]["status"] = "pending"
        with self.assertRaises(gate.IdentityError):
            gate.active_identity(broken)

    def test_pending_play_upload_key_can_never_be_active(self) -> None:
        # The replacement Play upload key is documented but unverified. It must
        # never be selectable as the signing identity until Play accepts it.
        pending = self.registry["channels"].get("play_upload_pending")
        self.assertIsNotNone(pending, "play_upload_pending channel must stay documented")
        self.assertEqual(pending["status"], "pending")
        self.assertNotIn(
            gate._norm(pending["sha256"]),
            {gate._norm(c["sha256"]) for c in self.registry["rejected_candidates"]},
            "a pending upload key is not a rejected throwaway; keep the two lists distinct",
        )
        broken = json.loads(json.dumps(self.registry))
        broken["active_channel"] = "play_upload_pending"
        with self.assertRaises(gate.IdentityError):
            gate.active_identity(broken)

    def test_unregistered_sha1_is_rejected(self) -> None:
        broken = json.loads(json.dumps(self.registry))
        broken["channels"]["production"]["sha1"] = "0" * 40
        with self.assertRaises(gate.IdentityError):
            gate.validate_registry(broken)

    def test_mismatched_pin_file_is_rejected(self) -> None:
        broken = json.loads(json.dumps(self.registry))
        original = gate.RELEASE_PIN.read_text(encoding="utf-8")
        try:
            gate.RELEASE_PIN.write_text(
                json.dumps({"package": "gagachat.app", "sha256": "1" * 64}),
                encoding="utf-8",
            )
            with self.assertRaises(gate.IdentityError):
                gate.validate_registry(broken)
        finally:
            gate.RELEASE_PIN.write_text(original, encoding="utf-8")

    def test_mismatched_pin_alias_is_rejected(self) -> None:
        broken = json.loads(json.dumps(self.registry))
        pin = gate.load_json(gate.RELEASE_PIN)
        pin["alias"] = "stale-alias"
        original = gate.RELEASE_PIN.read_text(encoding="utf-8")
        try:
            gate.RELEASE_PIN.write_text(json.dumps(pin), encoding="utf-8")
            with self.assertRaises(gate.IdentityError):
                gate.validate_registry(broken)
        finally:
            gate.RELEASE_PIN.write_text(original, encoding="utf-8")


class ParserTests(unittest.TestCase):
    def test_normalisation(self) -> None:
        self.assertEqual(gate._norm("DD:6B:6F:16"), "dd6b6f16")

    def test_identity_error_is_runtime_error(self) -> None:
        self.assertTrue(issubclass(gate.IdentityError, RuntimeError))


if __name__ == "__main__":
    unittest.main()
