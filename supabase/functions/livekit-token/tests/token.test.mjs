import test from 'node:test';
import assert from 'node:assert/strict';
let handler;
const config = {SUPABASE_URL:'https://example.supabase.co', SUPABASE_ANON_KEY:'test-public-key', LIVEKIT_URL:'wss://example.livekit.cloud', LIVEKIT_API_KEY:'test-key', LIVEKIT_API_SECRET:'test-only-secret'};
globalThis.Deno = { env: {get: key => config[key]}, serve: fn => {handler=fn;} };
await import('../index.ts');
const user='11111111-1111-4111-8111-111111111111';
const callId='22222222-2222-4222-8222-222222222222';
const now=Date.now();
const call={id:callId, caller_id:user, callee_id:'other', status:'ringing', created_at:new Date(now).toISOString()};
async function request(row=call, identity=user, authenticated=true, admitted=true, room=`call_${callId}`, sessionActive=true, sessionStatus=200) {
 const requests=[];
 globalThis.fetch=async url => {
  requests.push(String(url));
  if(String(url).includes('/auth/v1/user')) return Response.json({id:user});
  if(String(url).includes('/rpc/gaga_session_active')) return Response.json(sessionActive,{status:sessionStatus});
  if(String(url).includes('/rpc/gaga_validate_call')) return Response.json(admitted);
  if(String(url).includes('/rest/v1/call_history')) return Response.json(row ? [row] : []);
  throw new Error('Unexpected request: '+url);
 };
 const response=await handler(new Request(`https://example/functions/v1/livekit-token?room=${room}&user=${identity}`, {headers:authenticated ? {Authorization:'Bearer test'} : {}}));
 return {response, body:await response.json(), requests};
}
test('rejects unauthenticated requests',async()=>assert.equal((await request(call,user,false)).response.status,401));
test('rejects identity impersonation',async()=>assert.equal((await request(call,'stranger')).response.status,403));
test('rejects unknown call',async()=>assert.equal((await request(null)).response.status,404));
test('rejects nonparticipants',async()=>assert.equal((await request({...call,caller_id:'stranger'})).response.status,403));
test('rejects completed calls',async()=>assert.equal((await request({...call,status:'ended'})).response.status,409));
test('rejects stale unanswered call',async()=>assert.equal((await request({...call,created_at:new Date(now-180000).toISOString()})).response.status,409));
test('permits long connected call and issues room-scoped token',async()=>{
 const {response,body,requests}=await request({...call,status:'connected',created_at:new Date(now-180000).toISOString()});
 assert.equal(response.status,200);
 const payload=JSON.parse(Buffer.from(body.token.split('.')[1],'base64url'));
 assert.equal(payload.sub,user); assert.equal(payload.video.room,'call_'+callId); assert.equal(payload.video.roomJoin,true);
 assert.equal(requests.length,4);
 const crypto=await import('node:crypto');
 assert.equal(body.token.split('.')[2],crypto.createHmac('sha256',config.LIVEKIT_API_SECRET).update(body.token.split('.').slice(0,2).join('.')).digest('base64url'));
});
test('rejects abandoned connected calls after 24 hours',async()=>assert.equal((await request({...call,status:'connected',created_at:new Date(now-25*3600000).toISOString()})).response.status,409));
test('permits compact Android identity and returns the canonical UUID',async()=>{
 const compact=user.replaceAll('-','');
 const {response,body}=await request(call,compact);
 assert.equal(response.status,200);
 assert.equal(body.identity,user);
 const payload=JSON.parse(Buffer.from(body.token.split('.')[1],'base64url'));
 assert.equal(payload.sub,user);
});

test('rejects caller restrictions or blocking on token refresh', async()=>assert.equal((await request(call,user,true,false)).response.status,403));
test('legacy and service room aliases receive the same canonical room',async()=>{
 const canonical='gaga_call_'+callId.replaceAll('-','');
 for (const alias of ['call_'+callId,canonical]) {
  const {response,body}=await request({...call,room_id:canonical},user,true,true,alias);
  assert.equal(response.status,200);
  assert.equal(body.room,canonical);
  assert.equal(JSON.parse(Buffer.from(body.token.split('.')[1],'base64url')).video.room,canonical);
 }
});

test('rejects a revoked Supabase session before minting a LiveKit token',async()=>{
 const {response,requests}=await request(call,user,true,true,`call_${callId}`,false);
 assert.equal(response.status,401);
 assert.equal(requests.length,2);
});
test('fails closed when the session validation RPC is unavailable',async()=>{
 for (const status of [401,403,500]) {
  const {response}=await request(call,user,true,true,`call_${callId}`,true,status);
  assert.equal(response.status,401);
 }
});
test('requires the session RPC to return literal boolean true',async()=>{
 for (const active of ['true',1,{},null]) {
  const {response}=await request(call,user,true,true,`call_${callId}`,active);
  assert.equal(response.status,401);
 }
});
