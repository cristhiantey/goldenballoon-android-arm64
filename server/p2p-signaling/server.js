'use strict';
const http = require('node:http');
const crypto = require('node:crypto');

const PORT = Number(process.env.PORT || 8080);
const ROOM_TTL_MS = Math.max(60_000, Number(process.env.ROOM_TTL_MS || 30 * 60_000));
const MAX_BODY = 64 * 1024;
const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; // excludes I/O/0/1
/* Relay list verified 2026-11-30 by speaking the game's own AemuPostoffice
 * protocol to every historical entry (LOGIN + group CONNECT -> BSSID reply).
 * 11 of the 17 were zombies: they accept the TCP connection but never answer
 * the protocol, which left matched players stuck forever on the native
 * "ESPERANDO CONFIRMACION DEL RELAY" screen. Only relays that answered
 * BSSID stay on this list. Re-verify before adding new entries. */
const DEFAULT_RELAYS = [
  {name:'ARENA US',host:'relay-usa.arenaanywhere.site',region:'US'},
  {name:'MGN US',host:'psp.mgn.pub',region:'US'},
  {name:'GAMES NEXUS IT',host:'adhoc.gamesnexus.ovh',region:'EU'},
  {name:'AEMU TEST DE',host:'185.183.157.234',region:'EU'},
  {name:'NEKO PSP JP',host:'cat.wjg.jp',region:'JP'},
  {name:'ALPHA ADHOC IN',host:'140.245.237.12',region:'IN'}
];
function configuredRelays() {
  const raw=String(process.env.GB_RELAY_HOSTS||'').trim();
  if(!raw)return DEFAULT_RELAYS;
  const parsed=raw.split(',').map((item,i)=>{
    const parts=item.trim().split('@');
    const host=parts.pop().trim(); const region=(parts.pop()||'AUTO').trim().toUpperCase();
    return host && /^[A-Za-z0-9.-]+$/.test(host) ? {name:`CUSTOM ${i+1}`,host,region}:null;
  }).filter(Boolean);
  return parsed.length?parsed:DEFAULT_RELAYS;
}
const rooms = new Map();
const tokens = new Map();
const queue = new Map(); // V4.8: queue key -> Map(room code -> lease timestamp). Several rooms may wait under one key.
const QUEUE_LEASE_MS = 90_000;
function queueTouch(key,code){let m=queue.get(key);if(!m){m=new Map();queue.set(key,m);}m.set(code,Date.now());}
function queueRemove(key,code){const m=queue.get(key);if(!m)return;m.delete(code);if(m.size===0)queue.delete(key);}
function queueLease(key,code){const m=queue.get(key);return m?m.get(code):undefined;}
function queueWaiting(key){const m=queue.get(key);if(!m)return[];return [...m.entries()].map(([code,at])=>({code,at})).sort((a,b)=>a.at-b.at);}
const limits = new Map();
const idempotentResponses = new Map();
const IDEMPOTENCY_TTL_MS = 5 * 60_000;
const MAX_IDEMPOTENCY_ENTRIES = 512;
let eventSeq = 1;
let relayCursor = 0;
function json(res,status,data) {
  const body=Buffer.from(JSON.stringify(data));
  // Successful POST responses are cached by route and client-generated key.
  // The client reuses a key only across retries of the same logical request.
  const idem=res._gbIdempotency;
  if(idem && status>=200 && status<300) {
    const now=Date.now();
    for(const [key,entry] of idempotentResponses) if(entry.expiresAt<=now) idempotentResponses.delete(key);
    idempotentResponses.set(idem.cacheKey,{status,data,expiresAt:now+IDEMPOTENCY_TTL_MS});
    while(idempotentResponses.size>MAX_IDEMPOTENCY_ENTRIES) idempotentResponses.delete(idempotentResponses.keys().next().value);
  }
  res.writeHead(status,{'content-type':'application/json; charset=utf-8','content-length':body.length,'cache-control':'no-store','x-content-type-options':'nosniff'});res.end(body);
}
function readBody(req) {
  return new Promise((resolve,reject)=>{
    let size=0;const chunks=[];
    req.on('data',c=>{size+=c.length;if(size>MAX_BODY){reject(Object.assign(new Error('body too large'),{status:413}));req.destroy();}else chunks.push(c);});
    req.on('end',()=>{try{resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')||'{}'));}catch{reject(Object.assign(new Error('invalid JSON'),{status:400}));}});
    req.on('error',reject);
  });
}
function normCode(v) {
  const raw=String(v||'').toUpperCase();
  const labelled=raw.match(/(?:ROOM\s*CODE|JOIN\s*CODE|C[ÓO]DIGO|SALA)\s*[:#=-]?\s*([A-Z0-9]{4})(?![A-Z0-9])/i);
  if(labelled)return labelled[1];
  const tokensFound=raw.matchAll(/(?:^|[^A-Z0-9])([A-Z0-9]{4})(?![A-Z0-9])/g);
  for(const m of tokensFound)if(/[0-9]/.test(m[1]))return m[1];
  const compact=raw.replace(/[^A-Z0-9]/g,'');return /^[A-Z0-9]{4}$/.test(compact)?compact:'';
}
function normalizeRomFingerprint(value) {
  const fingerprint=String(value||'').trim().toLowerCase();
  if(!fingerprint)return '';
  if(!/^(?:us\.v80|pal\.v80):[a-f0-9]{64}$/.test(fingerprint))
    throw Object.assign(new Error('invalid_rom_fingerprint'),{status:400});
  return fingerprint;
}
function normalizePlayerName(value) {
  const name=String(value||'').replace(/[\u0000-\u001f\u007f]/g,' ').replace(/\s+/g,' ').trim().slice(0,24);
  return name || 'Jugador';
}
function normalizeRegion(value) {
  const region=String(value||'AUTO').trim().toUpperCase().slice(0,12);
  return ['AUTO','BR','SA','US','EU','ASIA','CN','IN','JP','KR','MENA','AF','OC'].includes(region)?region:'AUTO';
}
function safeCapacity(v) {
  const n=Number(v==null?2:v);
  if(!Number.isInteger(n)||n<2||n>4)throw Object.assign(new Error('player_count_must_be_2_to_4'),{status:400});
  return n;
}
function normalizeRelayLatencies(value) {
  const allowed=new Set(configuredRelays().map(x=>String(x.host).toLowerCase()));
  const out=Object.create(null);
  const records=Array.isArray(value) ? value :
    (value && typeof value==='object' ? Object.entries(value).map(([host,latencyMs])=>({host,latencyMs,reachable:true})) : []);
  for(const r of records){
    if(!r||typeof r!=='object')continue;
    const host=String(r.host||'').trim().toLowerCase();
    const ms=Number(r.latencyMs);
    if(!allowed.has(host)||r.reachable===false||!Number.isFinite(ms)||ms<0||ms>5000)continue;
    out[host]=Math.round(ms);
  }
  return out;
}
function pickRelay(region='auto', latencyRecords=[], options={}) {
  const relays=configuredRelays();
  const r=String(region||'auto').toUpperCase();
  const aliases={BR:['BR','SA'],BRAZIL:['BR','SA'],US:['US','NA'],NA:['US','NA'],EU:['EU'],EUROPE:['EU'],ASIA:['ASIA','JP','IN','CN','KR'],SA:['SA','BR'],MENA:['MENA'],JP:['JP','ASIA'],IN:['IN','ASIA'],CN:['CN','ASIA'],KR:['KR','ASIA'],OC:['OC','ASIA']};
  const wanted=aliases[r]||[];
  const local=relays.filter(x=>wanted.includes(x.region));
  let pool=options.global ? relays : (local.length?local:relays);
  const maps=(Array.isArray(latencyRecords)?latencyRecords:[latencyRecords])
    .map(normalizeRelayLatencies).filter(m=>Object.keys(m).length>0);
  let pick, estimatedLatencyMs=null;
  if(maps.length){
    /* Missing observations get a conservative penalty; only configured hosts
     * can win. Global matchmaking scores every region, not just the host's. */
    const penalty=1800;
    const scored=pool.map(relay=>{
      let total=0;
      for(const m of maps)total+=Number.isFinite(m[relay.host.toLowerCase()])?m[relay.host.toLowerCase()]:penalty;
      return {relay,score:total/maps.length};
    }).sort((a,b)=>a.score-b.score);
    const tied=scored.filter(x=>Math.abs(x.score-scored[0].score)<0.01);
    const chosen=tied[relayCursor++%tied.length]||scored[0];
    pick=chosen.relay; estimatedLatencyMs=Math.round(chosen.score);
  }else{
    pick=pool[relayCursor++%pool.length];
  }
  return {...pick,port:Number(process.env.GB_RELAY_PORT||27312),availability:'third_party_unverified',estimatedLatencyMs};
}
function newCode() {
  for(let tries=0;tries<500;tries++){
    let c='';for(let i=0;i<4;i++)c+=CODE_ALPHABET[crypto.randomInt(CODE_ALPHABET.length)];
    if(/[0-9]/.test(c)&&!rooms.has(c))return c;
  }
  throw Object.assign(new Error('room_capacity_reached'),{status:503});
}
function token(){return crypto.randomBytes(24).toString('base64url');}
function cleanup() {
  const now=Date.now();
  for(const [code,r] of rooms)if(now-r.touched>ROOM_TTL_MS||r.closed){rooms.delete(code);for(const p of r.players)tokens.delete(p.token);}
  for(const [ip,l] of limits)if(now-l.start>60_000)limits.delete(ip);
  for(const [k,m] of queue){for(const [code,at] of m){const r=rooms.get(code);if(now-at>QUEUE_LEASE_MS||!r||r.players.length>=r.maxPlayers)queueRemove(k,code);}}
}
setInterval(cleanup,30_000).unref();
function rateLimit(req) {
  const ip=(req.headers['x-forwarded-for']||req.socket.remoteAddress||'unknown').toString().split(',')[0].trim();
  const now=Date.now();let l=limits.get(ip);if(!l||now-l.start>60_000){l={start:now,n:0};limits.set(ip,l);}l.n++;
  if(l.n>120)throw Object.assign(new Error('rate_limit_exceeded'),{status:429});
}
function cleanPlayerId(value){const id=String(value||'').trim();return /^[A-Za-z0-9-]{8,64}$/.test(id)?id:'';}
function createRoom({queueKey='',build='4.9',mode='duo',region='auto',maxPlayers=2,relayLatencies=[],romFingerprint='',playerName='Jugador',playerId=''}={}) {
  const capacity=safeCapacity(maxPlayers);
  const hostLatencies=normalizeRelayLatencies(relayLatencies);
  const fingerprint=normalizeRomFingerprint(romFingerprint);
  const safeRegion=normalizeRegion(region);
  const relay=pickRelay(safeRegion,[hostLatencies],{global:Boolean(queueKey)}),code=newCode(),hostToken=token();
  const hostPlayer={token:hostToken,role:'host',id:cleanPlayerId(playerId)||('p-'+hostToken.slice(0,12)),name:normalizePlayerName(playerName),region:safeRegion,joined:Date.now(),relayLatencies:hostLatencies,romFingerprint:fingerprint};
  const room={code,queueKey,build:String(build).slice(0,40),mode:String(mode).slice(0,24),region:safeRegion,maxPlayers:capacity,relay,romFingerprint:fingerprint,
    created:Date.now(),touched:Date.now(),closed:false,players:[hostPlayer],events:[],nextSeq:eventSeq++};
  rooms.set(code,room);tokens.set(hostToken,{room,player:hostPlayer});return {room,player:hostPlayer};
}
function roomData(room,player,status) {
  return {ok:true,status:status|| (room.players.length>=room.maxPlayers?'matched':'waiting'),code:room.code,token:player.token,playerId:player.id,role:player.role,playerName:player.name||'Jugador',
    players:room.players.length,maxPlayers:room.maxPlayers,build:room.build,mode:room.mode,region:room.region,
    roomPlayers:room.players.map(p=>({name:p.name||'Jugador',role:p.role,id:p.id,region:p.region||room.region,joined:p.joined})),relayHost:room.relay.host,
    relayName:room.relay.name,relayPort:room.relay.port,relayAvailability:room.relay.availability,relayLatencyMs:room.relay.estimatedLatencyMs,
    romFingerprint:room.romFingerprint||'',dataPlane:'udp-direct-first',controlPlane:'aemu-lobby-and-peer-discovery',relayPolicy:'bootstrap-control-and-fallback',
    expiresInMs:Math.max(0,ROOM_TTL_MS-(Date.now()-room.touched)),pollAfterMs:1200,serverVersion:'4.9.0'};
}
function addEvent(room,from,kind,payload) {
  room.events.push({id:eventSeq++,from,kind,payload,at:Date.now()});if(room.events.length>200)room.events.splice(0,room.events.length-200);room.touched=Date.now();
}
function auth(req,body) {
  const t=String(req.headers.authorization||'').replace(/^Bearer\s+/i,'')||String(body.token||'');const entry=tokens.get(t);
  if(!entry)throw Object.assign(new Error('invalid_or_expired_room_token'),{status:401});entry.room.touched=Date.now();return {...entry,token:t};
}
function joinRoom(room,build,relayLatencies=[],romFingerprint='',playerName='Jugador',region='AUTO',playerId='') {
  if(!room||room.closed||Date.now()-room.touched>ROOM_TTL_MS)throw Object.assign(new Error('room_not_found'),{status:404});
  if(room.players.length>=room.maxPlayers)throw Object.assign(new Error('room_full'),{status:409});
  if(String(build||room.build)!==room.build)throw Object.assign(new Error('version_mismatch'),{status:409});
  const fingerprint=normalizeRomFingerprint(romFingerprint);
  if((room.romFingerprint||fingerprint) && room.romFingerprint!==fingerprint)
    throw Object.assign(new Error('rom_mismatch'),{status:409});
  const p={token:token(),role:'guest',id:cleanPlayerId(playerId)||('p-'+Math.random().toString(36).slice(2,14)),name:normalizePlayerName(playerName),region:normalizeRegion(region),joined:Date.now(),relayLatencies:normalizeRelayLatencies(relayLatencies),romFingerprint:fingerprint};
  room.players.push(p);room.touched=Date.now();tokens.set(p.token,{room,player:p});
  /* Quick match uses a global queue. After a peer joins, score the configured
   * relay pool using both clients' observations so they converge on one host. */
  if(room.queueKey){room.relay=pickRelay('auto',room.players.map(x=>x.relayLatencies),{global:true});}
  addEvent(room,'server','peer_joined',{role:'guest',players:room.players.length,maxPlayers:room.maxPlayers});return p;
}
async function handler(req,res) {
  try {
    rateLimit(req);const url=new URL(req.url,'http://localhost');
    if(req.method==='POST') {
      const supplied=String(req.headers['idempotency-key']||'').trim();
      if(supplied && /^[A-Za-z0-9_-]{16,128}$/.test(supplied)) {
        const cacheKey=req.method+':'+url.pathname+':'+supplied;
        const cached=idempotentResponses.get(cacheKey);
        if(cached && cached.expiresAt>Date.now()) return json(res,cached.status,cached.data);
        if(cached) idempotentResponses.delete(cacheKey);
        res._gbIdempotency={cacheKey};
      }
    }
    if(req.method==='GET'&&url.pathname==='/health')return json(res,200,{ok:true,service:'goldenballoon-p2p-signaling',version:'4.9.0',rooms:rooms.size,uptime:Math.floor(process.uptime()),transport:'udp-direct-first; aemu-lobby-control-and-fallback'});
    if(req.method==='GET'&&url.pathname==='/v1/matchmaking/lobbies'){
      let capacity;let romFingerprint;
      try{capacity=safeCapacity(url.searchParams.get('maxPlayers')||2);romFingerprint=normalizeRomFingerprint(url.searchParams.get('romFingerprint')||'');}
      catch(e){return json(res,e.status||400,{ok:false,error:e.message});}
      const build=String(url.searchParams.get('build')||'4.7').slice(0,40);
      const mode=String(url.searchParams.get('mode')||'race').slice(0,24);
      const nameQuery=String(url.searchParams.get('name')||'').trim().slice(0,40).toLocaleLowerCase('en-US');
      const now=Date.now();
      const lobbies=[];
      for(const room of rooms.values()){
        if(room.closed||!room.queueKey||room.build!==build||room.mode!==mode||room.maxPlayers!==capacity||room.players.length>=room.maxPlayers||now-room.touched>ROOM_TTL_MS)continue;
        const queuedAt=queueLease(room.queueKey,room.code);if(queuedAt===undefined||now-queuedAt>QUEUE_LEASE_MS)continue;
        if(romFingerprint&&room.romFingerprint!==romFingerprint)continue;
        const playerNames=room.players.map(p=>p.name||'Jugador');
        if(nameQuery&&!playerNames.some(name=>name.toLocaleLowerCase('en-US').includes(nameQuery)))continue;
        lobbies.push({code:room.code,build:room.build,mode:room.mode,region:room.region,players:room.players.length,maxPlayers:room.maxPlayers,
          playerNames,roomPlayers:room.players.map(p=>({name:p.name||'Jugador',role:p.role,region:p.region||room.region})),
          romCompatible:Boolean(romFingerprint&&room.romFingerprint===romFingerprint),createdAt:room.created,expiresInMs:Math.max(0,ROOM_TTL_MS-(now-room.touched)),dataPlane:'udp-direct-first'});
      }
      lobbies.sort((a,b)=>b.createdAt-a.createdAt);
      return json(res,200,{ok:true,build,mode,maxPlayers:capacity,regionScope:'global',nameQuery,matchingRules:['same build','same mode','same player count','same ROM fingerprint'],lobbies:lobbies.slice(0,50)});
    }
    if(req.method==='GET'&&url.pathname==='/v1/relays'){
      const relayPort=Number(process.env.GB_RELAY_PORT||27312);
      const packetRelayPort=Number(process.env.GB_PACKET_RELAY_PORT||27313);
      return json(res,200,{ok:true,relayPort,controlPort:relayPort,packetRelayPort,protocol:'AemuPostoffice',transport:'TCP control 27312; packet relay 27313',availability:'third_party_unverified',note:'Public relay servers are community-operated; the application does not control their uptime.',relays:configuredRelays().map(({name,host,region})=>({name,host,region,port:relayPort,availability:'third_party_unverified'}))});
    }
    if(req.method==='POST'&&(url.pathname==='/v1/rooms'||url.pathname==='/v1/rooms/join')){
      return json(res,410,{ok:false,error:'private_rooms_disabled',message:'Private room codes are disabled until end-to-end signaling and native transport are verified. Use quick matchmaking or LAN.'});
    }
    if(req.method==='POST'&&url.pathname==='/v1/matchmaking/quick'){
      const b=await readBody(req);let capacity;try{capacity=safeCapacity(b.maxPlayers||b.playerCount||2);}catch(e){return json(res,400,{ok:false,error:e.message});}
      const build=String(b.build||'4.4').slice(0,40),mode=String(b.mode||'duo').slice(0,24),region=String(b.region||'auto').slice(0,24),romFingerprint=normalizeRomFingerprint(b.romFingerprint||'');
      const key=`${build}:${mode}:${capacity}:${romFingerprint||'rom-unknown'}`; // Exact build, capacity and ROM; region only scores the fallback relay.
      if(b.token){
        let a;try{a=auth(req,b);}catch(e){return json(res,401,{ok:false,error:e.message});}
        if(a.room.maxPlayers!==capacity)return json(res,409,{ok:false,error:'player_count_mismatch'});
        if(a.room.build!==build||a.room.mode!==mode||a.room.queueKey!==key)return json(res,409,{ok:false,error:'matchmaking_criteria_mismatch'});
        if((a.room.romFingerprint||romFingerprint)&&a.room.romFingerprint!==romFingerprint)return json(res,409,{ok:false,error:'rom_mismatch'});
        if(a.room.queueKey&&a.room.players.length<a.room.maxPlayers)queueTouch(key,a.room.code);
        if(Array.isArray(b.relayLatencies)){
          a.player.relayLatencies=normalizeRelayLatencies(b.relayLatencies);
          if(a.room.queueKey)a.room.relay=pickRelay('auto',a.room.players.map(x=>x.relayLatencies),{global:true});
        }
        const matched=a.room.players.length>=a.room.maxPlayers;return json(res,matched?200:202,roomData(a.room,a.player,matched?'matched':'searching'));
      }
      // V4.8: scan every waiting room under this key, oldest first. V4.7 kept a
      // single slot per key, so two simultaneous hosts overwrote each other and
      // one room was orphaned while its host timed out next to a waiting rival.
      let room=null;
      for(const entry of queueWaiting(key)){
        const candidate=rooms.get(entry.code);
        if(Date.now()-entry.at>QUEUE_LEASE_MS||!candidate||candidate.players.length>=candidate.maxPlayers){queueRemove(key,entry.code);continue;}
        room=candidate;break;
      }
      if(room){
        let player;try{player=joinRoom(room,build,b.relayLatencies||[],romFingerprint,b.playerName||b.name||'Jugador',region,b.playerId||'');}catch(e){queueRemove(key,room.code);return json(res,e.status||500,{ok:false,error:e.message});}
        if(room.players.length>=room.maxPlayers)queueRemove(key,room.code);
        return json(res,room.players.length>=room.maxPlayers?200:202,roomData(room,player,room.players.length>=room.maxPlayers?'matched':'searching'));
      }
      const made=createRoom({build,mode,region,maxPlayers:capacity,queueKey:key,relayLatencies:b.relayLatencies||[],romFingerprint,playerName:b.playerName||b.name||'Jugador',playerId:b.playerId||''});queueTouch(key,made.room.code);
      return json(res,202,roomData(made.room,made.player,'searching'));
    }
    if(url.pathname==='/v1/matchmaking/quick' && req.method!=='POST'){
      res.setHeader('allow','POST, OPTIONS');
      return json(res,405,{ok:false,error:'method_not_allowed',message:'Quick matchmaking requires POST /v1/matchmaking/quick. Deploy the current Golden Balloon signaling backend.',allow:['POST','OPTIONS']});
    }
    const m=url.pathname.match(/^\/v1\/rooms\/([A-Za-z0-9]{4})\/(events|signal|leave|status)$/);
    if(m&&req.method==='POST'){
      const b=await readBody(req);let a;try{a=auth(req,b);}catch(e){return json(res,401,{ok:false,error:e.message});}
      const room=a.room;if(normCode(m[1])!==room.code)return json(res,403,{ok:false,error:'token_room_mismatch'});
      if(m[2]==='status')return json(res,200,{...roomData(room,a.player,room.players.length>=room.maxPlayers?'matched':'waiting'),createdAt:room.created});
      if(m[2]==='signal'){
        // The signaling service carries setup/control messages only. Keep an
        // explicit forbidden response for gameplay data so callers cannot
        // infer that INPUT frames are transported by this HTTP endpoint.
        if(['input','input_batch','gameplay_input','INPUT','INPUT_BATCH'].includes(String(b.kind||'')))
          return json(res,403,{ok:false,error:'gameplay_transport_not_enabled'});
        if(!['offer','answer','ice','ready','ping'].includes(b.kind))return json(res,400,{ok:false,error:'unsupported_signal_kind'});
        const raw=JSON.stringify(b.payload==null?{}:b.payload);if(raw.length>48*1024)return json(res,413,{ok:false,error:'signal_too_large'});
        addEvent(room,a.player.role,b.kind,b.payload==null?{}:b.payload);return json(res,202,{ok:true,queued:true});
      }
      if(m[2]==='events'){
        const after=Math.max(0,Number(b.after||0));return json(res,200,{...roomData(room,a.player),events:room.events.filter(e=>e.id>after&&e.from!==a.player.role).slice(-100),cursor:eventSeq-1,roomState:room.players.length>=room.maxPlayers?'paired':'waiting'});
      }
      if(room.queueKey){
        // Remove only the departing participant. A cancel/back action must not
        // eject every other player who is still waiting for a 3- or 4-player
        // match. If the queue host leaves, elect a replacement and refresh the
        // queue lease; the public lobby remains joinable until capacity is met.
        room.players=room.players.filter(p=>p.token!==a.token);
        tokens.delete(a.token);
        if(room.players.length===0){queueRemove(room.queueKey,room.code);room.closed=true;rooms.delete(room.code);return json(res,200,{ok:true,left:true,sessionClosed:true});}
        room.players[0].role='host';
        for(const p of room.players)tokens.set(p.token,{room,player:p});
        room.touched=Date.now();queueTouch(room.queueKey,room.code);
        addEvent(room,'server','peer_left',{remaining:room.players.length,maxPlayers:room.maxPlayers});
        return json(res,200,{ok:true,left:true,sessionClosed:false,players:room.players.length,maxPlayers:room.maxPlayers});
      }
      room.players=room.players.filter(p=>p.token!==a.token);tokens.delete(a.token);addEvent(room,a.player.role,'peer_left',{});
      if(room.players.length===0){room.closed=true;rooms.delete(room.code);}return json(res,200,{ok:true,left:true});
    }
    return json(res,404,{ok:false,error:'not_found'});
  }catch(e){if(!res.headersSent)return json(res,e.status||500,{ok:false,error:e.status?e.message:'internal_error'});}
}
const server=http.createServer((req,res)=>{
  if(req.method==='OPTIONS'){res.writeHead(204,{'access-control-allow-origin':'*','access-control-allow-methods':'GET,POST,OPTIONS','access-control-allow-headers':'content-type,authorization,idempotency-key'});return res.end();}
  handler(req,res);
});
if(require.main===module)server.listen(PORT,'0.0.0.0',()=>console.log(`Golden Balloon signaling 4.9.0 listening on ${PORT}`));
module.exports={server,rooms,queue,tokens,handler,normCode,createRoom,pickRelay};
