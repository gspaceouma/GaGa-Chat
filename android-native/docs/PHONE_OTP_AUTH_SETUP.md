# GaGa Phone OTP — provider and rollout plan

## Decision

Use Supabase Auth phone OTP as the authentication authority. The Android client calls the existing Supabase Auth `/otp` and `/verify` endpoints. SMS provider credentials stay in Supabase Auth configuration or a server-side Auth Send SMS Hook; never put provider keys in the Android APK.

**First provider to evaluate: Vonage.** Supabase lists Vonage as a directly supported SMS provider, and Vonage publishes Bangladesh-specific SMS and sender-ID requirements. This avoids introducing a custom SMS adapter for the first end-to-end test.

## Provider comparison

| Provider | Trial / free allowance | Bangladesh + international | Supabase integration | Assessment |
|---|---|---|---|---|
| Vonage | New accounts receive €2 demo credit; demo mode is limited to up to 10 destination numbers and appends a demo notice to messages. | Global SMS API; Bangladesh has sender-ID registration requirements on Grameenphone and Robi. Check destination-country price and sender rules in the live dashboard. | Native supported provider | Best first integration/test candidate. Demo is not production delivery. |
| Twilio | 30-day trial, no credit card, 100 SMS and 40 Verify checks. Trial can send only to verified recipients and SMS/voice are restricted to the account signup country. | Trial is not sufficient to validate both Bangladesh and international delivery from a Bangladesh signup. | Native supported provider / Twilio Verify | Good API, but trial geography is a blocker for the requested dual-region test. |
| Nishchit | Test mode sends no SMS; verified email grants ৳5 live credit once. Before first top-up, live messages are restricted to the account owner's verified mobile. | Bangladesh only | Custom Auth Send SMS Hook | Useful local BD smoke test; not a global provider. |
| sms.bd | Free account and trial credits are advertised; production packages have minimum recharge tiers. | Bangladesh-focused, all local operators advertised | Custom Auth Send SMS Hook | Local fallback candidate; confirm exact API access, free-credit amount, KYC and international coverage before selecting. |
| Bird (formerly MessageBird) | Free-to-start account, but SMS usage is balance-funded; no guaranteed free SMS allocation was found. | Global destination-dependent coverage | Supabase's legacy MessageBird adapter only works with pre-transition accounts; new Bird accounts need a custom hook. | Not preferred for a new account. |

## Supabase plan compatibility

The connected GaGa Chat Production organization is on Supabase Free. Supabase currently lists the HTTP/Postgres Send SMS Auth Hook as available on Free and Pro plans. This allows a future region-aware adapter (for example, a Bangladesh gateway for +880 and a global provider for other destinations) without upgrading Supabase. A hook is not needed for the first direct Vonage integration.

## Bangladesh sender compliance

Vonage's Bangladesh country guidance says alphanumeric sender-ID registration is required for Grameenphone and Robi; non-registered sender IDs may be blocked. Generic sender IDs are prohibited. Complete sender registration and validate all destination-operator routes before production.

## Current application implementation

- Login screen: phone-first OTP entry, with email/password retained as fallback.
- Registration screen: phone OTP signup path, with email registration retained as fallback.
- OTP screen: sends one SMS request on entry, verifies the 6-digit code through Supabase Auth, and supports resend with a 60-second client cooldown.
- Phone values are submitted in E.164 form (for example, +8801XXXXXXXXX).
- New users are created through Supabase's OTP endpoint default `create_user=true`; profile completion remains a separate post-auth onboarding step.
- The client does not generate, store, or verify OTP values itself.

## Production gates — do not bypass

1. Create/verify the Vonage account and confirm that Bangladesh and intended international destinations are enabled for the account.
2. Add Vonage API key/secret and sender/originator in Supabase Auth > Sign In / Providers > Phone. Keep credentials server-side.
3. Enable phone signup and phone confirmation only after provider credentials and sender rules are verified.
4. Set OTP length to 6, use Supabase's server-side expiry and rate limits, keep resend cooldown aligned with the Auth configuration, and configure CAPTCHA/abuse controls.
5. Test fresh signup and returning-user login using real +880 and non-BD test SIMs; verify delivery receipts where available.
6. Test invalid, expired, reused, and rate-limited OTPs; account collisions; app restart/session persistence; and sign-out.
7. Do not publish a build as phone-OTP-ready until real SMS delivery and verification pass on physical devices.

## External references

- Supabase phone sign-in: https://supabase.com/docs/guides/auth/phone-login
- Supabase Send SMS Hook: https://supabase.com/docs/guides/auth/auth-hooks/send-sms-hook
- Vonage trial: https://developer.vonage.com/en/messages/getting-started
- Vonage Bangladesh SMS restrictions: https://api.support.vonage.com/hc/en-us/articles/204017633-Bangladesh-SMS-Features-and-Restrictions
- Twilio trial: https://www.twilio.com/docs/usage/trials
- Nishchit developer pricing: https://nishchit.tech/developers/
