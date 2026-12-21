// @ts-nocheck - Supabase Edge Functions run on the Deno runtime.

export type FirebaseEnv = {
  projectId: string;
  clientEmail: string;
  privateKey: string;
};

const OAUTH_URL = 'https://oauth2.googleapis.com/token';
const SCOPES = [
  'https://www.googleapis.com/auth/cloud-platform',
  'https://www.googleapis.com/auth/identitytoolkit',
  'https://www.googleapis.com/auth/firebase.database',
  'https://www.googleapis.com/auth/datastore',
].join(' ');

export function firebaseEnv(): FirebaseEnv {
  return {
    projectId: Deno.env.get('FIREBASE_PROJECT_ID') ?? 'oumaga-chat-app',
    clientEmail: Deno.env.get('FIREBASE_CLIENT_EMAIL') ?? '',
    privateKey: (Deno.env.get('FIREBASE_PRIVATE_KEY') ?? '').replace(/\\n/g, '\n'),
  };
}

export function firebaseConfigured(env: FirebaseEnv): boolean {
  return Boolean(env.projectId && env.clientEmail && env.privateKey);
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const base64 = pem
    .replace(/-----BEGIN PRIVATE KEY-----/, '')
    .replace(/-----END PRIVATE KEY-----/, '')
    .replace(/\s+/g, '');
  const binary = atob(base64);
  const buffer = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) buffer[i] = binary.charCodeAt(i);
  return buffer.buffer;
}

let cached: { token: string; expires: number } | null = null;

export async function accessToken(env: FirebaseEnv): Promise<string> {
  if (cached && cached.expires > Date.now()) return cached.token;
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(new TextEncoder().encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = base64UrlEncode(new TextEncoder().encode(JSON.stringify({
    iss: env.clientEmail,
    scope: SCOPES,
    aud: OAUTH_URL,
    iat: now,
    exp: now + 3600,
  })));
  const signingInput = `${header}.${claims}`;
  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToArrayBuffer(env.privateKey),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign({ name: 'RSASSA-PKCS1-v1_5' }, key, new TextEncoder().encode(signingInput)),
  );
  const response = await fetch(OAUTH_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: `${signingInput}.${base64UrlEncode(signature)}`,
    }),
    signal: AbortSignal.timeout(10_000),
  });
  if (!response.ok) throw new Error('FIREBASE_AUTH_FAILED');
  const body = await response.json();
  if (!body.access_token) throw new Error('FIREBASE_AUTH_FAILED');
  cached = {
    token: body.access_token,
    expires: Date.now() + Math.max(0, Number(body.expires_in ?? 3600) - 120) * 1000,
  };
  return cached.token;
}

export async function deleteFirebaseUser(uid: string, env: FirebaseEnv): Promise<void> {
  const token = await accessToken(env);
  const response = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(env.projectId)}/accounts:delete`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ localId: uid }),
      signal: AbortSignal.timeout(10_000),
    },
  );
  if (response.ok) return;
  const text = await response.text().catch(() => '');
  if (response.status === 404 || text.includes('USER_NOT_FOUND')) return;
  throw new Error(`FIREBASE_AUTH_DELETE_FAILED:${response.status}`);
}

export async function deletePresence(uid: string, env: FirebaseEnv): Promise<void> {
  const token = await accessToken(env);
  const response = await fetch(
    `https://${env.projectId}-default-rtdb.firebaseio.com/presence/${encodeURIComponent(uid)}.json`,
    { method: 'DELETE', headers: { Authorization: `Bearer ${token}` }, signal: AbortSignal.timeout(10_000) },
  );
  if (response.ok || response.status === 404) return;
  throw new Error(`FIREBASE_PRESENCE_DELETE_FAILED:${response.status}`);
}

export async function deleteTypingIndicators(uid: string, env: FirebaseEnv): Promise<void> {
  const token = await accessToken(env);
  const base = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(env.projectId)}/databases/(default)/documents`;
  const query = await fetch(`${base}:runQuery`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: 'typing', allDescendants: true }],
        limit: 1000,
      },
    }),
    signal: AbortSignal.timeout(10_000),
  });
  if (!query.ok) throw new Error(`FIREBASE_TYPING_QUERY_FAILED:${query.status}`);
  const rows = await query.json();
  const suffix = `/typing/${uid}`;
  for (const row of Array.isArray(rows) ? rows : []) {
    const name: string | undefined = row?.document?.name;
    if (!name || !name.endsWith(suffix)) continue;
    const removed = await fetch(`https://firestore.googleapis.com/v1/${name}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}` },
      signal: AbortSignal.timeout(10_000),
    });
    if (!removed.ok && removed.status !== 404) {
      throw new Error(`FIREBASE_TYPING_DELETE_FAILED:${removed.status}`);
    }
  }
}

export async function cleanupFirebase(
  uid: string,
  env: FirebaseEnv,
): Promise<{ ok: boolean; errors: string[] }> {
  if (!firebaseConfigured(env)) return { ok: false, errors: ['FIREBASE_NOT_CONFIGURED'] };
  const errors: string[] = [];
  for (const [label, step] of [
    ['auth', () => deleteFirebaseUser(uid, env)],
    ['presence', () => deletePresence(uid, env)],
    ['typing', () => deleteTypingIndicators(uid, env)],
  ] as const) {
    try {
      await step();
    } catch (error) {
      errors.push(`${label}:${error instanceof Error ? error.message : 'unknown'}`);
    }
  }
  return { ok: errors.length === 0, errors };
}
