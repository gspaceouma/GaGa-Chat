// Bounded, fixed-order account backup pagination. This endpoint is not deployed by this PR.
import { buildPrivateChatMediaManifest } from "../account-backup-export/media_manifest.mjs";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const PAGE_SIZE = 250;
const MAX_PAGE_BYTES = 2 * 1024 * 1024;
const MAX_ROWS_PER_SECTION = 5000;
const MAX_DEPENDENCY_ROWS = 5000;
const MAX_FILTER_IDS = 100;
const TIMEOUT_MS = 12_000;
const ORDER_BY_TABLE: Record<string, string> = {
  profiles: "id.asc",
  users: "id.asc",
  privacy_settings: "owner_id.asc",
  notification_preferences: "owner_id.asc",
  user_settings: "user_id.asc",
  chats: "created_at.asc,id.asc",
  chat_user_settings: "chat_id.asc",
  chat_preferences: "owner_id.asc",
  chat_reads: "created_at.asc,id.asc",
  chat_hidden_users: "hidden_at.asc,chat_id.asc",
  chat_pinned_messages: "pinned_at.asc,message_id.asc",
  friendships: "created_at.asc,id.asc",
  friend_requests: "created_at.asc,id.asc",
  blocked_users: "created_at.asc,id.asc",
  favorite_friends: "created_at.asc,friend_id.asc",
  group_members: "joined_at.asc,id.asc",
  group_join_requests: "requested_at.asc,id.asc",
  saved_messages: "saved_at.asc,id.asc",
  message_drafts: "created_at.asc,id.asc",
  notifications: "created_at.asc,id.asc",
  call_history: "created_at.asc,id.asc",
  scheduled_messages: "created_at.asc,id.asc",
  groups: "created_at.asc,id.asc",
  messages: "created_at.asc,id.asc",
};

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function response(payload: unknown, status = 200): Response {
  const encoded = JSON.stringify(payload);
  if (status === 200 && new TextEncoder().encode(encoded).byteLength > MAX_PAGE_BYTES) {
    return response({ error: "This export page exceeds the safe transfer size. Reduce page size before retrying." }, 413);
  }
  return new Response(encoded, {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "private, no-store, max-age=0",
      "Pragma": "no-cache",
      "Vary": "Authorization",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

async function timedFetch(input: string, init: RequestInit): Promise<Response> {
  return fetch(input, { ...init, signal: AbortSignal.timeout(TIMEOUT_MS) });
}

async function authenticatedUser(authorization: string): Promise<{ id: string } | null> {
  if (!authorization.startsWith("Bearer ") || !SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  const result = await timedFetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: authorization },
  }).catch(() => null);
  if (!result?.ok) return null;
  const user = await result.json().catch(() => null);
  return typeof user?.id === "string" ? { id: user.id } : null;
}

type Filter = readonly [string, string];
type ExportSection = {
  name: string;
  table: string;
  columns: string;
  filters: (userId: string, authorization: string) => Filter[] | Promise<Filter[]>;
};

function inFilter(values: string[]): string {
  return `in.(${values.map(value => `"${value.replaceAll("\\", "\\\\").replaceAll('"', '\\"')}"`).join(",")})`;
}

async function selectRows(
  authorization: string,
  table: string,
  columns: string,
  filters: readonly Filter[],
  limit: number,
  offset = 0,
): Promise<Record<string, unknown>[]> {
  const params = new URLSearchParams({
    select: columns,
    limit: String(limit),
    offset: String(offset),
    order: ORDER_BY_TABLE[table] ?? "id.asc",
  });
  for (const [key, value] of filters) params.set(key, value);
  const result = await timedFetch(`${SUPABASE_URL}/rest/v1/${table}?${params.toString()}`, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: authorization, Accept: "application/json" },
  }).catch(() => null);
  if (!result?.ok) {
    console.error("account-backup-export-page query failed", table, result?.status ?? "network");
    throw new Error("An account-data section could not be read safely.");
  }
  const rows = await result.json().catch(() => null);
  if (!Array.isArray(rows)) throw new Error("The account-data service returned an invalid page.");
  return rows;
}

async function selectDependency(
  authorization: string,
  table: string,
  columns: string,
  filters: readonly Filter[],
): Promise<Record<string, unknown>[]> {
  const rows: Record<string, unknown>[] = [];
  for (let offset = 0; offset <= MAX_DEPENDENCY_ROWS; offset += PAGE_SIZE) {
    const page = await selectRows(authorization, table, columns, filters, PAGE_SIZE, offset);
    rows.push(...page);
    if (rows.length > MAX_DEPENDENCY_ROWS) throw new Error("A required account index exceeds its safe limit.");
    if (page.length < PAGE_SIZE) return rows;
  }
  return rows;
}

const SECTIONS: ExportSection[] = [
  { name: "profile", table: "profiles", columns: "id,privacy_settings,notification_settings,created_at,updated_at", filters: (id: string) => [["id", `eq.${id}`] as Filter] },
  { name: "user_profile", table: "users", columns: "id,email,name,display_name,username,avatar,cover_image,bio,status,status_message,phone,location,website,pronouns,social_links,created_at,updated_at", filters: (id: string) => [["id", `eq.${id}`] as Filter] },
  { name: "privacy_settings", table: "privacy_settings", columns: "owner_id,last_seen,profile_photo,read_receipts,message_permission,call_permission,discovery,updated_at", filters: (id: string) => [["owner_id", `eq.${id}`] as Filter] },
  { name: "notification_preferences", table: "notification_preferences", columns: "owner_id,categories,quiet_hours_enabled,quiet_hours_start,quiet_hours_end,reminder_rules,updated_at", filters: (id: string) => [["owner_id", `eq.${id}`] as Filter] },
  { name: "user_settings", table: "user_settings", columns: "user_id,privacy_settings,notification_settings,media_auto_download,data_saver_mode,created_at,updated_at,appearance_settings,data_settings,accessibility_settings,call_settings,app_notification_settings", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "chats", table: "chats", columns: "id,type,name,avatar,description,participants,admins,created_by,archived,pinned,created_at,updated_at,pinned_at,disappearing_messages,circle_type,announcements_only", filters: (id: string) => [["participants", `cs.{${id}}`] as Filter] },
  { name: "chat_user_settings", table: "chat_user_settings", columns: "chat_id,user_id,pinned,muted,archived,updated_at,disappearing_seconds", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "chat_preferences", table: "chat_preferences", columns: "owner_id,defaults,updated_at", filters: (id: string) => [["owner_id", `eq.${id}`] as Filter] },
  { name: "chat_reads", table: "chat_reads", columns: "id,chat_id,user_id,last_read_message_id,last_read_at,created_at,updated_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "chat_hidden_users", table: "chat_hidden_users", columns: "chat_id,user_id,hidden_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "chat_pinned_messages", table: "chat_pinned_messages", columns: "chat_id,message_id,pinned_by,pinned_at", filters: (id: string) => [["pinned_by", `eq.${id}`] as Filter] },
  { name: "friendships", table: "friendships", columns: "id,user_id,friend_id,created_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "friend_requests", table: "friend_requests", columns: "id,from_user_id,to_user_id,status,message,created_at,updated_at", filters: (id: string) => [["or", `(from_user_id.eq.${id},to_user_id.eq.${id})`] as Filter] },
  { name: "blocked_users", table: "blocked_users", columns: "id,blocker_id,blocked_id,reason,created_at", filters: (id: string) => [["blocker_id", `eq.${id}`] as Filter] },
  { name: "favorite_friends", table: "favorite_friends", columns: "user_id,friend_id,created_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "group_memberships", table: "group_members", columns: "id,group_id,user_id,role,joined_at,custom_role_key", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "group_join_requests", table: "group_join_requests", columns: "id,group_id,user_id,invite_id,status,requested_at,reviewed_by,reviewed_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "saved_messages", table: "saved_messages", columns: "id,user_id,message_id,chat_id,sender_id,content,type,media_url,saved_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "message_drafts", table: "message_drafts", columns: "id,chat_id,user_id,draft_text,reply_to,created_at,updated_at", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "notifications", table: "notifications", columns: "id,user_id,type,title,body,read,actor_id,created_at,from_id", filters: (id: string) => [["user_id", `eq.${id}`] as Filter] },
  { name: "call_history", table: "call_history", columns: "id,chat_id,caller_id,callee_id,type,status,duration,started_at,ended_at,created_at,end_reason,call_quality", filters: (id: string) => [["or", `(caller_id.eq.${id},callee_id.eq.${id},participant_ids.cs.{${id}})`] as Filter] },
  { name: "scheduled_messages", table: "scheduled_messages", columns: "id,chat_id,sender_id,content,type,media_url,media_urls,reply_to,scheduled_for,status,sent_message_id,created_at,updated_at", filters: (id: string) => [["sender_id", `eq.${id}`] as Filter] },
  { name: "groups", table: "groups", columns: "id,name,description,avatar,created_by,is_public,created_at,updated_at,circle_type,announcements_only", filters: async (id: string, auth: string) => {
    const memberships = await selectDependency(auth, "group_members", "group_id", [["user_id", `eq.${id}`]]);
    const ids = [...new Set(memberships.map(row => row.group_id).filter((value): value is string => typeof value === "string"))];
    if (ids.length > MAX_FILTER_IDS) throw new Error("Group membership index exceeds the safe filter window.");
    return ids.length ? [["id", inFilter(ids)] as Filter] : [["id", "eq.00000000-0000-4000-8000-000000000000"] as Filter];
  } },
  { name: "messages", table: "messages", columns: "id,chat_id,sender_id,content,type,media_url,media_urls,read,edited,reply_to,reactions,forwarded_from,disappearing_timer,created_at,updated_at,expires_at", filters: async (id: string, auth: string) => {
    const [chats, settings] = await Promise.all([
      selectDependency(auth, "chats", "id,disappearing_messages", [["participants", `cs.{${id}}`]]),
      selectDependency(auth, "chat_user_settings", "chat_id,disappearing_seconds", [["user_id", `eq.${id}`]]),
    ]);
    const settingsByChat = new Map(settings.map(row => [String(row.chat_id), Number(row.disappearing_seconds ?? 0)]));
    const ids = chats.filter(row => Number(row.disappearing_messages ?? 0) === 0 && Number(settingsByChat.get(String(row.id)) ?? 0) === 0)
      .map(row => row.id).filter((value): value is string => typeof value === "string");
    if (ids.length > MAX_FILTER_IDS) throw new Error("Chat membership index exceeds the safe filter window.");
    if (!ids.length) return [["chat_id", "eq.__no_eligible_chat__"] as Filter];
    const now = new Date().toISOString();
    return [
      ["chat_id", inFilter(ids)] as Filter,
      ["destroyed", "eq.false"] as Filter,
      ["or", `(expires_at.is.null,expires_at.gt.${now})`] as Filter,
      ["or", "(disappearing_timer.is.null,disappearing_timer.eq.0)"] as Filter,
      ["disappearing_initiated_at", "is.null"] as Filter,
    ];
  } },
] as const;

type Cursor = { v: 1; section: number; offset: number };

function encodeCursor(cursor: Cursor): string {
  return btoa(JSON.stringify(cursor)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

function decodeCursor(value: unknown): Cursor {
  if (value === undefined || value === null || value === "") return { v: 1, section: 0, offset: 0 };
  if (typeof value !== "string" || value.length > 256 || !/^[A-Za-z0-9_-]+$/.test(value)) {
    throw new Error("Invalid export cursor.");
  }
  const normalized = value.replaceAll("-", "+").replaceAll("_", "/");
  const decoded = JSON.parse(atob(normalized + "=".repeat((4 - normalized.length % 4) % 4)));
  if (decoded?.v !== 1 || !Number.isInteger(decoded.section) || !Number.isInteger(decoded.offset) ||
      decoded.section < 0 || decoded.section >= SECTIONS.length || decoded.offset < 0 ||
      decoded.offset > MAX_ROWS_PER_SECTION || decoded.offset % PAGE_SIZE !== 0) {
    throw new Error("Invalid export cursor.");
  }
  return decoded as Cursor;
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders });
  if (request.method !== "POST") return response({ error: "Method not allowed" }, 405);

  const authorization = request.headers.get("Authorization") ?? "";
  const user = await authenticatedUser(authorization);
  if (!user) return response({ error: "Sign in to GaGa again before creating an account backup." }, 401);

  try {
    const declaredBodyLength = Number(request.headers.get("Content-Length") ?? "0");
    if (Number.isFinite(declaredBodyLength) && declaredBodyLength > 512) {
      return response({ error: "Pagination request is too large." }, 413);
    }
    let bodyText = "";
    if (request.body) {
      const reader = request.body.getReader();
      const chunks: Uint8Array[] = [];
      let totalBytes = 0;
      try {
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          totalBytes += value.byteLength;
          if (totalBytes > 512) {
            await reader.cancel();
            return response({ error: "Pagination request is too large." }, 413);
          }
          chunks.push(value);
        }
      } finally {
        reader.releaseLock();
      }
      const bodyBytes = new Uint8Array(totalBytes);
      let offset = 0;
      for (const chunk of chunks) {
        bodyBytes.set(chunk, offset);
        offset += chunk.byteLength;
      }
      bodyText = new TextDecoder("utf-8", { fatal: true }).decode(bodyBytes);
    }
    let body: unknown = {};
    try {
      body = bodyText ? JSON.parse(bodyText) : {};
    } catch {
      return response({ error: "Pagination request must be valid JSON." }, 400);
    }
    if (!body || typeof body !== "object" || Array.isArray(body) ||
        Object.keys(body).some(key => key !== "cursor")) {
      return response({ error: "Only the server-issued pagination cursor is accepted." }, 400);
    }
    const cursor = decodeCursor(body.cursor);
    const section = SECTIONS[cursor.section];
    const filters = await section.filters(user.id, authorization);
    const remaining = MAX_ROWS_PER_SECTION - cursor.offset;
    const limit = Math.min(PAGE_SIZE, remaining || 1);
    const rows = await selectRows(
      authorization,
      section.table,
      section.columns,
      filters,
      limit,
      cursor.offset,
    );
    if (cursor.offset === MAX_ROWS_PER_SECTION && rows.length > 0) {
      return response({ error: "This account section exceeds its safe export limit." }, 413);
    }
    if (cursor.offset + rows.length > MAX_ROWS_PER_SECTION) {
      return response({ error: "This account section exceeds its safe export limit." }, 413);
    }

    const sectionComplete = rows.length < PAGE_SIZE;
    const next = sectionComplete
      ? cursor.section + 1 < SECTIONS.length ? { v: 1 as const, section: cursor.section + 1, offset: 0 } : null
      : { v: 1 as const, section: cursor.section, offset: cursor.offset + rows.length };
    const mediaManifest = section.name === "messages"
      ? buildPrivateChatMediaManifest(rows, SUPABASE_URL)
      : [];

    return response({
      format: "gaga-account-backup-page",
      schema_version: 1,
      account_id: user.id,
      section: section.name,
      offset: cursor.offset,
      page_size: PAGE_SIZE,
      rows,
      media_manifest: mediaManifest,
      section_complete: sectionComplete,
      next_cursor: next ? encodeCursor(next) : null,
      complete: next === null,
      exclusions: [
        "Today and deferred daily-routine data",
        "Deleted, destroyed, expired, disappearing and view-once content",
        "OAuth tokens, OTPs, device/FCM tokens, credentials and recovery secrets",
        "Wallet balances, ledgers, payment state, virtual-card data and subscription entitlements",
        "Presence, typing, call signaling, diagnostics and ephemeral transport state",
      ],
      limitations: [
        "Each page is read under the caller JWT and current RLS policies; any page error aborts the client-side export.",
        "The cursor controls pagination only and is not an authorization credential. Account identity always comes from the verified JWT.",
        "The client must accept pages only in the exact returned order, verify offsets and section completion, and discard the staged export if any page is missing or repeated.",
        "Media manifest entries are references only. Each media object must be fetched separately using the caller JWT so Storage RLS is re-evaluated.",
        "This endpoint is not a database snapshot. Concurrent account changes during export can affect pagination; client must record the export window and report that limitation.",
        "Wallet balances, ledgers, payment state and subscription entitlements are not restorable from account backup.",
      ],
    });
  } catch {
    return response({ error: "GaGa could not safely export this account-data page. No complete backup should be created." }, 503);
  }
});
