'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {server,normCode}=require('../../server/p2p-signaling/server');
let base;
test.before(async()=>{await new Promise(r=>server.listen(0,'127.0.0.1',r));base=`http://127.0.0.1:${server.address().port}`;});
test.after(async()=>{await new Promise(r=>server.close(r));});
async function post(path,body,idempotencyKey=''){const headers={'content-type':'application/json'};if(idempotencyKey)headers['idempotency-key']=idempotencyKey;const r=await fetch(base+path,{method:'POST',headers,body:JSON.stringify(body)});return {status:r.status,body:await r.json()};}
test('room code normalization extracts four uppercase characters from pasted text',()=>{
  assert.equal(normCode('Hey join my room: A7K2 https://tiktok.com'), 'A7K2');
  assert.equal(normCode('Room code: a7k2'), 'A7K2');
  assert.equal(normCode('a7-k2'), 'A7K2');
  assert.equal(normCode('ordinary sentence without code'), '');
});
test('health endpoint reports service status',async()=>{const r=await fetch(base+'/health');assert.equal(r.status,200);assert.equal((await r.json()).ok,true);});
test('room code can be created, joined, and rejects a third player',async()=>{
  const created=await post('/v1/rooms',{build:'4.4',mode:'duo'});assert.equal(created.status,201);assert.equal(created.body.code.length,4);assert.match(created.body.code,/^[A-Z0-9]{4}$/);assert.match(created.body.code,/[0-9]/);
  const joined=await post('/v1/rooms/join',{code:`room code: ${created.body.code.toLowerCase()}`,build:'4.4'});assert.equal(joined.status,200);assert.equal(joined.body.role,'guest');
  const full=await post('/v1/rooms/join',{code:created.body.code,build:'4.4'});assert.equal(full.status,409);assert.equal(full.body.error,'room_full');
});
test('quick matchmaking pairs two clients and token polling sees matched state',async()=>{
  const first=await post('/v1/matchmaking/quick',{build:'test-build',mode:'duo',region:'sa'});assert.equal(first.status,202);assert.equal(first.body.status,'searching');
  const second=await post('/v1/matchmaking/quick',{build:'test-build',mode:'duo',region:'sa'});assert.equal(second.status,200);assert.equal(second.body.status,'matched');assert.equal(second.body.code,first.body.code);
  const poll=await post('/v1/matchmaking/quick',{build:'test-build',mode:'duo',region:'sa',token:first.body.token});assert.equal(poll.status,200);assert.equal(poll.body.status,'matched');
});
test('server explicitly forbids gameplay input and does not claim to transport it',async()=>{
  const room=await post('/v1/rooms',{build:'4.4'});
  for (const kind of ['input','input_batch','INPUT','INPUT_BATCH']) {
    const r=await post(`/v1/rooms/${room.body.code}/signal`,{token:room.body.token,kind,payload:{frame:1}});
    assert.equal(r.status,403,`expected HTTP 403 for ${kind}`);
    assert.equal(r.body.error,'gameplay_transport_not_enabled');
  }
  const unknown=await post(`/v1/rooms/${room.body.code}/signal`,{token:room.body.token,kind:'unknown',payload:{}});
  assert.equal(unknown.status,400);
  assert.equal(unknown.body.error,'unsupported_signal_kind');
});

test('idempotency key replays the original create-room response without duplicating a room',async()=>{
  const key='test-idempotency-room-40717';
  const a=await post('/v1/rooms',{build:'test-build',mode:'race',maxPlayers:2},key);
  const b=await post('/v1/rooms',{build:'test-build',mode:'race',maxPlayers:2},key);
  assert.equal(a.status,201);assert.equal(b.status,201);assert.equal(b.body.code,a.body.code);assert.equal(b.body.token,a.body.token);
});
