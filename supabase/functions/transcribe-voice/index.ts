// @ts-nocheck - Supabase Edge Functions run on the Deno runtime.
// Supabase Edge Function: transcribe-voice
//
// Speech-to-text for voice messages (roadmap §6). The APK never carries a
// provider key: it asks this function to transcribe a message it can already
// read, and the function fetches the audio from Supabase Storage itself.
//
// Deploy with:
//   supabase functions deploy transcribe-voice
// and set the provider secrets (never commit the values):
//
//   supabase secrets set \
//     TRANSCRIBE_API_KEY=<provider key> \
//     TRANSCRIBE_API_URL=https://api.openai.com/v1/audio/transcriptions \
//     TRANSCRIBE_MODEL=whisper-1
//
// Security model
// --------------
//  1. The caller must present a valid Supabase session and an active session row.
//  2. The message is loaded with the caller's own JWT, so RLS decides whether
//     they may read it at all — the function never trusts a client-supplied URL.
//  3. Only `type = 'audio'` messages are accepted, and the stored `media_url`
//     must point at this project's Storage host, so the endpoint cannot be used
//     as an SSRF proxy.
//  4. Audio is size-capped before it is forwarded to the provider.
//  5. The provider name is disclosed so the UI can say the audio left the device.

const SUPABASE_URL = Deno.env.get('SUPABASE_URL') ?? '';
const SUPABASE_ANON_KEY = Deno.env.get('SUPABASE_ANON_KEY') ?? '';

const TRANSCRIBE_API_KEY = Deno.env.get('TRANSCRIBE_API_KEY') ?? '';
const TRANSCRIBE_API_URL =
  Deno.env.get('TRANSCRIBE_API_URL') ?? 'https://api.openai.com/v1/audio/transcriptions';
const TRANSCRIBE_MODEL = Deno.env.get('TRANSCRIBE_MODEL') ?? 'whisper-1';

/** Hard cap on the audio we will download and forward. */
const MAX_AUDIO_BYTES = 25 * 1024 * 1024;
/** ISO-639-1 languages the provider is allowed to be hinted with. */
const ALLOWED_LANGUAGES = new Set([
  'en', 'bn', 'zh', 'hi', 'ar', 'es', 'fr', 'de', 'pt', 'ru', 'ja', 'ko', 'id', 'tr', 'ur',
]);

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
    'Access-Control-Allow-Methods': 'POST, OPTIONS',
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

async function authenticate(authorization: string | null): Promise<string | null> {
  if (!authorization || !authorization.toLowerCase().startsWith('bearer ') ||
      !SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  const headers = { apikey: SUPABASE_ANON_KEY, Authorization: authorization };
  const response = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers,
    signal: AbortSignal.timeout(8000),
  });
  if (response.status === 401 || response.status === 403) return null;
  if (!response.ok) throw new Error('Authentication service unavailable');
  const user = await response.json() as { id?: string };
  if (typeof user.id !== 'string' || !user.id) return null;

  // A JWT alone survives logout; require the live session row.
  const session = await fetch(`${SUPABASE_URL}/rest/v1/rpc/gaga_session_active`, {
    method: 'POST',
    headers: { ...headers, 'Content-Type': 'application/json' },
    body: '{}',
    signal: AbortSignal.timeout(8000),
  });
  if (!session.ok || await session.json() !== true) return null;
  return user.id;
}

/** Loads the message through RLS so only a participant can transcribe it. */
async function loadAudioMessage(messageId: string, authorization: string) {
  const url = new URL(`${SUPABASE_URL}/rest/v1/messages`);
  url.searchParams.set('id', `eq.${messageId}`);
  url.searchParams.set('select', 'id,chat_id,type,media_url');
  url.searchParams.set('limit', '1');
  const response = await fetch(url, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: authorization },
    signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) throw new Error(`Message lookup failed (${response.status})`);
  const rows = await response.json();
  return Array.isArray(rows) && rows.length ? rows[0] : null;
}

/**
 * Only this project's Storage origin may be fetched. This is the SSRF guard:
 * a caller cannot point the function at an arbitrary host.
 */
function isProjectStorageUrl(raw: string): boolean {
  try {
    const target = new URL(raw);
    const project = new URL(SUPABASE_URL);
    if (target.origin !== project.origin) return false;
    return target.pathname.startsWith('/storage/v1/object/');
  } catch {
    return false;
  }
}

async function downloadAudio(rawUrl: string, authorization: string): Promise<Blob> {
  const response = await fetch(rawUrl, {
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: authorization },
    signal: AbortSignal.timeout(20_000),
  });
  if (!response.ok) throw new Error(`Audio download failed (${response.status})`);

  const declared = Number(response.headers.get('content-length') ?? '0');
  if (declared > MAX_AUDIO_BYTES) throw new Error('AUDIO_TOO_LARGE');

  const buffer = await response.arrayBuffer();
  if (buffer.byteLength > MAX_AUDIO_BYTES) throw new Error('AUDIO_TOO_LARGE');
  if (buffer.byteLength === 0) throw new Error('AUDIO_EMPTY');

  const type = response.headers.get('content-type') ?? 'audio/mp4';
  return new Blob([buffer], { type });
}

async function viaProvider(blob: Blob, language: string | null) {
  const form = new FormData();
  form.append('file', blob, 'voice-message.m4a');
  form.append('model', TRANSCRIBE_MODEL);
  form.append('response_format', 'json');
  if (language) form.append('language', language);

  const response = await fetch(TRANSCRIBE_API_URL, {
    method: 'POST',
    headers: { Authorization: `Bearer ${TRANSCRIBE_API_KEY}` },
    body: form,
    signal: AbortSignal.timeout(60_000),
  });
  if (!response.ok) throw new Error(`Transcription provider failed (${response.status})`);
  const data = await response.json();
  return String(data.text ?? data.transcript ?? '').trim();
}

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: corsHeaders(req) });
  if (req.method !== 'POST') return json(req, { error: 'method_not_allowed' }, 405);

  const authorization = req.headers.get('Authorization');
  let userId: string | null;
  try {
    userId = await authenticate(authorization);
  } catch {
    return json(req, { error: 'auth_unavailable' }, 503);
  }
  if (!userId) return json(req, { error: 'unauthorized' }, 401);

  let payload: Record<string, unknown>;
  try {
    payload = await req.json();
  } catch {
    return json(req, { error: 'invalid_json' }, 400);
  }

  const messageId = typeof payload.message_id === 'string' ? payload.message_id.trim() : '';
  const languageRaw = (typeof payload.language === 'string' ? payload.language : '').toLowerCase().trim();
  const language = languageRaw && ALLOWED_LANGUAGES.has(languageRaw) ? languageRaw : null;

  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(messageId)) {
    return json(req, { error: 'invalid_message_id' }, 400);
  }
  if (!TRANSCRIBE_API_KEY) {
    return json(req, { error: 'transcription_not_configured' }, 503);
  }

  let message;
  try {
    message = await loadAudioMessage(messageId, authorization);
  } catch {
    return json(req, { error: 'lookup_failed' }, 502);
  }
  if (!message) return json(req, { error: 'message_not_found' }, 404);
  if (message.type !== 'audio') return json(req, { error: 'not_audio' }, 400);
  if (!message.media_url) return json(req, { error: 'missing_media' }, 400);
  if (!isProjectStorageUrl(message.media_url)) {
    return json(req, { error: 'unsupported_media_source' }, 400);
  }

  let blob: Blob;
  try {
    blob = await downloadAudio(message.media_url, authorization);
  } catch (error) {
    if (String(error?.message) === 'AUDIO_TOO_LARGE') {
      return json(req, { error: 'audio_too_large', max_bytes: MAX_AUDIO_BYTES }, 413);
    }
    if (String(error?.message) === 'AUDIO_EMPTY') return json(req, { error: 'audio_empty' }, 422);
    console.error('transcribe-voice download failed', error);
    return json(req, { error: 'audio_unavailable' }, 502);
  }

  try {
    const transcript = await viaProvider(blob, language);
    if (!transcript) return json(req, { error: 'empty_transcript' }, 422);
    return json(req, {
      message_id: messageId,
      transcript,
      language,
      provider: new URL(TRANSCRIBE_API_URL).host,
      model: TRANSCRIBE_MODEL,
      disclosure: 'Audio was processed in the cloud by a third-party transcription service.',
    });
  } catch (error) {
    console.error('transcribe-voice failed', error);
    return json(req, { error: 'transcription_failed' }, 502);
  }
});
