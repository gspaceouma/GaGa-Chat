import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { buildPrivateChatMediaManifest } from "../media_manifest.mjs";

const source = readFileSync(new URL("../index.ts", import.meta.url), "utf8");

test("backup export uses only the caller JWT and never a service-role key", () => {
  assert.match(source, /Authorization:\s*authorization/);
  assert.match(source, /authenticatedUser\(authorization\)/);
  assert.doesNotMatch(source, /SUPABASE_SERVICE_ROLE_KEY/);
  assert.doesNotMatch(source, /service_role/i);
});

test("client cannot choose target account, tables, columns, or filters", () => {
  assert.match(source, /The client cannot choose tables, columns, filters, or another account ID/);
  assert.match(source, /const userId = user\.id/);
  assert.doesNotMatch(source, /request\.json\(/);
  assert.doesNotMatch(source, /from\(body\./);
  assert.doesNotMatch(source, /select\s*\(\s*["']\*["']\s*\)/);
  assert.doesNotMatch(source, /select=\*/);
});

test("export is explicit, bounded, and fails closed", () => {
  assert.match(source, /MAX_ROWS_PER_TABLE = 5000/);
  assert.match(source, /MAX_RESPONSE_BYTES = 12 \* 1024 \* 1024/);
  assert.match(source, /if \(!response\?\.ok\)/);
  assert.match(source, /throw new Error\("One or more account-data sections could not be read safely\."/);
  assert.match(source, /"Cache-Control":\s*"private, no-store/);
});

test("messages exclude destroyed, expired, and disappearing content", () => {
  assert.match(source, /\["destroyed", "eq\.false"\]/);
  assert.match(source, /expires_at\.is\.null,expires_at\.gt/);
  assert.match(source, /disappearing_timer\.is\.null,disappearing_timer\.eq\.0/);
  assert.match(source, /\["disappearing_initiated_at", "is\.null"\]/);
});

test("sensitive server-authoritative and transport data are not exported", () => {
  assert.match(source, /Wallet balances, ledgers, payment state/);
  assert.match(source, /OAuth tokens, OTPs, device\/FCM tokens/);
  assert.doesNotMatch(source, /sections\.wallets\s*=/);
  assert.doesNotMatch(source, /sections\.call_signaling\s*=/);
  assert.doesNotMatch(source, /sections\.today_preferences\s*=/);
});

test("response explicitly warns that media is not yet part of the archive", () => {
  assert.match(source, /Media URLs are references only; media bytes are not included/);
  assert.match(source, /Android client must encrypt it before writing any file or uploading it to Google Drive/);
});

test("export emits a reference-only private media manifest", () => {
  assert.match(source, /buildPrivateChatMediaManifest\(sections\.messages/);
  assert.match(source, /media_manifest:\s*mediaManifest/);
  assert.match(source, /does not prove object existence or authorize a download/);
});

test("media manifest enforces origin, private bucket and sender ownership", () => {
  const origin = "https://zgahmufhyiioewsxotjr.supabase.co";
  const sender = "11111111-1111-4111-8111-111111111111";
  const foreign = "22222222-2222-4222-8222-222222222222";
  const owned = origin + "/storage/v1/object/public/chat-media/" + sender + "/photo.jpg";
  const manifest = buildPrivateChatMediaManifest([
    { id: "m1", chat_id: "c1", sender_id: sender, media_url: owned, media_urls: [owned] },
    { id: "m2", chat_id: "c1", sender_id: foreign, media_url: owned },
    { id: "m3", chat_id: "c1", sender_id: sender, media_url: owned + "?token=must-not-be-kept" },
    { id: "m4", chat_id: "c1", sender_id: sender, media_url: owned.replace("chat-media", "avatars") },
  ], origin);
  assert.equal(manifest.length, 1);
  assert.equal(manifest[0].bucket, "chat-media");
  assert.equal(manifest[0].references.length, 2);
  assert.equal("signed_url" in manifest[0], false);
});

test("reviewed projections exclude chat lock secrets and call transport diagnostics", () => {
  const chatsProjection = source.match(/selectOwnedRows\\(authorization, "chats", "([^"]+)"/)?.[1] ?? "";
  const callProjection = source.match(/selectOwnedRows\\(authorization, "call_history", "([^"]+)"/)?.[1] ?? "";
  const draftProjection = source.match(/selectOwnedRows\\(authorization, "message_drafts", "([^"]+)"/)?.[1] ?? "";

  assert.ok(chatsProjection.length > 0, "chat projection must remain explicit");
  assert.ok(callProjection.length > 0, "call-history projection must remain explicit");
  assert.ok(draftProjection.length > 0, "draft projection must remain explicit");
  assert.doesNotMatch(chatsProjection, /lock_value|lock_type|chat_locked|invite_code/);
  assert.doesNotMatch(callProjection, /signaling|room_id|diagnostics|last_heartbeat_at/);
  assert.match(draftProjection, /user_id/);
  assert.doesNotMatch(source, /selectOwnedRows\\(authorization, "[^"]+", "\\*"/);
});
