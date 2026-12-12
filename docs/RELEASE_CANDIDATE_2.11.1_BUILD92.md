# GaGa 2.11.1 Build 92 — Release Candidate

Date: 2026-12-11

## Candidate identity

- Android application ID: `gagachat.app`
- Version name: `2.11.1`
- Version code: `92`
- Candidate source branch: `release/2.11.1-build-92-candidate`
- Feature integration parent: `feature/pr32-completion-offline-media-btle`
- Production baseline retained unchanged: `production/2.11.0-source` (2.11.0 / Build 91)
- Required production signing alias: `gaga-release`
- Required production signing SHA-256: `c8c02d08fb92a228eabd06c7a08651a0119e696ed50d97a4f914a709f84a1d91`

This is a release-candidate validation branch. It is not a declaration that the app is production-ready, signed, Play-accepted, or approved for publication.

## Scope carried into the candidate

The candidate branch includes the accumulated Android/native and backend work present in its feature integration parent, including chat and media UX, calling and notification work, wallet and security work, nearby QR/Bluetooth/Wi-Fi Direct foundations, regional configuration, and offline/sync transport foundations.

The following nearby-media protocol groundwork is present:
- bounded GMED media frame codec (48 KiB chunks; 50 MiB maximum file);
- sequential bounded-memory assembler with transfer-ID, chunk-order, length and SHA-256 checks;
- versioned transfer metadata bound to client message ID, conversation, sender, recipient and media type;
- unit tests for codec, assembler and metadata validation.

These protocol components are not yet an end-to-end nearby media delivery implementation. The session dispatcher, sender streaming, receiver private-file lifecycle and Room/media repository persistence are not complete.

## Validation gates

The Android repair workflow is enabled for this release branch and is expected to run on every push. It covers:
- backend authorization/security unit tests;
- release version and Play update-policy checks;
- signing identity registry and certificate-pin checks;
- Firebase public configuration and OAuth client checks;
- release Kotlin compilation, APK and AAB assembly;
- module unit-test suites for model, UI, data, network, chat, auth, home, QR, calls, wallet, profile/settings as configured by the workflow;
- compact APK validation;
- signing fingerprint verification when the release secrets are available;
- artifact and checksum packaging.

The CI result must be checked against the exact final candidate commit. A privacy-only workflow is not an Android build/test pass.

## Explicit release blockers / manual verification

1. Nearby media is not end-to-end. Do not advertise offline photo/document/voice-note transfer as complete.
2. Physical Android device tests for QR pairing, Bluetooth RFCOMM, Wi-Fi Direct discovery/recovery, background behavior and nearby reconnection remain required.
3. Regional policy signing is not provisioned. Keep regional policy activation fail-closed.
4. Retention worker physical Storage deletion and trusted scheduling have not been verified end-to-end. Do not run destructive cleanup against production.
5. The staging schema is a narrow fixture, not a full production schema replay. Reconcile the live schema baseline and migration ledger before any production migration.
6. SIM fallback is a user-confirmed system handoff, not automatic SMS transport or internet-free app messaging.
7. Confirm the production keystore secrets actually match the pinned certificate. If CI cannot sign with that exact identity, treat produced APK/AAB as unsigned and not Play-ready.
8. Confirm Play Console acceptance of the configured upload key and verify Play App Signing/update compatibility.
9. Perform device smoke tests for sign-in, push/background notifications, chat/media, group chat, audio/video calls, wallet, privacy/security and upgrade installation from the supported production build.

## Release policy

- Do not merge this candidate to the production branch until all required CI and manual gates pass.
- Do not apply the PR #32 migrations to production as part of this candidate validation.
- Do not publish unsigned artifacts or artifacts signed by a throwaway key.
- Preserve 2.11.0 Build 91 source and release history unchanged.
- Record the exact final source SHA, workflow run IDs, artifact hashes, signer fingerprint and device-test evidence before publication.
