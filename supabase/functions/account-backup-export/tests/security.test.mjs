import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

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
  assert.match(source, /Cache-Control':?\s*["']private, no-store/);
});

test("messages exclude destroyed, expired, and disappearing content", () => {
  assert.match(source, /\["destroyed", "eq\.false"\]/);
  assert.match(source, /expires_at\.is\.null,expires_at\.gt/);
  assert.match(source, /disappearing_timer\.is\.null,disappearing_timer\.eq\.0/);
  assert.match(source, /\["disappearing_initiated_at", "is\.null"\]/);
});

test("sensitive server-authoritative and transport data are not exported", () => {
  assert.match(source, /Wallet balances, ledgers, payment intents/);
  assert.match(source, /OAuth tokens, OTPs, device\/FCM tokens/);
  assert.doesNotMatch(source, /sections\.wallets\s*=/);
  assert.doesNotMatch(source, /sections\.call_signaling\s*=/);
  assert.doesNotMatch(source, /sections\.today_preferences\s*=/);
});

test("response explicitly warns that media is not yet part of the archive", () => {
  assert.match(source, /Media URLs are references only; media bytes are not included/);
  assert.match(source, /Android client must encrypt it before writing any file or uploading it to Google Drive/);
});
