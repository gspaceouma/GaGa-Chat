// Account backup export v1.
import { buildPrivateChatMediaManifest } from "./media_manifest.mjs";
// Runs only with a caller JWT and uses that JWT for every PostgREST query.
// No service-role client, user-supplied user ID, dynamic table name, or SELECT *.
const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const PAGE_SIZE = 400;
const MAX_ROWS_PER_TABLE = 5000;
const MAX_RESPONSE_BYTES = 12 * 1024 * 1024;
const TIMEOUT_MS = 12_000;

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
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

function fail(status: number, message: string): Response {
  return jsonResponse({ error: message }, status);
}

async function timedFetch(input: string, init: RequestInit): Promise<Response> {
  return fetch(input, { ...init, signal: AbortSignal.timeout(TIMEOUT_MS) });
}

async function authenticatedUser(authorization: string): Promise<{ id: string } | null> {
  if (!authorization.startsWith("Bearer ") || !SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  const response = await timedFetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: authorization },
  }).catch(() => null);
  if (!response?.ok) return null;
  const user = await response.json().catch(() => null);
  return typeof user?.id === "string" ? { id: user.id } : null;
}

type Filter = readonly [string, string];

async function selectOwnedRows(
  authorization: string,
  table: string,
  columns: string,
  filters: readonly Filter[],
): Promise<Record<string, unknown>[]> {
  const rows: Record<string, unknown>[] = [];
  for (let offset = 0; offset <= MAX_ROWS_PER_TABLE; offset += PAGE_SIZE) {
    const params = new URLSearchParams({ select: columns, limit: String(PAGE_SIZE), offset: String(offset) });
    for (const [key, value] of filters) params.set(key, value);
    const response = await timedFetch(`${SUPABASE_URL}/rest/v1/${table}?${params.toString()}`, {
      headers: {
        apikey: SUPABASE_ANON_KEY,
        Authorization: authorization,
        Accept: "application/json",
      },
    }).catch(() => null);
    if (!response?.ok) {
      // Fail the complete export rather than silently producing a misleading partial archive.
      console.error("account-backup-export query failed", table, response?.status ?? "network");
      throw new Error("One or more account-data sections could not be read safely.");
    }
    const page = await response.json().catch(() => null);
    if (!Array.isArray(page)) throw new Error("The account-data service returned an invalid result.");
    rows.push(...page);
    if (rows.length > MAX_ROWS_PER_TABLE) {
      throw new Error("This account section is too large for one export. A resumable export is required.");
    }
    if (page.length < PAGE_SIZE) break;
  }
  return rows;
}

function inFilter(values: string[]): string {
  // Chat ids are text. PostgREST's quoted in-list form safely handles commas and spaces.
  return `in.(${values.map(value => `"${value.replaceAll("\\", "\\\\").replaceAll('"', '\\"')}"`).join(",")})`;
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders });
  if (request.method !== "POST") return fail(405, "Method not allowed");

  const authorization = request.headers.get("Authorization") ?? "";
  const user = await authenticatedUser(authorization);
  if (!user) return fail(401, "Sign in to GaGa again before creating an account backup.");

  // The client cannot choose tables, columns, filters, or another account ID.
  // The body is intentionally ignored; identity comes only from the verified JWT.
  const userId = user.id;
  const now = new Date().toISOString();

  try {
    const sections: Record<string, Record<string, unknown>[]> = {};

    const [
      profile,
      userProfile,
      privacy,
      notificationPreferences,
      userSettings,
      chats,
      chatSettings,
      chatPreferences,
      chatReads,
      hiddenChats,
      pinnedMessages,
      friendships,
      friendRequests,
      blockedUsers,
      favorites,
      groupMemberships,
      joinRequests,
      savedMessages,
      drafts,
      notifications,
      callHistory,
      scheduledMessages,
    ] = await Promise.all([
      selectOwnedRows(authorization, "profiles", "id,privacy_settings,notification_settings,created_at,updated_at", [["id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "users", "id,email,name,display_name,username,avatar,cover_image,bio,status,status_message,phone,location,website,pronouns,social_links,created_at,updated_at", [["id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "privacy_settings", "owner_id,last_seen,profile_photo,read_receipts,message_permission,call_permission,discovery,updated_at", [["owner_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "notification_preferences", "owner_id,categories,quiet_hours_enabled,quiet_hours_start,quiet_hours_end,reminder_rules,updated_at", [["owner_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "user_settings", "user_id,privacy_settings,notification_settings,media_auto_download,data_saver_mode,created_at,updated_at,appearance_settings,data_settings,accessibility_settings,call_settings,app_notification_settings", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "chats", "id,type,name,avatar,description,participants,admins,created_by,archived,pinned,created_at,updated_at,pinned_at,disappearing_messages,circle_type,announcements_only", [["participants", `cs.{${userId}}`]]),
      selectOwnedRows(authorization, "chat_user_settings", "chat_id,user_id,pinned,muted,archived,updated_at,disappearing_seconds", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "chat_preferences", "owner_id,defaults,updated_at", [["owner_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "chat_reads", "id,chat_id,user_id,last_read_message_id,last_read_at,created_at,updated_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "chat_hidden_users", "chat_id,user_id,hidden_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "chat_pinned_messages", "chat_id,message_id,pinned_by,pinned_at", [["pinned_by", `eq.${userId}`]]),
      selectOwnedRows(authorization, "friendships", "id,user_id,friend_id,created_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "friend_requests", "id,from_user_id,to_user_id,status,message,created_at,updated_at", [["or", `(from_user_id.eq.${userId},to_user_id.eq.${userId})`]]),
      selectOwnedRows(authorization, "blocked_users", "id,blocker_id,blocked_id,reason,created_at", [["blocker_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "favorite_friends", "user_id,friend_id,created_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "group_members", "id,group_id,user_id,role,joined_at,custom_role_key", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "group_join_requests", "id,group_id,user_id,invite_id,status,requested_at,reviewed_by,reviewed_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "saved_messages", "id,user_id,message_id,chat_id,sender_id,content,type,media_url,saved_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "message_drafts", "id,chat_id,user_id,draft_text,reply_to,created_at,updated_at", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "notifications", "id,user_id,type,title,body,read,actor_id,created_at,from_id", [["user_id", `eq.${userId}`]]),
      selectOwnedRows(authorization, "call_history", "id,chat_id,caller_id,callee_id,type,status,duration,started_at,ended_at,created_at,end_reason,call_quality", [["or", `(caller_id.eq.${userId},callee_id.eq.${userId},participant_ids.cs.{${userId}})`]]),
      selectOwnedRows(authorization, "scheduled_messages", "id,chat_id,sender_id,content,type,media_url,media_urls,reply_to,scheduled_for,status,sent_message_id,created_at,updated_at", [["sender_id", `eq.${userId}`]]),
    ]);

    sections.profile = profile;
    sections.user_profile = userProfile;
    sections.privacy_settings = privacy;
    sections.notification_preferences = notificationPreferences;
    sections.user_settings = userSettings;
    sections.chats = chats;
    sections.chat_user_settings = chatSettings;
    sections.chat_preferences = chatPreferences;
    sections.chat_reads = chatReads;
    sections.chat_hidden_users = hiddenChats;
    sections.chat_pinned_messages = pinnedMessages;
    sections.friendships = friendships;
    sections.friend_requests = friendRequests;
    sections.blocked_users = blockedUsers;
    sections.favorite_friends = favorites;
    sections.group_memberships = groupMemberships;
    sections.group_join_requests = joinRequests;
    sections.saved_messages = savedMessages;
    sections.message_drafts = drafts;
    sections.notifications = notifications;
    sections.call_history = callHistory;
    sections.scheduled_messages = scheduledMessages;

    const groupIds = [...new Set(groupMemberships.map(row => row.group_id).filter((id): id is string => typeof id === "string"))];
    sections.groups = groupIds.length
      ? await selectOwnedRows(authorization, "groups", "id,name,description,avatar,created_by,is_public,created_at,updated_at,circle_type,announcements_only", [["id", inFilter(groupIds)]])
      : [];

    const userChatSettings = new Map(chatSettings.map(row => [String(row.chat_id), Number(row.disappearing_seconds ?? 0)] as const));
    const safeChatIds = chats
      .filter(row => Number(row.disappearing_messages ?? 0) === 0 && Number(userChatSettings.get(String(row.id)) ?? 0) === 0)
      .map(row => row.id)
      .filter((id): id is string => typeof id === "string");
    sections.messages = safeChatIds.length
      ? await selectOwnedRows(
        authorization,
        "messages",
        "id,chat_id,sender_id,content,type,media_url,media_urls,read,edited,reply_to,reactions,forwarded_from,disappearing_timer,created_at,updated_at,expires_at",
        [
          ["chat_id", inFilter(safeChatIds)],
          ["destroyed", "eq.false"],
          ["or", `(expires_at.is.null,expires_at.gt.${now})`],
          ["or", "(disappearing_timer.is.null,disappearing_timer.eq.0)"],
          ["disappearing_initiated_at", "is.null"],
        ],
      )
      : [];

    const mediaManifest = buildPrivateChatMediaManifest(sections.messages ?? [], SUPABASE_URL);
    const rowCount = Object.values(sections).reduce((sum, rows) => sum + rows.length, 0);
    const archive = {
      format: "gaga-account-backup-export",
      schema_version: 1,
      generated_at: now,
      account_id: userId,
      export_mode: "read-only-data-export",
      sections,
      media_manifest: mediaManifest,
      exclusions: [
        "Today and deferred daily-routine data",
        "Deleted, destroyed, expired, disappearing and view-once content",
        "OAuth tokens, OTPs, device/FCM tokens, credentials and recovery secrets",
        "Wallet balances, ledgers, payment state, virtual-card data and subscription entitlements",
        "Presence, typing, call signaling, diagnostics and other ephemeral transport state",
        "Unverified media objects and public-bucket files without explicit ownership references",
      ],
      limitations: [
        "Media URLs are references only; media bytes are not included in this export.",
        "The media_manifest contains only sender-path-matched references from eligible messages; it does not prove object existence or authorize a download. Each media download must be re-authorized through the caller\u2019s Storage RLS policy.",
        "This export is not encrypted by the server. The Android client must encrypt it before writing any file or uploading it to Google Drive.",
        "Restore is not implemented by this endpoint. Do not replay server-authoritative records from this archive.",
        "Every selected table is additionally constrained by the caller's RLS policies; any query error aborts the entire export.",
      ],
      counts: Object.fromEntries(Object.entries(sections).map(([name, rows]) => [name, rows.length])),
      total_rows: rowCount,
    };

    const encoded = JSON.stringify(archive);
    const size = new TextEncoder().encode(encoded).byteLength;
    if (size > MAX_RESPONSE_BYTES) {
      return fail(413, "This account backup is larger than the current export limit. Resumable encrypted export is required.");
    }

    return new Response(encoded, {
      status: 200,
      headers: {
        ...corsHeaders,
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": "private, no-store, max-age=0",
        "Pragma": "no-cache",
        "Vary": "Authorization",
        "X-Content-Type-Options": "nosniff",
        "Content-Length": String(size),
      },
    });
  } catch {
    return fail(503, "GaGa could not safely export every approved account-data section. No backup archive was created.");
  }
});
