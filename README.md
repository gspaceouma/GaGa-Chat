# GaGa Chat — Native Android

GaGa Chat is a real-time messaging and calling product. **This repository contains
the native Android application** (Kotlin + Jetpack Compose) plus the static
marketing / download website served at
[gagachat.app](https://gagachat.app). The
legacy React/Vite web client and its Data Connect / Web Push tooling have been
removed; the Android app is the single app publish target.

> **Hosting note.** `https://gagachat.app` is the canonical public website and download domain. Firebase Hosting site `oumaga-chat-app` keeps `oumaga-chat-app.web.app` as a compatibility hostname for existing app links. See [docs/DNS_AND_SEARCH_CONSOLE.md](docs/DNS_AND_SEARCH_CONSOLE.md) for the restored-domain and Search Console procedure.

| | |
| --- | --- |
| **App id** | `gagachat.app` |
| **Version** | 2.11.3 (versionCode 94) |
| **Min / target SDK** | 26 / 36 |
| **Language / UI** | Kotlin 2.0, Jetpack Compose (Material 3) |
| **Backend** | Supabase (`zgahmufhyiioewsxotjr`) + Firebase (Messaging / Analytics / Crashlytics) |
| **Calling** | LiveKit (WebRTC SFU); signalling over Supabase Realtime; server-issued tokens |

## Layout

```
android-native/            The Android Gradle project (open this in Android Studio)
├── app/                   Application shell, Hilt wiring, navigation, push, deep links
├── core/                  common · model · database · network · data · ui · firebase
├── feature/               onboarding · auth · home · chat · contacts · people ·
│                          groups · qr · wallet · calls · profile · settings
├── sync/                  outbox · workers (WorkManager)
├── build-logic/           Gradle convention plugins
├── ci/                    prepare.py + backend-public.json (public backend config)
└── docs/, play/           Engineering docs and Play Store assets
supabase/                  Backend edge functions + SQL migrations
└── functions/livekit-token/  Server-only LiveKit JWT minting (native calling)
hosting/public/            Static website (gagachat.app) — landing + APK download
```

## Build

The project targets **JDK 17**, **AGP 8.10.1**, **Gradle 8.11.1**, **Kotlin 2.0.21**.

```bash
cd android-native
python3 ci/prepare.py          # writes local.properties + app/google-services.json
gradle :app:assembleRelease    # or :app:bundleRelease for the Play Store AAB
```

`ci/prepare.py` reads the public backend identifiers from `ci/backend-public.json`
and generates the local, git-ignored configuration files. Release signing reads
`GAGA_RELEASE_STORE_FILE`, `GAGA_RELEASE_STORE_PASSWORD`, `GAGA_RELEASE_KEY_ALIAS`
and `GAGA_RELEASE_KEY_PASSWORD` from Gradle properties or the environment; when
they are absent the build produces an unsigned artifact.

See [`android-native/README.md`](android-native/README.md) for the full
architecture, module map and engineering notes, and
[`android-native/CHANGELOG.md`](android-native/CHANGELOG.md) for release history.

## Website

`hosting/public/` is a static site deployed to **Firebase Hosting** (site
`oumaga-chat-app`, custom domain `gagachat.app`). It hosts the landing page, the
`/download` page, the App Links file (`/.well-known/assetlinks.json`) and the
`/downloads/gaga-latest.apk` redirect. Deploy with:

```bash
firebase deploy --only hosting --project oumaga-chat-app
```

The custom domain is the primary public host; the Firebase `web.app` hostname remains a compatibility fallback. Release deploys go through
`hosting/deploy_verified_release.py`, which verifies the artifacts and the
signing certificate before publishing.

The download redirects in `firebase.json` point at the current GitHub Release;
bump them together with the app version on every release.

## Backend

The Android app talks directly to Supabase (PostgREST + Realtime + Storage +
GoTrue) and to Firebase Cloud Messaging. Supabase Edge Functions provide server-side workflows including LiveKit token issuance,
Firebase push dispatch, call lifecycle support, account deletion, media retention,
view-once media, translation, transcription, link previews, and wallet/card integrations.
The `livekit-token` function authenticates the caller, verifies call membership, and
mints a short-lived room-scoped LiveKit JWT so the LiveKit API secret never ships inside the APK.
