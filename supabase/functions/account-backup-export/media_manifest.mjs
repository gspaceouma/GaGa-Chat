const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const PRIVATE_CHAT_BUCKETS = new Set(["chat-media", "voice-messages"]);

/**
 * Accept only durable URLs from this project's private chat buckets.
 * The path owner must match the sender of the eligible message that references it.
 * Signed URLs, query strings, fragments, foreign origins and public buckets are rejected.
 */
export function parseOwnedPrivateMediaReference(value, expectedOrigin, senderId) {
  if (typeof value !== "string" || !value || typeof senderId !== "string" || !UUID.test(senderId)) return null;
  let expected;
  let parsed;
  try {
    expected = new URL(expectedOrigin).origin;
    parsed = new URL(value);
  } catch {
    return null;
  }
  if (parsed.protocol !== "https:" || parsed.origin !== expected || parsed.username || parsed.password) return null;
  if (parsed.search || parsed.hash) return null;

  const prefix = "/storage/v1/object/public/";
  if (!parsed.pathname.startsWith(prefix)) return null;
  const rest = parsed.pathname.slice(prefix.length);
  const slash = rest.indexOf("/");
  if (slash <= 0 || slash === rest.length - 1) return null;
  const bucket = rest.slice(0, slash);
  if (!PRIVATE_CHAT_BUCKETS.has(bucket)) return null;

  const encodedSegments = rest.slice(slash + 1).split("/");
  if (encodedSegments.length < 2 || encodedSegments.some(segment => !segment)) return null;
  const segments = [];
  try {
    for (const encoded of encodedSegments) {
      const decoded = decodeURIComponent(encoded);
      if (!decoded || decoded === "." || decoded === ".." || decoded.includes("/") || decoded.includes("\\\\") || decoded.includes("\\0")) return null;
      segments.push(decoded);
    }
  } catch {
    return null;
  }

  const owner = UUID.test(segments[0])
    ? segments[0]
    : segments[0] === "messages" && UUID.test(segments[1] ?? "")
      ? segments[1]
      : null;
  if (!owner || owner.toLowerCase() !== senderId.toLowerCase()) return null;

  return { bucket, object_path: segments.join("/") };
}

/**
 * Produces a reference-only manifest. This does not prove that an object still
 * exists or authorize a download; Storage RLS must authorize each download later.
 */
export function buildPrivateChatMediaManifest(messages, expectedOrigin) {
  const objects = new Map();
  for (const message of messages ?? []) {
    const senderId = message?.sender_id;
    const references = [
      { value: message?.media_url, role: "primary" },
      ...(Array.isArray(message?.media_urls) ? message.media_urls.map(value => ({ value, role: "attachment" })) : []),
    ];
    for (const reference of references) {
      const parsed = parseOwnedPrivateMediaReference(reference.value, expectedOrigin, senderId);
      if (!parsed) continue;
      const key = parsed.bucket + ":" + parsed.object_path;
      const item = objects.get(key) ?? {
        bucket: parsed.bucket,
        object_path: parsed.object_path,
        references: [],
      };
      if (!item.references.some(entry => entry.message_id === message.id && entry.role === reference.role)) {
        item.references.push({
          message_id: message.id,
          chat_id: message.chat_id,
          sender_id: senderId,
          role: reference.role,
        });
      }
      objects.set(key, item);
    }
  }
  return [...objects.values()].sort((a, b) =>
    (a.bucket + "/" + a.object_path).localeCompare(b.bucket + "/" + b.object_path)
  );
}
