import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { retentionChunkCount } from "./retention_result.ts";
import { storageObject } from "./storage_object.ts";

type QueueRow = {
  id: string;
  storage_url: string;
};

function jwtRole(token: string): string | null {
  try {
    const part = token.split(".")[1];
    if (!part) return null;
    const base64 = part.replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64 + "=".repeat((4 - (base64.length % 4)) % 4);
    const bytes = Uint8Array.from(atob(padded), (c) => c.charCodeAt(0));
    const claims = JSON.parse(new TextDecoder().decode(bytes));
    return typeof claims.role === "string" ? claims.role : null;
  } catch {
    return null;
  }
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") {
    return new Response("Method not allowed", { status: 405 });
  }

  const authorization = request.headers.get("authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) {
    return new Response("Service role authorization required", { status: 401 });
  }
  const token = authorization.slice("Bearer ".length);
  if (jwtRole(token) !== "service_role") {
    return new Response("Forbidden", { status: 403 });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    return new Response("Storage retention worker is not configured", { status: 503 });
  }

  let expectedOrigin: string;
  try {
    expectedOrigin = new URL(supabaseUrl).origin;
  } catch {
    return new Response("Storage retention worker has an invalid project URL", { status: 503 });
  }

  const client = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await client.rpc("gaga_expired_media_queue_batch", {
    p_limit: 100,
  });

  if (error) {
    return Response.json({ error: "queue_read_failed" }, { status: 500 });
  }

  const rows = (data ?? []) as QueueRow[];
  const groups = new Map<string, Map<string, string[]>>();
  const invalid: string[] = [];

  for (const row of rows) {
    const object = storageObject(row.storage_url, expectedOrigin);
    if (!object) {
      invalid.push(row.id);
      continue;
    }
    const bucketPaths = groups.get(object.bucket) ?? new Map<string, string[]>();
    const ids = bucketPaths.get(object.path) ?? [];
    ids.push(row.id);
    bucketPaths.set(object.path, ids);
    groups.set(object.bucket, bucketPaths);
  }

  let deletedObjects = 0;
  let failedObjects = 0;

  for (const [bucket, paths] of groups) {
    const entries = [...paths.entries()];
    for (let offset = 0; offset < entries.length; offset += 100) {
      const chunk = entries.slice(offset, offset + 100);
      const { error: removeError } = await client.storage
        .from(bucket)
        .remove(chunk.map(([path]) => path));

      for (const [, ids] of chunk) {
        if (removeError) {
          await client.rpc("gaga_record_expired_media_failure", {
            p_ids: ids,
            p_error: String(removeError.message).slice(0, 500),
          });
          const count = retentionChunkCount({
            objectCount: ids.length,
            removed: false,
            markedDeleted: false,
          });
          deletedObjects += count.deletedObjects;
          failedObjects += count.failedObjects;
        } else {
          const { error: markError } = await client.rpc("gaga_mark_expired_media_deleted", {
            p_ids: ids,
          });
          const count = retentionChunkCount({
            objectCount: ids.length,
            removed: true,
            markedDeleted: !markError,
          });
          deletedObjects += count.deletedObjects;
          failedObjects += count.failedObjects;
          if (markError) {
            await client.rpc("gaga_record_expired_media_failure", {
              p_ids: ids,
              p_error: "Queue deletion was not confirmed",
            });
          }
        }
      }
    }
  }

  if (invalid.length > 0) {
    await client.rpc("gaga_record_expired_media_failure", {
      p_ids: invalid,
      p_error: "Unsupported or malformed Storage URL",
    });
    failedObjects += invalid.length;
  }

  return Response.json({
    inspected: rows.length,
    deletedObjects,
    failedObjects,
    remainingBatch: rows.length === 100,
  });
});
