# Frontend theme audit — screen by screen (2.9.0)

This audit walks every screen in the native Android app and records how it gets
its colours. The goal is a single, consistent **GaGa Logo Green** identity: no
screen may invent its own brand colour, and every screen must read from the
shared theme (`MaterialTheme.colorScheme`, `GagaTheme.accents`,
`GagaTheme.brandGradient`, `GagaDimens`) so light/dark mode and the palette
switch work everywhere.

Legend:

- **Scaffold** — uses `GagaScaffold` (shared title bar, background, insets) or is
  intentionally full-bleed (splash, welcome, call, media viewer).
- **Scheme** — number of `MaterialTheme.colorScheme.*` reads.
- **Accents** — reads `GagaTheme.accents.*` for feature-tinted icons.
- **Literal** — remaining `Color(0x…)` / `Color.White` / `Color.Black` uses,
  each justified below.

## Auth

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `SplashScreen` | full-bleed | 4 | – | 0 | Brand mark + `background`/`primary` from theme. |
| `WelcomeScreen` | full-bleed | 7 | 1 | 0 | Marketing hero uses `brandGradient`. |
| `IntroductionScreen` | full-bleed | 5 | 1 | 0 | Page indicators use `primary` / `outlineVariant`. |
| `LoginScreen` | `GagaScaffold` | 2 | – | 0 | All controls are shared components. |
| `RegisterScreen` | `GagaScaffold` | 2 | – | 0 | — |
| `OtpScreen` | `GagaScaffold` | 4 | – | 0 | — |
| `ResetPasswordScreen` | `GagaScaffold` | 2 | – | 0 | — |

## Onboarding

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `ProfileSetupScreen` | `GagaScaffold` | 3 | – | 0 | — |
| `PrivacyPreferencesScreen` | `GagaScaffold` | 5 | – | 0 | — |
| `PermissionsScreen` | `GagaScaffold` | 5 | 1 | 0 | Per-permission accent tints; state re-read on resume. |
| `WelcomeCompleteScreen` | full-bleed | 4 | 1 | 0 | Confetti uses accents. |

## Main shell

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `HomeScreen` (Chats) | `GagaScaffold` | 5 | 2 | 0 | Shortcut cards use accents. |
| `CallHistoryScreen` (Calls) | `GagaScaffold` | 10 | – | 0 | — |
| `ProfileScreen` (Me) | `GagaScaffold` | 37 | 14 | 11 | Literals are the full-screen avatar/cover viewer (`Color.Black`, `Color.White` on imagery) — intentional. |
| `MoreScreen` | `GagaScaffold` | 6 | 2 | 0 | Reachable from Home, no longer a tab. |

## Chat

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `ChatScreen` | `GagaScaffold` | 22 | – | 0 | Bubbles read `outgoingBubble`/`incomingBubble`. |
| `ChatInfoScreen` | `GagaScaffold` | 22 | – | 2 | `Color.Black.copy(0.45f)` scrim behind the cover image — intentional. |
| `MediaViewer` | full-bleed | – | – | yes | Black canvas + white chrome is the correct media-viewer convention. |
| `GagaTiledMap` | component | – | – | yes | Map tiles are literal cartography colours; pin uses a red marker. |

## People / groups / contacts / QR

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `PeopleScreen` | `GagaScaffold` | 3 | – | 0 | — |
| `DiscoverScreen` | `GagaScaffold` | 7 | – | 0 | — |
| `GroupsScreen` | `GagaScaffold` | 2 | – | 0 | — |
| `CreateGroupScreen` | `GagaScaffold` | 7 | – | 0 | — |
| `GroupInfoScreen` | `GagaScaffold` | 16 | – | 0 | — |
| `ContactsScreen` | `GagaScaffold` | – | – | 0 | Delegates all colour to shared list items. |
| `MyQrScreen` | `GagaScaffold` | 7 | – | 0 | QR modules use `onSurface`. |
| `AddByCodeScreen` | `GagaScaffold` | 6 | – | 0 | — |

## Calls

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `ActiveCallScreen` | full-bleed | 10 | – | 34 | Always-dark call canvas. `CallBackground` and the group tile were re-tinted from WhatsApp teal to **GaGa Logo Green** near-black (`#111111` / `#202020`). White chrome on dark video is intentional. |

## Wallet

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `WalletScreen` | `GagaScaffold` | 31 | – | 7 | White text on the gradient coin card — intentional. |
| `SendCoinsScreen` | `GagaScaffold` | 6 | – | 0 | — |
| `ExternalWalletScreen` | `GagaScaffold` | 6 | – | 0 | — |

## Settings (screens + sub-screens)

| Screen | Scaffold | Scheme | Accents | Literal | Notes |
|---|---|---|---|---|---|
| `SettingsScreen` | `GagaScaffold` | 11 | 2 | 0 | — |
| `NotificationsSettingsScreen` | `GagaScaffold` | many | – | 0 | **New**: permission banner when the OS blocks notifications. |
| `PrivacySettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `AppearanceSettingsScreen` | `GagaScaffold` | many | – | 0 | Palette swatches come from `previewSwatches`. |
| `StorageSettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `AboutSettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `AppPermissionsScreen` | `GagaScaffold` | many | – | 0 | State shown as icon + text, never colour alone. |
| `SecuritySettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `AccessibilitySettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `LanguageSettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `DeleteAccountSettingsScreen` | `GagaScaffold` | many | – | 0 | — |
| `SecurityPrivacyHubScreen` | `GagaScaffold` | 4 | – | 0 | — |
| `GettingStartedScreen` | `GagaScaffold` | 10 | 1 | 0 | — |
| `HelpSupportScreen` | `GagaScaffold` | 10 | – | 0 | — |
| `NotificationInboxScreen` | `GagaScaffold` | 5 | – | 0 | — |
| `SavedMessagesScreen` | `GagaScaffold` | 3 | – | 0 | — |
| `BlockedUsersScreen` | `GagaScaffold` | – | – | 0 | Delegates to shared list items. |
| `EditProfileScreen` | `GagaScaffold` | 3 | – | 0 | — |
| `AppUpdateScreen` | `GagaScaffold` | 8 | – | 0 | — |

## What this pass changed

1. **First-launch notification permission** — new `NotificationPermissionGate`
   shows a themed rationale dialog on first open (Android 13+), then the real
   system dialog, and remembers the answer. If the user permanently denies, the
   dialog offers a direct link to the app's notification settings.
2. **Call canvas re-tinted** — `ActiveCallScreen`'s hardcoded WhatsApp-teal
   `#0B141A` / `#1B1B1D` became GaGa Logo Green near-black `#111111` / `#202020`, so the
   call screen matches the rest of the app.
3. **Notifications settings banner** — `NotificationsSettingsScreen` now shows a
   prominent `errorContainer` banner with an **Enable** action whenever the OS
   will not deliver notifications, instead of burying the state in a row.
4. **Permissions screen refresh-on-resume** — the onboarding permissions screen
   re-reads every runtime permission when the app resumes, so returning from
   Settings updates the "N of M allowed" counter and the Allow buttons.

## Standing rules for new screens

- Never write `Color(0x…)` for a brand or surface colour. Use
  `MaterialTheme.colorScheme.*`, `GagaTheme.accents.*` or
  `GagaTheme.brandGradient`.
- `Color.Black` / `Color.White` are allowed only on top of user imagery or video
  (media viewer, call canvas, full-screen photo), where the content itself owns
  the background.
- Every screen that is not intentionally full-bleed must use `GagaScaffold`.
- Convey state with icon **and** text, not colour alone (accessibility).
- Run `./gradlew :core:ui:testDebugUnitTest` — `ColorContrastTest` enforces
  WCAG AA (≥ 4.5:1) on every palette.
