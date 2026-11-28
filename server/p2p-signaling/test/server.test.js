'use strict';
const test=require('node:test');const assert=require('node:assert/strict');
const {server,rooms,queue,tokens,normCode,pickRelay}=require('../server');
let base;
test.before(async()=>{await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));base=`http://127.0.0.1:${server.address().port}`;});
test.after(async()=>{await new Promise(resolve=>server.close(resolve));});
test.beforeEach(()=>{rooms.clear();queue.clear();tokens.clear();});
async function post(path,body){const r=await fetch(base+path,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)});return {status:r.status,body:await r.json()};}
async function get(path){const r=await fetch(base+path);return {status:r.status,body:await r.json()};}
test('extracts labelled pasted codes and rejects ambiguous ordinary text',()=>{assert.equal(normCode('TikTok invite - Código: ab3k entra ya'),'AB3K');assert.equal(normCode('texto normal sin código'),'');assert.equal(normCode('entra en SALA: M5Q2'),'M5Q2');});
test('quick matchmaking explicitly returns 405 and Allow for the wrong HTTP method',async()=>{const response=await get('/v1/matchmaking/quick');assert.equal(response.status,405);assert.equal(response.body.error,'method_not_allowed');assert.deepEqual(response.body.allow,['POST','OPTIONS']);});
test('private room-code endpoints are unavailable and never issue an invite code',async()=>{const a=await post('/v1/rooms',{build:'4.7',maxPlayers:2});assert.equal(a.status,410);assert.equal(a.body.error,'private_rooms_disabled');assert.equal(a.body.code,undefined);const b=await post('/v1/rooms/join',{code:'A7K2',build:'4.7'});assert.equal(b.status,410);assert.equal(b.body.error,'private_rooms_disabled');assert.equal(b.body.code,undefined);});
test('private room code endpoint remains disabled independent of supplied build or capacity',async()=>{for(const body of [{build:'4.4',maxPlayers:2},{build:'4.3',maxPlayers:4},{build:'4.7',maxPlayers:100}]){const response=await post('/v1/rooms',body);assert.equal(response.status,410);assert.equal(response.body.error,'private_rooms_disabled');}});
test('quick matchmaking groups 2, 3 and 4 players without cross-capacity matching',async t=>{for(const capacity of [2,3,4])await t.test(`capacity ${capacity}`,async()=>{const peers=[];for(let i=0;i<capacity;i++){const q=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',region:'auto',maxPlayers:capacity});assert.ok([200,202].includes(q.status));peers.push(q.body);}
  assert.equal(new Set(peers.map(p=>p.code)).size,1);assert.equal(peers.at(-1).status,'matched');for(const p of peers){const poll=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',region:'auto',maxPlayers:capacity,token:p.token});assert.equal(poll.body.status,'matched');assert.equal(poll.body.players,capacity);}});});
test('global matchmaking can pair different region preferences without mixing capacities',async()=>{
  const a=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',region:'BR',maxPlayers:2});
  const b=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',region:'US',maxPlayers:2});
  assert.equal(a.body.code,b.body.code);assert.equal(b.body.status,'matched');assert.equal(b.body.players,2);
  const c=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',region:'EU',maxPlayers:3});
  assert.notEqual(c.body.code,a.body.code);assert.equal(c.body.maxPlayers,3);
});
test('signal service refuses to pretend it is the gameplay transport',async()=>{const a=await post('/v1/matchmaking/quick',{build:'4.4',mode:'race',maxPlayers:2});const r=await post(`/v1/rooms/${a.body.code}/signal`,{token:a.body.token,kind:'input',payload:{buttons:1}});assert.equal(r.status,403);assert.equal(r.body.error,'gameplay_transport_not_enabled');});

test('relay catalog lists configured candidates and port for latency measurement',async()=>{
  const r=await get('/v1/relays');assert.equal(r.status,200);assert.ok(Array.isArray(r.body.relays));assert.ok(r.body.relays.length>=1);
  assert.equal(r.body.relayPort,27312);assert.ok(r.body.relays.every(x=>typeof x.host==='string'&&x.host.length>0));
});
test('relay selection honors measured lowest latency among configured hosts',()=>{
  const old=process.env.GB_RELAY_HOSTS;
  process.env.GB_RELAY_HOSTS='BR@relay-a.example,US@relay-b.example,EU@relay-c.example';
  try {
    const relay=pickRelay('auto',[{'relay-a.example':85,'relay-b.example':24,'relay-c.example':140}],{global:true});
    assert.equal(relay.host,'relay-b.example');assert.equal(relay.estimatedLatencyMs,24);
  } finally { if(old===undefined)delete process.env.GB_RELAY_HOSTS;else process.env.GB_RELAY_HOSTS=old; }
});
test('global queue can re-score the pinned relay with both peers observations',async()=>{
  const old=process.env.GB_RELAY_HOSTS;
  process.env.GB_RELAY_HOSTS='BR@relay-a.example,US@relay-b.example';
  try {
    const a=await post('/v1/matchmaking/quick',{build:'4.6',mode:'race',region:'BR',maxPlayers:2,relayLatencies:[{host:'relay-a.example',latencyMs:90,reachable:true},{host:'relay-b.example',latencyMs:20,reachable:true}]});
    const b=await post('/v1/matchmaking/quick',{build:'4.6',mode:'race',region:'US',maxPlayers:2,relayLatencies:[{host:'relay-a.example',latencyMs:100,reachable:true},{host:'relay-b.example',latencyMs:28,reachable:true}]});
    assert.equal(a.body.code,b.body.code);assert.equal(b.body.status,'matched');assert.equal(b.body.relayHost,'relay-b.example');
    const poll=await post('/v1/matchmaking/quick',{build:'4.6',mode:'race',region:'BR',maxPlayers:2,token:a.body.token});
    assert.equal(poll.body.relayHost,'relay-b.example');
  } finally { if(old===undefined)delete process.env.GB_RELAY_HOSTS;else process.env.GB_RELAY_HOSTS=old; }
});

test('quick matchmaking validates ROM identity and private invite endpoints stay disabled',async()=>{
  const romA='us.v80:'+'a'.repeat(64),romB='us.v80:'+'b'.repeat(64);
  const made=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:romA});
  assert.equal(made.status,202);assert.equal(made.body.romFingerprint,romA);
  assert.equal(made.body.dataPlane,'udp-direct-first');
  const wrong=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:romB,token:made.body.token});
  assert.equal(wrong.status,409);assert.equal(wrong.body.error,'matchmaking_criteria_mismatch');
  const missing=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,token:made.body.token});
  assert.equal(missing.status,409);assert.equal(missing.body.error,'matchmaking_criteria_mismatch');
  const good=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:romA,token:made.body.token});
  assert.equal(good.status,202);assert.equal(good.body.romFingerprint,romA);
});

test('quick matchmaking separates ROM hashes and rejects a token polled with changed criteria',async()=>{
  const romA='pal.v80:'+'c'.repeat(64),romB='pal.v80:'+'d'.repeat(64);
  const a=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:romA});
  const b=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:romB});
  assert.notEqual(a.body.code,b.body.code);
  const badPoll=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,token:a.body.token,romFingerprint:romB});
  assert.equal(badPoll.status,409);assert.equal(badPoll.body.error,'matchmaking_criteria_mismatch');
  const goodPoll=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,token:a.body.token,romFingerprint:romA});
  assert.equal(goodPoll.status,202);assert.equal(goodPoll.body.romFingerprint,romA);
});

test('signaling rejects malformed ROM fingerprints in quick matchmaking',async()=>{
  const bad=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:'us.v80:not-a-hash'});
  assert.equal(bad.status,400);assert.equal(bad.body.error,'invalid_rom_fingerprint');
});

test('global lobby listing exposes visible names but never tokens and filters capacity and ROM', async()=>{
  const romA='us.v80:'+'e'.repeat(64),romB='us.v80:'+'f'.repeat(64);
  const waiting=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'CN',maxPlayers:3,romFingerprint:romA,playerName:'  Ana   China  '});
  assert.equal(waiting.status,202);assert.equal(waiting.body.playerName,'Ana China');
  await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'EU',maxPlayers:2,romFingerprint:romA,playerName:'Other capacity'});
  await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'ASIA',maxPlayers:3,romFingerprint:romB,playerName:'Wrong ROM'});
  let list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=3&romFingerprint=${encodeURIComponent(romA)}&name=${encodeURIComponent('ana')}`);
  assert.equal(list.status,200);assert.equal(list.body.regionScope,'global');assert.equal(list.body.lobbies.length,1);
  const lobby=list.body.lobbies[0];assert.equal(lobby.code,waiting.body.code);assert.deepEqual(lobby.playerNames,['Ana China']);
  assert.equal(lobby.romCompatible,true);assert.equal(Object.hasOwn(lobby,'token'),false);assert.equal(Object.hasOwn(lobby.roomPlayers[0],'token'),false);
  list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=3&romFingerprint=${encodeURIComponent(romA)}&name=${encodeURIComponent('not-here')}`);
  assert.equal(list.body.lobbies.length,0);
  const joined=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'EU',maxPlayers:3,romFingerprint:romA,playerName:'Luis'});
  assert.equal(joined.body.code,waiting.body.code);assert.equal(joined.body.players,2);
  list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=3&romFingerprint=${encodeURIComponent(romA)}`);
  assert.equal(list.body.lobbies.length,1);assert.deepEqual(list.body.lobbies[0].playerNames,['Ana China','Luis']);
});

test('filled quick-match rooms disappear from the public lobby list',async()=>{
  const rom='us.v80:'+'9'.repeat(64);
  const a=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:rom,playerName:'A'});
  let list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=2&romFingerprint=${encodeURIComponent(rom)}`);
  assert.equal(list.body.lobbies.length,1);
  const b=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:rom,playerName:'B'});
  assert.equal(a.body.code,b.body.code);assert.equal(b.body.status,'matched');
  list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=2&romFingerprint=${encodeURIComponent(rom)}`);
  assert.equal(list.body.lobbies.length,0);
});

test('canceling one participant preserves a 3/4-player queue for the remaining players',async()=>{
  const rom='pal.v80:'+'8'.repeat(64);
  const a=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'BR',maxPlayers:4,romFingerprint:rom,playerName:'Host'});
  const b=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'CN',maxPlayers:4,romFingerprint:rom,playerName:'Bea'});
  const c=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'EU',maxPlayers:4,romFingerprint:rom,playerName:'Chen'});
  assert.equal(new Set([a.body.code,b.body.code,c.body.code]).size,1);
  const left=await post(`/v1/rooms/${a.body.code}/leave`,{token:a.body.token});
  assert.equal(left.status,200);assert.equal(left.body.sessionClosed,false);assert.equal(left.body.players,2);
  const list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=4&romFingerprint=${encodeURIComponent(rom)}`);
  assert.equal(list.body.lobbies.length,1);assert.deepEqual(list.body.lobbies[0].playerNames,['Bea','Chen']);
  const d=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',region:'CN',maxPlayers:4,romFingerprint:rom,playerName:'Dragon'});
  assert.equal(d.body.code,a.body.code);assert.equal(d.body.players,3);assert.equal(d.body.status,'searching');
});

test('active quick-match polling refreshes a stale lobby lease',async()=>{
  const rom='us.v80:'+'7'.repeat(64),key=`4.7:race:3:${rom}`;
  const a=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:3,romFingerprint:rom,playerName:'Active'});
  // V4.8 queue shape: key -> Map(room code -> lease timestamp).
  queue.get(key).set(a.body.code,Date.now()-61_000);
  const poll=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:3,romFingerprint:rom,token:a.body.token,playerName:'Active'});
  assert.equal(poll.status,202);assert.ok(Date.now()-queue.get(key).get(a.body.code)<5000);
  const list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=3&romFingerprint=${encodeURIComponent(rom)}`);
  assert.equal(list.body.lobbies.length,1);
});

test('V4.8: two rooms can wait under the same queue key without overwriting each other',async()=>{
  const rom='us.v80:'+'9'.repeat(64),key=`4.7:race:2:${rom}`;
  const a=await post('/v1/matchmaking/quick',{build:'4.7',mode:'race',maxPlayers:2,romFingerprint:rom,playerName:'HostA'});
  assert.equal(queue.get(key).size,1);
  // Simulate a second host whose room was created under the same key (the old
  // single-slot queue lost one of the two rooms in this situation).
  const {createRoom}=require('../server');
  const made=createRoom({build:'4.7',mode:'race',maxPlayers:2,queueKey:key,romFingerprint:rom,playerName:'HostB'});
  queue.get(key).set(made.room.code,Date.now());
  assert.equal(queue.get(key).size,2);
  const list=await get(`/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=2&romFingerprint=${encodeURIComponent(rom)}`);
  assert.equal(list.body.lobbies.length,2);
});
