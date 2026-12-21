// @ts-nocheck - Supabase Edge Functions run on the Deno runtime.
// Supabase Edge Function: livekit-token

const SUPABASE_URL = Deno.env.get('SUPABASE_URL') ?? '';
const SUPABASE_ANON_KEY = Deno.env.get('SUPABASE_ANON_KEY') ?? '';
const LIVEKIT_URL = Deno.env.get('LIVEKIT_URL') ?? '';
const LIVEKIT_API_KEY = Deno.env.get('LIVEKIT_API_KEY') ?? '';
const LIVEKIT_API_SECRET = Deno.env.get('LIVEKIT_API_SECRET') ?? '';

const TOKEN_TTL_SECONDS = 3600;
const RINGING_STALE_SECONDS = 120;
const CONNECTED_STALE_SECONDS = 24 * 60 * 60;
const ROOM_PREFIX = 'call_';
const LIVE_STATUSES = new Set(['calling', 'ringing', 'connected', 'connecting', 'accepted', 'reconnecting']);

const allowedOrigins = new Set([
  'https://gagachat.app',
  'https://oumaga-chat-app.web.app',
  'https://oumaga-chat-app.firebaseapp.com',
  'https://oumagachat.web.app',
  'https://oumagachat.firebaseapp.com',
  'http://localhost:3000',
  'http://localhost:5173',
]);

function corsHeaders(req: Request): Record<string, string> {
  const origin = req.headers.get('Origin') ?? '';
  return {
    'Access-Control-Allow-Origin': allowedOrigins.has(origin) ? origin : 'null',
    'Access-Control-Allow-Headers': 'authorization, content-type, apikey',
    'Access-Control-Allow-Methods': 'GET, OPTIONS',
    'Cache-Control': 'private, no-store, no-cache, must-revalidate',
    'Vary': 'Origin',
  };
}

function json(req: Request, body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders(req), 'Content-Type': 'application/json; charset=utf-8' },
  });
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function base64UrlEncodeString(text: string): string {
  return base64UrlEncode(new TextEncoder().encode(text));
}

async function authenticate(req: Request): Promise<string | null> {
  const authorization = req.headers.get('Authorization') ?? '';
  if (!authorization.startsWith('Bearer ') || !SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  try {
    const headers = { Authorization: authorization, apikey: SUPABASE_ANON_KEY };
    const response = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
      headers,
      signal: AbortSignal.timeout(8000),
    });
    if (!response.ok) return null;
    const user = await response.json() as { id?: string };
    if (typeof user.id !== 'string' || !user.id) return null;

    const session = await fetch(`${SUPABASE_URL}/rest/v1/rpc/gaga_session_active`, {
      method: 'POST',
      headers: { ...headers, 'Content-Type': 'application/json' },
      body: '{}',
      signal: AbortSignal.timeout(8000),
    });
    if (!session.ok || await session.json() !== true) return null;
    return user.id;
  } catch {
    return null;
  }
}

interface CallRow {
  id?: string;
  status?: string;
  caller_id?: string;
  callee_id?: string;
  participant_ids?: string[];
  chat_id?: string;
  type?: string;
  created_at?: string;
  room_id?: string;
}

async function loadCall(req: Request, room: string): Promise<CallRow | null> {
  const rawId = room.startsWith('gaga_call_')
    ? room.slice(10)
    : room.startsWith(ROOM_PREFIX)
      ? room.slice(ROOM_PREFIX.length)
      : '';
  const compact = rawId.replaceAll('-', '');
  if (!/^[a-fA-F0-9]{32}$/.test(compact)) return null;
  const callId = compact.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
  const authorization = req.headers.get('Authorization') ?? '';
  try {
    const query = new URL(`${SUPABASE_URL}/rest/v1/call_history`);
    query.searchParams.set('id', `eq.${callId}`);
    query.searchParams.set('select', 'id,status,caller_id,callee_id,participant_ids,chat_id,type,created_at,room_id');
    query.searchParams.set('limit', '1');
    const response = await fetch(query, {
      headers: { Authorization: authorization, apikey: SUPABASE_ANON_KEY },
    });
    if (!response.ok) return null;
    const rows = await response.json() as CallRow[];
    return rows[0] ?? null;
  } catch {
    return null;
  }
}

function isParticipant(call: CallRow, userId: string): boolean {
  if (call.caller_id === userId || call.callee_id === userId) return true;
  return Array.isArray(call.participant_ids) && call.participant_ids.includes(userId);
}

function isCallLive(call: CallRow): boolean {
  if (!LIVE_STATUSES.has(call.status ?? '')) return false;
  if (call.created_at) {
    const created = Date.parse(call.created_at);
    if (!Number.isNaN(created)) {
      const ageSeconds = (Date.now() - created) / 1000;
      const limit = ['connected', 'reconnecting'].includes(call.status ?? '')
        ? CONNECTED_STALE_SECONDS
        : RINGING_STALE_SECONDS;
      if (ageSeconds > limit) return false;
    }
  }
  return true;
}

async function mintLiveKitToken(
  room: string,
  identity: string,
  displayName: string,
  ttlSeconds: number,
): Promise<{ token: string; expiresAt: number }> {
  const now = Math.floor(Date.now() / 1000);
  const expiresAt = now + ttlSeconds;
  const header = { alg: 'HS256', typ: 'JWT' };
  const payload = {
    exp: expiresAt,
    iss: LIVEKIT_API_KEY,
    nbf: now - 10,
    sub: identity,
    jti: identity,
    name: displayName,
    video: {
      room,
      roomJoin: true,
      canPublish: true,
      canSubscribe: true,
      canPublishData: true,
    },
  };
  const signingInput = `${base64UrlEncodeString(JSON.stringify(header))}.${base64UrlEncodeString(
    JSON.stringify(payload),
  )}`;
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(LIVEKIT_API_SECRET),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const signature = await crypto.subtle.sign(
    { name: 'HMAC', hash: 'SHA-256' },
    key,
    new TextEncoder().encode(signingInput),
  );
  return { token: `${signingInput}.${base64UrlEncode(new Uint8Array(signature))}`, expiresAt };
}

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: corsHeaders(req) });
  if (req.method !== 'GET') return json(req, { error: 'METHOD_NOT_ALLOWED' }, 405);

  const callerId = await authenticate(req);
  if (!callerId) return json(req, { error: 'UNAUTHORIZED', message: 'A valid Supabase session is required.' }, 401);

  const url = new URL(req.url);
  const room = (url.searchParams.get('room') ?? '').trim();
  const user = (url.searchParams.get('user') ?? '').trim();
  const name = (url.searchParams.get('name') ?? '').trim().slice(0, 80);

  if (!user || !room) return json(req, { error: 'MISSING_PARAMS' }, 400);
  if (room.length > 64 || !/^[A-Za-z0-9_-]+$/.test(room)) {
    return json(req, { error: 'INVALID_ROOM' }, 400);
  }

  const sanitizedCaller = callerId.replace(/[^A-Za-z0-9_-]/g, '').slice(0, 64);
  const compactCaller = callerId.replace(/[^A-Za-z0-9_]/g, '').slice(0, 64);
  if (user !== callerId && user !== sanitizedCaller && user !== compactCaller) {
    return json(req, { error: 'FORBIDDEN' }, 403);
  }

  const call = await loadCall(req, room);
  if (!call) return json(req, { error: 'CALL_NOT_FOUND' }, 404);
  if (!isParticipant(call, callerId)) return json(req, { error: 'CALL_ACCESS_DENIED' }, 403);
  if (!isCallLive(call)) return json(req, { error: 'CALL_NOT_ACTIVE' }, 409);

  const admission = await fetch(`${SUPABASE_URL}/rest/v1/rpc/gaga_validate_call`, {
    method: 'POST',
    headers: { Authorization: req.headers.get('Authorization') ?? '', apikey: SUPABASE_ANON_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ call_id: call.id, incoming: false }),
    signal: AbortSignal.timeout(8000),
  }).catch(() => null);
  if (!admission?.ok || await admission.json() !== true) {
    return json(req, { error: 'CALL_ACCESS_DENIED' }, 403);
  }

  const canonicalRoom = call.room_id || `call_${call.id}`;
  if (!/^[A-Za-z0-9_-]{1,64}$/.test(canonicalRoom)) {
    return json(req, { error: 'INVALID_ROOM' }, 400);
  }
  if (!LIVEKIT_URL || !LIVEKIT_API_KEY || !LIVEKIT_API_SECRET) {
    return json(req, { error: 'LIVEKIT_NOT_CONFIGURED' }, 500);
  }

  try {
    // LiveKit identity is always the canonical authenticated Supabase UUID,
    // never a legacy compact/sanitized query parameter.
    const identity = callerId;
    const { token, expiresAt } = await mintLiveKitToken(canonicalRoom, identity, name, TOKEN_TTL_SECONDS);
    return json(req, {
      token,
      url: LIVEKIT_URL,
      room: canonicalRoom,
      identity,
      expires_at: expiresAt,
    });
  } catch {
    return json(req, { error: 'TOKEN_MINT_FAILED' }, 500);
  }
});
