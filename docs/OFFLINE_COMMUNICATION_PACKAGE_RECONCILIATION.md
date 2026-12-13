# Offline communication package — reconciliation with the 2.11.0 app

This document maps the supplied `gaga-2.11-offline-communication` copy-in package to the real app modules. The package is an architectural reference, not a second independent implementation. The app already has a durable message database, WorkManager outbox, FCM registration, SIM intents, nearby secure-session code and regional-policy verification. Duplicating those components would create competing message queues, token registration paths and transport policies.

## Integrated in this branch

| Requested capability | Integrated app implementation |
|---|---|
| Global connectivity snapshot | `app/gagachat/transport/GlobalConnectivityManager.kt`: active default network, validation, metered state, transport kind, Android bandwidth estimates and observable changes. `TransportFallbackManager` now consumes the shared snapshot. |
| Regional endpoint resolver | `app/gagachat/transport/RegionalEndpointResolver.kt`: HTTPS-only, exact host allowlist, explicit selected-region resolution and fail-closed behavior. |
| Internet / nearby / SIM fallback | Existing `TransportFallbackManager` + `TransportFallbackPolicy`; SIM remains a separate explicit system-composer/dialer action through `SimCommunicationLauncher`. |
| Offline outbox | Existing central `MessageDao`, `sync:outbox`, `sync:workers`, `OfflineSyncManager` and periodic recovery. Do not create the package's second Room database or a parallel worker. |
| Nearby authentication and encrypted transfer | Existing QR pairing, `NearbySessionRunner`, `NearbySecureChannel` and `NearbyMessageTransport`; only authenticated encrypted nearby text relay is currently supported. |
| Bluetooth LE | Added GaGa service-UUID advertising/scanning to the existing nearby discovery controller. BLE is discovery only; QR authentication and the existing encrypted RFCOMM session remain the pairing/data path. |
| Wi-Fi Direct | Existing nearby discovery/session implementation. |
| Regional policy | Existing `RegionalComplianceConfig` and pinned-key signature verifier; policy activation remains disabled until the issuer private key, production public-key pin and verified policy workflow are provisioned. |
| FCM token registration | Existing `PushTokenRegistrationWorker` + `PushTokenRegistrar`, writing through the app's authenticated device registration API. Keep this as the single FCM registration path. |
| Map camera and tile caching from PR #31 | Integrated `GagaTiledMap` pan/pinch camera, viewport-sized tile coverage and explicit Coil memory/disk cache keys, with coordinate regression tests. |

## Intentionally not duplicated

- `OfflineMessageEntity` / `OfflineOutboxDatabase`: the production app already stores messages in its central Room database and uses the existing durable outbox. A second database would split message state and retry ownership.
- `OfflineOutboxWorker`: the app already uses Hilt WorkManager workers and a shared outbox scheduler.
- `TransportFallbackManager`, `RegionalComplianceConfig`, `NearbySecureSession`, `WifiDirectNearbyManager` and `SimFallbackIntents`: the repository already has equivalent app-level implementations with different package names and integration points.
- `PushProviderManager`: FCM is already integrated. A Huawei HMS implementation cannot be called complete without the HMS SDK, Huawei app identity/signing configuration, provider-specific service and backend token registration/revocation support. The existing FCM path must not be replaced with an unconnected abstraction.

## Remaining implementation and acceptance gates

1. The BLE discovery-to-RFCOMM handoff is now wired: GaGa service UUID advertising/scanning discovers compatible devices, then the existing short-lived QR secret authenticates the encrypted RFCOMM channel. BLE GATT data transport is not implemented; verify BLE discovery and RFCOMM handoff on physical devices.
2. Supply a reviewed, signed endpoint catalog for each approved region. No regional hostnames are invented here. Until a catalog is supplied and verified, the resolver fails closed and existing production routing remains unchanged.
3. Provision the regional policy issuer workflow and production public-key pin. Never trust a database `signature_verified` boolean as cryptographic proof.
4. If HMS is required, supply the Huawei developer app ID, signing certificate fingerprints, SDK configuration and backend provider-registration contract. Otherwise FCM remains the implemented provider.
5. Enforce ciphertext-only persistence and server-side idempotency in the existing message outbox path; test retry after process death, duplicate delivery, expiry, logout and account switching.
6. Test QR, Bluetooth, Wi-Fi Direct and offline recovery on physical Android devices across supported API levels. Nearby relay currently covers text, not media, documents, voice or calls.
7. Validate network snapshots against real metered, captive-portal, weak-signal, VPN, Wi-Fi and cellular transitions. Android bandwidth fields are estimates, not measured throughput. A validated but very-poor link is no longer treated as realtime-usable; an authenticated nearby route can be offered first, while metered-but-usable links remain available for realtime traffic.

## Security and release boundaries

- No `SEND_SMS` or `CALL_PHONE` permission is introduced. Carrier SMS and voice use system UI and require a deliberate user action.
- Discovery is not authentication. No plaintext message may be sent over BLE, Bluetooth sockets or Wi-Fi Direct.
- Endpoint selection must not silently fall back to a different residency region.
- No production backend, Firebase Hosting, DNS, Play Console or published release was changed by this source integration.
- 2.11.0 Build 91 remains the production baseline; PR #32 remains a draft candidate until CI, physical-device and release gates pass.
