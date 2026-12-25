import test from "node:test";
import assert from "node:assert/strict";
import { buildMessage, errorCode, sendBatch } from "../payload.ts";

let handler;
const SERVICE = "ci-test-service-role-secret";
const PROJECT = "oumagachat";
const config = {
  SUPABASE_URL: "https://example.supabase.co",
  SUPABASE_SERVICE_ROLE_KEY: SERVICE,
  FCM_PROJECT_ID: PROJECT,
  FCM_CLIENT_EMAIL: "ci@example.iam.gserviceaccount.com",
  FCM_PRIVATE_KEY: "",
};
globalThis.Deno = { env: { get: name => config[name] ?? "" }, serve: fn => { handler = fn; } };
await import("../index.ts");

const recipient = "22222222-2222-4222-8222-222222222222";
const request = ({ body = { user_id: recipient, type: "friend_request" }, service = true, method = "POST" } = {}) => {
  const headers = { "Content-Type": "application/json" };
  if (service) headers.Authorization = `Bearer ${SERVICE}`;
  return handler(new Request("https://example/functions/v1/send-fcm-push", {
    method, headers, body: method === "POST" ? JSON.stringify(body) : undefined,
  }));
};

test("requires server-only authorization and POST", async () => {
  assert.equal((await request({ service: false })).status, 401);
  assert.equal((await request({ method: "GET" })).status, 405);
  assert.equal((await request({ body: { user_id: recipient, type: "other" } })).status, 400);
  assert.equal((await request({ body: { type: "call" } })).status, 400);
});

test("never loads revoked devices; returns zero devices without false delivery claim", async () => {
  const requested = [];
  globalThis.fetch = async url => {
    const value = String(url);
    requested.push(value);
    // The regional policy RPC is checked before querying device tokens.
    if (value.endsWith("/rest/v1/rpc/gaga_regional_push_allowed")) return Response.json(true);
    return Response.json([]);
  };
  const res = await request();
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), {
    success: true, sent: 0, validated: 0, reason: "no_tokens",
    dry_run: false, project_id: PROJECT,
  });
  const policyRequest = requested.find(value => value.endsWith("/rest/v1/rpc/gaga_regional_push_allowed"));
  assert.ok(policyRequest, "regional policy must be checked before device lookup");
  const deviceRequest = requested.find(value => value.includes("/rest/v1/user_devices?"));
  assert.ok(deviceRequest, "device tokens should be queried only after policy allows push");
  const u = new URL(deviceRequest);
  assert.equal(u.searchParams.get("revoked_at"), "is.null");
  assert.equal(u.searchParams.get("user_id"), `eq.${recipient}`);
  assert.equal(u.searchParams.get("push_token"), "not.is.null");
});

test("friend requests and accepted events use data-only notification with correct owner", () => {
  for (const type of ["friend_request", "friend_accepted"]) {
    const message = buildMessage({
      type,
      user_id: recipient,
      title: type === "friend_request" ? "New friend request" : "Friend request accepted",
      body: "Open GaGa to see friend updates.",
      event_id: `${type}:request-1`,
      data: {
        request_id: "33333333-3333-4333-8333-333333333333",
        actor_id: "11111111-1111-4111-8111-111111111111",
      },
    }, "device-token");
    assert.equal(message.token, "device-token");
    assert.equal(message.data.type, type);
    assert.equal(message.data.recipient_user_id, recipient);
    assert.equal(message.data.request_id, "33333333-3333-4333-8333-333333333333");
    assert.equal(message.data.actor_id, "11111111-1111-4111-8111-111111111111");
    assert.equal(message.data.body, "Open GaGa to see friend updates.");
    assert.equal(message.android.priority, "high");
    assert.equal("notification" in message, false);
    assert.equal(message.data.call_id, undefined);
  }
});

test("invalid FCM token gets invalidated but another device can still receive", async () => {
  const revoked = [];
  const requests = [];
  const result = await sendBatch({
    body: { user_id: recipient, type: "friend_request" },
    tokens: ["stale-token", "valid-token"],
    project: PROJECT,
    bearer: "test-google-access-token",
    dryRun: false,
    fetcher: async (_url, init) => {
      const requestBody = JSON.parse(init.body);
      requests.push(requestBody.message);
      if (requestBody.message.token === "stale-token") {
        return Response.json({
          error: { status: "NOT_FOUND", details: [{ errorCode: "UNREGISTERED" }] },
        }, { status: 404 });
      }
      return Response.json({ name: "projects/ci/messages/message-id" });
    },
    invalidate: async token => { revoked.push(token); },
  });
  assert.deepEqual(revoked, ["stale-token"]);
  assert.deepEqual(requests.map(x => x.token), ["stale-token", "valid-token"]);
  assert.equal(result.sent, 1);
  assert.equal(result.failed, 1);
  assert.equal(result.success, true);
  assert.equal(result.partial, true);
  assert.equal(result.retryable, false);
  assert.deepEqual(result.errors, ["UNREGISTERED"]);
});

test("all UNREGISTERED tokens are terminal and do not request a retry", async () => {
  const revoked = [];
  const result = await sendBatch({
    body: { user_id: recipient, type: "message", chat_id: "chat-1" },
    tokens: ["stale-token"],
    project: PROJECT, bearer: "ci-token", dryRun: false,
    fetcher: async () => Response.json({
      error: { status: "NOT_FOUND", details: [{ errorCode: "UNREGISTERED" }] },
    }, { status: 404 }),
    invalidate: async token => { revoked.push(token); },
  });
  assert.deepEqual(revoked, ["stale-token"]);
  assert.equal(result.sent, 0);
  assert.equal(result.failed, 1);
  assert.equal(result.success, true);
  assert.equal(result.partial, false);
  assert.equal(result.retryable, false);
  assert.deepEqual(result.errors, ["UNREGISTERED"]);
});

test("does not revoke devices on unrelated FCM transport failure", async () => {
  const revoked = [];
  const result = await sendBatch({
    body: { user_id: recipient, type: "call", call_id: "call-1" },
    tokens: ["valid-token"],
    project: PROJECT, bearer: "ci-token", dryRun: false,
    fetcher: async () => Response.json({
      error: { status: "PERMISSION_DENIED", details: [] },
    }, { status: 403 }),
    invalidate: async token => { revoked.push(token); },
  });
  assert.equal(result.failed, 1);
  assert.equal(result.success, false);
  assert.equal(result.retryable, true);
  assert.deepEqual(revoked, []);
  assert.deepEqual(result.errors, ["PERMISSION_DENIED"]);
});

test("partial delivery with a non-terminal error does not retry accepted devices", async () => {
  const revoked = [];
  const result = await sendBatch({
    body: { user_id: recipient, type: "message", chat_id: "chat-1" },
    tokens: ["valid-token", "denied-token"],
    project: PROJECT, bearer: "ci-token", dryRun: false,
    fetcher: async (_url, init) => {
      const token = JSON.parse(init.body).message.token;
      if (token === "valid-token") return Response.json({ name: "projects/ci/messages/id" });
      return Response.json({ error: { status: "PERMISSION_DENIED" } }, { status: 403 });
    },
    invalidate: async token => { revoked.push(token); },
  });
  assert.equal(result.sent, 1);
  assert.equal(result.failed, 1);
  assert.equal(result.success, true);
  assert.equal(result.partial, true);
  assert.equal(result.retryable, false);
  assert.deepEqual(result.errors, ["PERMISSION_DENIED"]);
  assert.deepEqual(revoked, []);
});

test("FCM error extraction handles UNREGISTERED detail", () => {
  assert.equal(errorCode({ error: { status: "NOT_FOUND", details: [{ errorCode: "UNREGISTERED" }] } }), "UNREGISTERED");
});

test("a mention is flagged so Android files it under Mentions", () => {
  const plain = buildMessage({
    type: "message", user_id: recipient, chat_id: "chat-1",
    sender_name: "Ada", message_preview: "hello",
  }, "device-token");
  assert.equal(plain.data.mention, undefined);
  assert.equal(plain.data.is_mention, undefined);

  for (const is_mention of [true, "true"]) {
    const mentioned = buildMessage({
      type: "message", user_id: recipient, chat_id: "chat-1",
      sender_name: "Ada", message_preview: "@Bob hello", is_mention,
    }, "device-token");
    // NotificationCategory.MENTIONS matches `mention == "true"`, so this exact
    // key/value pair is the contract between the sender and the inbox filter.
    assert.equal(mentioned.data.mention, "true");
    assert.equal(mentioned.data.is_mention, "true");
    // The push stays a normal message: it must not hijack the chat deep link.
    assert.equal(mentioned.data.type, "message");
    assert.equal(mentioned.data.chat_id, "chat-1");
  }

  // A non-boolean truthy value must not silently mark everything as a mention.
  const bogus = buildMessage({
    type: "message", user_id: recipient, chat_id: "chat-1", is_mention: "false",
  }, "device-token");
  assert.equal(bogus.data.mention, undefined);
});
