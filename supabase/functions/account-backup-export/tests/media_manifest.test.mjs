import test from "node:test";
import assert from "node:assert/strict";
import { buildPrivateChatMediaManifest, parseOwnedPrivateMediaReference } from "../media_manifest.mjs";

const origin = "https://zgahmufhyiioewsxotjr.supabase.co";
const sender = "11111111-1111-4111-8111-111111111111";
const other = "22222222-2222-4222-8222-222222222222";

test("accepts only the expected private bucket and sender-owned object path", () => {
  assert.deepEqual(
    parseOwnedPrivateMediaReference(
      origin + "/storage/v1/object/public/chat-media/" + sender + "/photo.jpg",
      origin,
      sender,
    ),
    { bucket: "chat-media", object_path: sender + "/photo.jpg" },
  );
});

test("accepts the documented legacy messages/sender path", () => {
  assert.deepEqual(
    parseOwnedPrivateMediaReference(
      origin + "/storage/v1/object/public/voice-messages/messages/" + sender + "/voice.ogg",
      origin,
      sender,
    ),
    { bucket: "voice-messages", object_path: "messages/" + sender + "/voice.ogg" },
  );
});

test("rejects foreign origins, public buckets, mismatched owners and signed URLs", () => {
  const base = origin + "/storage/v1/object/public/chat-media/" + sender + "/photo.jpg";
  assert.equal(parseOwnedPrivateMediaReference(base.replace(origin, "https://attacker.example"), origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(base.replace("chat-media", "avatars"), origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(base, origin, other), null);
  assert.equal(parseOwnedPrivateMediaReference(base + "?token=secret", origin, sender), null);
});

test("rejects malformed paths and encoded path traversal", () => {
  assert.equal(parseOwnedPrivateMediaReference(origin + "/storage/v1/object/public/chat-media/../other.jpg", origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(origin + "/storage/v1/object/public/chat-media/" + sender + "/%2e%2e/secret", origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(origin + "/storage/v1/object/public/chat-media/" + sender + "/%2Fetc", origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(origin + "/storage/v1/object/public/chat-media/" + sender + "/%5Cetc", origin, sender), null);
  assert.equal(parseOwnedPrivateMediaReference(origin + "/storage/v1/object/public/chat-media/" + sender + "/%00secret", origin, sender), null);
});

test("manifest deduplicates objects and retains each eligible message reference", () => {
  const url = origin + "/storage/v1/object/public/chat-media/" + sender + "/shared.jpg";
  const manifest = buildPrivateChatMediaManifest([
    { id: "m1", chat_id: "c1", sender_id: sender, media_url: url, media_urls: [url] },
    { id: "m2", chat_id: "c1", sender_id: sender, media_url: url },
    { id: "m3", chat_id: "c1", sender_id: other, media_url: url },
  ], origin);
  assert.equal(manifest.length, 1);
  assert.equal(manifest[0].references.length, 3);
  assert.equal(manifest[0].references.filter(item => item.message_id === "m3").length, 0);
  assert.equal("signed_url" in manifest[0], false);
});
