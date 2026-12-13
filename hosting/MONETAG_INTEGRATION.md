# Monetag website integration

This integration is intentionally website-only.

## Publisher assets supplied

- Direct Link: https://uplcm.com/4/12487649 (Monetag Direct Link zone/reference 12487649).
- Service-worker configuration: `hosting/public/sw.js`.
  - Ad domain: `3nbf4.com`
  - Service-worker zone ID: `12416623`
  - Loads Monetag's hosted worker: `https://3nbf4.com/act/files/service-worker.min.js?r=sw`

These are separate Monetag assets and use different IDs. Confirm both are still active in the publisher dashboard before enabling further ad formats.

## Current implementation

- The Direct Link appears only as a clearly labelled `Sponsored link (Monetag)` in the website footer. It opens only after a visitor clicks it.
- The supplied service-worker file is published at the site root as `/sw.js`, as required for Monetag website verification/service-worker setup.
- The worker file is served with no-cache headers.
- No Monetag ad tag was supplied for the website head. Do not invent one or enable push/ad formats until the exact dashboard-generated tag is provided.
- No Monetag SDK, service worker, ad redirect, push ad, or ad WebView is added to the native Android app.

## Privacy and policy

The public Privacy Policy discloses the sponsored link and potential third-party processing. Keep the policy accurate if additional ad formats are enabled. Do not request browser notification permission automatically, trigger popups, disguise ads as product controls, or open the Direct Link without a user gesture.

Monetag's published JavaScript SDK documentation is for Telegram Mini Apps. It is not treated as a native Android SDK. Any future native-app monetization requires a supported native integration and a separate Google Play policy review.

## Deployment

The repository's `.github/workflows/deploy-gaga-website.yml` deploys Firebase Hosting only to site/project `oumaga-chat-app`. A merge to `main` that changes the website or Hosting config triggers the workflow's existing push deployment. Alternatively, the workflow can be run manually from `main` with confirmation `DEPLOY`. Verify `https://gagachat.app/sw.js`, the homepage sponsored link, and the live Privacy Policy. Monetag's dashboard installation/website verification check is a separate step.
