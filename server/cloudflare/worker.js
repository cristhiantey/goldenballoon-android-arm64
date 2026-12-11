// Golden Balloon — servidor de señalización y matchmaking P2P (Cloudflare Workers)
// V4.9: puerto del servidor Node (server/p2p-signaling/server.js) a un Worker
// con un único Durable Object que guarda el estado en memoria. Misma API HTTP
// que ya usa el juego: /health, /v1/matchmaking/quick, /v1/matchmaking/lobbies,
// /v1/relays y /v1/rooms/:code/(events|signal|leave|status).
// Ventaja frente a Render Free: Cloudflare no duerme; responde en milisegundos
// y el plan gratuito admite 100.000 peticiones/día. El estado (salas y cola)
// vive en el Durable Object: si Cloudflare lo recicla, las salas en espera se
// pierden y los jugadores simplemente vuelven a buscar (la partida en curso es
// UDP directa entre teléfonos y NO pasa por este servidor).
'use strict';

const ROOM_TTL_MS = 30 * 60_000;
const QUEUE_LEASE_MS = 90_000;
const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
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

function configuredRelays(env) {
  const raw = String(env.GB_RELAY_HOSTS || '').trim();
  if (!raw) return DEFAULT_RELAYS;
  const parsed = raw.split(',').map((item, i) => {
    const parts = item.trim().split('@');
    const host = parts.pop().trim(); const region = (parts.pop() || 'AUTO').trim().toUpperCase();
    return host && /^[A-Za-z0-9.-]+$/.test(host) ? {name:`CUSTOM ${i+1}`, host, region} : null;
  }).filter(Boolean);
  return parsed.length ? parsed : DEFAULT_RELAYS;
}
function json(data, status = 200) {
  return new Response(JSON.stringify(data), {status, headers:{'content-type':'application/json; charset=utf-8','cache-control':'no-store','x-content-type-options':'nosniff'}});
}
function err(status, message) { const e = new Error(message); e.status = status; return e; }
function normCode(v) {
  const raw = String(v || '').toUpperCase();
  const labelled = raw.match(/(?:ROOM\s*CODE|JOIN\s*CODE|C[ÓO]DIGO|SALA)\s*[:#=-]?\s*([A-Z0-9]{4})(?![A-Z0-9])/i);
  if (labelled) return labelled[1];
  const found = raw.matchAll(/(?:^|[^A-Z0-9])([A-Z0-9]{4})(?![A-Z0-9])/g);
  for (const m of found) if (/[0-9]/.test(m[1])) return m[1];
  const compact = raw.replace(/[^A-Z0-9]/g, ''); return /^[A-Z0-9]{4}$/.test(compact) ? compact : '';
}
function normalizeRomFingerprint(value) {
  const fingerprint = String(value || '').trim().toLowerCase();
  if (!fingerprint) return '';
  if (!/^(?:us\.v80|pal\.v80):[a-f0-9]{64}$/.test(fingerprint)) throw err(400, 'invalid_rom_fingerprint');
  return fingerprint;
}
function cleanPlayerId(value) { const id = String(value || '').trim(); return /^[A-Za-z0-9-]{8,64}$/.test(id) ? id : ''; }
function normalizePlayerName(value) {
  const name = String(value || '').replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 24);
  return name || 'Jugador';
}
function normalizeRegion(value) {
  const region = String(value || 'AUTO').trim().toUpperCase().slice(0, 12);
  return ['AUTO','BR','SA','US','EU','ASIA','CN','IN','JP','KR','MENA','AF','OC'].includes(region) ? region : 'AUTO';
}
function safeCapacity(v) {
  const n = Number(v == null ? 2 : v);
  if (!Number.isInteger(n) || n < 2 || n > 4) throw err(400, 'player_count_must_be_2_to_4');
  return n;
}
function randomToken() {
  const bytes = new Uint8Array(24); crypto.getRandomValues(bytes);
  return [...bytes].map(b => b.toString(16).padStart(2, '0')).join('');
}

export class SignalingRoom {
  constructor(state, env) {
    this.env = env;
    this.rooms = new Map();
    this.tokens = new Map();
    this.queue = new Map(); // key -> Map(code -> lease ts), igual que la V4.8
    this.limits = new Map();
    this.eventSeq = 1;
    this.relayCursor = 0;
    this.startedAt = Date.now();
  }
  queueTouch(key, code) { let m = this.queue.get(key); if (!m) { m = new Map(); this.queue.set(key, m); } m.set(code, Date.now()); }
  queueRemove(key, code) { const m = this.queue.get(key); if (!m) return; m.delete(code); if (m.size === 0) this.queue.delete(key); }
  queueLease(key, code) { const m = this.queue.get(key); return m ? m.get(code) : undefined; }
  queueWaiting(key) { const m = this.queue.get(key); if (!m) return []; return [...m.entries()].map(([code, at]) => ({code, at})).sort((a, b) => a.at - b.at); }
  cleanup() {
    const now = Date.now();
    for (const [code, r] of this.rooms) if (now - r.touched > ROOM_TTL_MS || r.closed) { this.rooms.delete(code); for (const p of r.players) this.tokens.delete(p.token); }
    for (const [ip, l] of this.limits) if (now - l.start > 60_000) this.limits.delete(ip);
    for (const [k, m] of this.queue) for (const [code, at] of m) { const r = this.rooms.get(code); if (now - at > QUEUE_LEASE_MS || !r || r.players.length >= r.maxPlayers) this.queueRemove(k, code); }
  }
  rateLimit(req) {
    const ip = (req.headers.get('cf-connecting-ip') || 'unknown').trim();
    const now = Date.now(); let l = this.limits.get(ip);
    if (!l || now - l.start > 60_000) { l = {start: now, n: 0}; this.limits.set(ip, l); }
    l.n++; if (l.n > 120) throw err(429, 'rate_limit_exceeded');
  }
  normalizeRelayLatencies(value) {
    const allowed = new Set(configuredRelays(this.env).map(x => String(x.host).toLowerCase()));
    const out = Object.create(null);
    const records = Array.isArray(value) ? value :
      (value && typeof value === 'object' ? Object.entries(value).map(([host, latencyMs]) => ({host, latencyMs, reachable: true})) : []);
    for (const r of records) {
      if (!r || typeof r !== 'object') continue;
      const host = String(r.host || '').trim().toLowerCase();
      const ms = Number(r.latencyMs);
      if (!allowed.has(host) || r.reachable === false || !Number.isFinite(ms) || ms < 0 || ms > 5000) continue;
      out[host] = Math.round(ms);
    }
    return out;
  }
  pickRelay(region = 'auto', latencyRecords = [], options = {}) {
    const relays = configuredRelays(this.env);
    const r = String(region || 'auto').toUpperCase();
    const aliases = {BR:['BR','SA'],BRAZIL:['BR','SA'],US:['US','NA'],NA:['US','NA'],EU:['EU'],EUROPE:['EU'],ASIA:['ASIA','JP','IN','CN','KR'],SA:['SA','BR'],MENA:['MENA'],JP:['JP','ASIA'],IN:['IN','ASIA'],CN:['CN','ASIA'],KR:['KR','ASIA'],OC:['OC','ASIA']};
    const wanted = aliases[r] || [];
    const local = relays.filter(x => wanted.includes(x.region));
    let pool = options.global ? relays : (local.length ? local : relays);
    const maps = (Array.isArray(latencyRecords) ? latencyRecords : [latencyRecords])
      .map(m => this.normalizeRelayLatencies(m)).filter(m => Object.keys(m).length > 0);
    let pick, estimatedLatencyMs = null;
    if (maps.length) {
      const penalty = 1800;
      const scored = pool.map(relay => {
        let total = 0;
        for (const m of maps) total += Number.isFinite(m[relay.host.toLowerCase()]) ? m[relay.host.toLowerCase()] : penalty;
        return {relay, score: total / maps.length};
      }).sort((a, b) => a.score - b.score);
      const tied = scored.filter(x => Math.abs(x.score - scored[0].score) < 0.01);
      const chosen = tied[this.relayCursor++ % tied.length] || scored[0];
      pick = chosen.relay; estimatedLatencyMs = Math.round(chosen.score);
    } else {
      pick = pool[this.relayCursor++ % pool.length];
    }
    return {...pick, port: Number(this.env.GB_RELAY_PORT || 27312), availability: 'third_party_unverified', estimatedLatencyMs};
  }
  newCode() {
    for (let tries = 0; tries < 500; tries++) {
      let c = ''; const bytes = new Uint8Array(4); crypto.getRandomValues(bytes);
      for (let i = 0; i < 4; i++) c += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
      if (/[0-9]/.test(c) && !this.rooms.has(c)) return c;
    }
    throw err(503, 'room_capacity_reached');
  }
  createRoom({queueKey = '', build = '4.9', mode = 'duo', region = 'auto', maxPlayers = 2, relayLatencies = [], romFingerprint = '', playerName = 'Jugador', playerId = ''} = {}) {
    const capacity = safeCapacity(maxPlayers);
    const hostLatencies = this.normalizeRelayLatencies(relayLatencies);
    const fingerprint = normalizeRomFingerprint(romFingerprint);
    const safeRegion = normalizeRegion(region);
    const relay = this.pickRelay(safeRegion, [hostLatencies], {global: Boolean(queueKey)});
    const code = this.newCode(), hostToken = randomToken();
    const hostPlayer = {token: hostToken, role: 'host', id: cleanPlayerId(playerId) || ('p-' + hostToken.slice(0, 12)), name: normalizePlayerName(playerName), region: safeRegion, joined: Date.now(), relayLatencies: hostLatencies, romFingerprint: fingerprint};
    const room = {code, queueKey, build: String(build).slice(0, 40), mode: String(mode).slice(0, 24), region: safeRegion, maxPlayers: capacity, relay, romFingerprint: fingerprint,
      created: Date.now(), touched: Date.now(), closed: false, players: [hostPlayer], events: [], nextSeq: this.eventSeq++};
    this.rooms.set(code, room); this.tokens.set(hostToken, {room, player: hostPlayer});
    return {room, player: hostPlayer};
  }
  roomData(room, player, status) {
    return {ok: true, status: status || (room.players.length >= room.maxPlayers ? 'matched' : 'waiting'), code: room.code, token: player.token, playerId: player.id, role: player.role, playerName: player.name || 'Jugador',
      players: room.players.length, maxPlayers: room.maxPlayers, build: room.build, mode: room.mode, region: room.region,
      roomPlayers: room.players.map(p => ({name: p.name || 'Jugador', role: p.role, id: p.id, region: p.region || room.region, joined: p.joined})), relayHost: room.relay.host,
      relayName: room.relay.name, relayPort: room.relay.port, relayAvailability: room.relay.availability, relayLatencyMs: room.relay.estimatedLatencyMs,
      romFingerprint: room.romFingerprint || '', dataPlane: 'udp-direct-first', controlPlane: 'aemu-lobby-and-peer-discovery', relayPolicy: 'bootstrap-control-and-fallback',
      expiresInMs: Math.max(0, ROOM_TTL_MS - (Date.now() - room.touched)), pollAfterMs: 1200, serverVersion: '4.9.0'};
  }
  addEvent(room, from, kind, payload) {
    room.events.push({id: this.eventSeq++, from, kind, payload, at: Date.now()});
    if (room.events.length > 200) room.events.splice(0, room.events.length - 200);
    room.touched = Date.now();
  }
  auth(req, body) {
    const t = String(req.headers.get('authorization') || '').replace(/^Bearer\s+/i, '') || String(body.token || '');
    const entry = this.tokens.get(t);
    if (!entry) throw err(401, 'invalid_or_expired_room_token');
    entry.room.touched = Date.now();
    return {...entry, token: t};
  }
  joinRoom(room, build, relayLatencies = [], romFingerprint = '', playerName = 'Jugador', region = 'AUTO', playerId = '') {
    if (!room || room.closed || Date.now() - room.touched > ROOM_TTL_MS) throw err(404, 'room_not_found');
    if (room.players.length >= room.maxPlayers) throw err(409, 'room_full');
    if (String(build || room.build) !== room.build) throw err(409, 'version_mismatch');
    const fingerprint = normalizeRomFingerprint(romFingerprint);
    if ((room.romFingerprint || fingerprint) && room.romFingerprint !== fingerprint) throw err(409, 'rom_mismatch');
    const p = {token: randomToken(), role: 'guest', id: cleanPlayerId(playerId) || ('p-' + Math.random().toString(36).slice(2, 14)), name: normalizePlayerName(playerName), region: normalizeRegion(region), joined: Date.now(), relayLatencies: this.normalizeRelayLatencies(relayLatencies), romFingerprint: fingerprint};
    room.players.push(p); room.touched = Date.now(); this.tokens.set(p.token, {room, player: p});
    if (room.queueKey) room.relay = this.pickRelay('auto', room.players.map(x => x.relayLatencies), {global: true});
    this.addEvent(room, 'server', 'peer_joined', {role: 'guest', players: room.players.length, maxPlayers: room.maxPlayers});
    return p;
  }
  async fetch(req) {
    try {
      this.cleanup();
      this.rateLimit(req);
      const url = new URL(req.url);
      if (req.method === 'GET' && url.pathname === '/health')
        return json({ok: true, service: 'goldenballoon-p2p-signaling', version: '4.9.0', rooms: this.rooms.size, uptime: Math.floor((Date.now() - this.startedAt) / 1000), transport: 'udp-direct-first; aemu-lobby-control-and-fallback'});
      if (req.method === 'GET' && url.pathname === '/v1/matchmaking/lobbies') {
        let capacity, romFingerprint;
        try { capacity = safeCapacity(url.searchParams.get('maxPlayers') || 2); romFingerprint = normalizeRomFingerprint(url.searchParams.get('romFingerprint') || ''); }
        catch (e) { return json({ok: false, error: e.message}, e.status || 400); }
        const build = String(url.searchParams.get('build') || '4.7').slice(0, 40);
        const mode = String(url.searchParams.get('mode') || 'race').slice(0, 24);
        const nameQuery = String(url.searchParams.get('name') || '').trim().slice(0, 40).toLocaleLowerCase('en-US');
        const now = Date.now(); const lobbies = [];
        for (const room of this.rooms.values()) {
          if (room.closed || !room.queueKey || room.build !== build || room.mode !== mode || room.maxPlayers !== capacity || room.players.length >= room.maxPlayers || now - room.touched > ROOM_TTL_MS) continue;
          const queuedAt = this.queueLease(room.queueKey, room.code); if (queuedAt === undefined || now - queuedAt > QUEUE_LEASE_MS) continue;
          if (romFingerprint && room.romFingerprint !== romFingerprint) continue;
          const playerNames = room.players.map(p => p.name || 'Jugador');
          if (nameQuery && !playerNames.some(name => name.toLocaleLowerCase('en-US').includes(nameQuery))) continue;
          lobbies.push({code: room.code, build: room.build, mode: room.mode, region: room.region, players: room.players.length, maxPlayers: room.maxPlayers,
            playerNames, roomPlayers: room.players.map(p => ({name: p.name || 'Jugador', role: p.role, region: p.region || room.region})),
            romCompatible: Boolean(romFingerprint && room.romFingerprint === romFingerprint), createdAt: room.created, expiresInMs: Math.max(0, ROOM_TTL_MS - (now - room.touched)), dataPlane: 'udp-direct-first'});
        }
        lobbies.sort((a, b) => b.createdAt - a.createdAt);
        return json({ok: true, build, mode, maxPlayers: capacity, regionScope: 'global', nameQuery, matchingRules: ['same build', 'same mode', 'same player count', 'same ROM fingerprint'], lobbies: lobbies.slice(0, 50)});
      }
      if (req.method === 'GET' && url.pathname === '/v1/relays') {
        const relayPort = Number(this.env.GB_RELAY_PORT || 27312);
        const packetRelayPort = Number(this.env.GB_PACKET_RELAY_PORT || 27313);
        return json({ok: true, relayPort, controlPort: relayPort, packetRelayPort, protocol: 'AemuPostoffice', transport: 'TCP control 27312; packet relay 27313', availability: 'third_party_unverified', note: 'Public relay servers are community-operated; the application does not control their uptime.', relays: configuredRelays(this.env).map(({name, host, region}) => ({name, host, region, port: relayPort, availability: 'third_party_unverified'}))});
      }
      if (req.method === 'POST' && (url.pathname === '/v1/rooms' || url.pathname === '/v1/rooms/join'))
        return json({ok: false, error: 'private_rooms_disabled', message: 'Private room codes are disabled until end-to-end signaling and native transport are verified. Use quick matchmaking or LAN.'}, 410);
      if (req.method === 'POST' && url.pathname === '/v1/matchmaking/quick') {
        const b = await req.json().catch(() => { throw err(400, 'invalid JSON'); });
        let capacity; try { capacity = safeCapacity(b.maxPlayers || b.playerCount || 2); } catch (e) { return json({ok: false, error: e.message}, 400); }
        const build = String(b.build || '4.4').slice(0, 40), mode = String(b.mode || 'duo').slice(0, 24), region = String(b.region || 'auto').slice(0, 24);
        const romFingerprint = normalizeRomFingerprint(b.romFingerprint || '');
        const key = `${build}:${mode}:${capacity}:${romFingerprint || 'rom-unknown'}`;
        if (b.token) {
          let a; try { a = this.auth(req, b); } catch (e) { return json({ok: false, error: e.message}, 401); }
          if (a.room.maxPlayers !== capacity) return json({ok: false, error: 'player_count_mismatch'}, 409);
          if (a.room.build !== build || a.room.mode !== mode || a.room.queueKey !== key) return json({ok: false, error: 'matchmaking_criteria_mismatch'}, 409);
          if ((a.room.romFingerprint || romFingerprint) && a.room.romFingerprint !== romFingerprint) return json({ok: false, error: 'rom_mismatch'}, 409);
          if (a.room.queueKey && a.room.players.length < a.room.maxPlayers) this.queueTouch(key, a.room.code);
          if (Array.isArray(b.relayLatencies)) {
            a.player.relayLatencies = this.normalizeRelayLatencies(b.relayLatencies);
            if (a.room.queueKey) a.room.relay = this.pickRelay('auto', a.room.players.map(x => x.relayLatencies), {global: true});
          }
          const matched = a.room.players.length >= a.room.maxPlayers;
          return json(this.roomData(a.room, a.player, matched ? 'matched' : 'searching'), matched ? 200 : 202);
        }
        let room = null;
        for (const entry of this.queueWaiting(key)) {
          const candidate = this.rooms.get(entry.code);
          if (Date.now() - entry.at > QUEUE_LEASE_MS || !candidate || candidate.players.length >= candidate.maxPlayers) { this.queueRemove(key, entry.code); continue; }
          room = candidate; break;
        }
        if (room) {
          let player;
          try { player = this.joinRoom(room, build, b.relayLatencies || [], romFingerprint, b.playerName || b.name || 'Jugador', region, b.playerId || ''); }
          catch (e) { this.queueRemove(key, room.code); return json({ok: false, error: e.message}, e.status || 500); }
          if (room.players.length >= room.maxPlayers) this.queueRemove(key, room.code);
          return json(this.roomData(room, player, room.players.length >= room.maxPlayers ? 'matched' : 'searching'), room.players.length >= room.maxPlayers ? 200 : 202);
        }
        const made = this.createRoom({build, mode, region, maxPlayers: capacity, queueKey: key, relayLatencies: b.relayLatencies || [], romFingerprint, playerName: b.playerName || b.name || 'Jugador', playerId: b.playerId || ''});
        this.queueTouch(key, made.room.code);
        return json(this.roomData(made.room, made.player, 'searching'), 202);
      }
      if (url.pathname === '/v1/matchmaking/quick' && req.method !== 'POST')
        return json({ok: false, error: 'method_not_allowed', message: 'Quick matchmaking requires POST /v1/matchmaking/quick.', allow: ['POST', 'OPTIONS']}, 405);
      const m = url.pathname.match(/^\/v1\/rooms\/([A-Za-z0-9]{4})\/(events|signal|leave|status)$/);
      if (m && req.method === 'POST') {
        const b = await req.json().catch(() => { throw err(400, 'invalid JSON'); });
        let a; try { a = this.auth(req, b); } catch (e) { return json({ok: false, error: e.message}, 401); }
        const room = a.room;
        if (normCode(m[1]) !== room.code) return json({ok: false, error: 'token_room_mismatch'}, 403);
        if (m[2] === 'status') return json({...this.roomData(room, a.player, room.players.length >= room.maxPlayers ? 'matched' : 'waiting'), createdAt: room.created});
        if (m[2] === 'signal') {
          if (['input', 'input_batch', 'gameplay_input', 'INPUT', 'INPUT_BATCH'].includes(String(b.kind || '')))
            return json({ok: false, error: 'gameplay_transport_not_enabled'}, 403);
          if (!['offer', 'answer', 'ice', 'ready', 'ping'].includes(b.kind)) return json({ok: false, error: 'unsupported_signal_kind'}, 400);
          const raw = JSON.stringify(b.payload == null ? {} : b.payload);
          if (raw.length > 48 * 1024) return json({ok: false, error: 'signal_too_large'}, 413);
          this.addEvent(room, a.player.role, b.kind, b.payload == null ? {} : b.payload);
          return json({ok: true, queued: true}, 202);
        }
        if (m[2] === 'events') {
          const after = Math.max(0, Number(b.after || 0));
          return json({...this.roomData(room, a.player), events: room.events.filter(e => e.id > after && e.from !== a.player.role).slice(-100), cursor: this.eventSeq - 1, roomState: room.players.length >= room.maxPlayers ? 'paired' : 'waiting'});
        }
        // leave
        if (room.queueKey) {
          room.players = room.players.filter(p => p.token !== a.token);
          this.tokens.delete(a.token);
          if (room.players.length === 0) { this.queueRemove(room.queueKey, room.code); room.closed = true; this.rooms.delete(room.code); return json({ok: true, left: true, sessionClosed: true}); }
          room.players[0].role = 'host';
          for (const p of room.players) this.tokens.set(p.token, {room, player: p});
          room.touched = Date.now(); this.queueTouch(room.queueKey, room.code);
          this.addEvent(room, 'server', 'peer_left', {remaining: room.players.length, maxPlayers: room.maxPlayers});
          return json({ok: true, left: true, sessionClosed: false, players: room.players.length, maxPlayers: room.maxPlayers});
        }
        room.players = room.players.filter(p => p.token !== a.token);
        this.tokens.delete(a.token);
        this.addEvent(room, a.player.role, 'peer_left', {});
        if (room.players.length === 0) { room.closed = true; this.rooms.delete(room.code); }
        return json({ok: true, left: true});
      }
      return json({ok: false, error: 'not_found'}, 404);
    } catch (e) {
      return json({ok: false, error: e.status ? e.message : 'internal_error'}, e.status || 500);
    }
  }
}

export default {
  async fetch(req, env) {
    if (req.method === 'OPTIONS') {
      return new Response(null, {status: 204, headers: {'access-control-allow-origin': '*', 'access-control-allow-methods': 'GET,POST,OPTIONS', 'access-control-allow-headers': 'content-type,authorization,idempotency-key'}});
    }
    // Un único Durable Object global: la cola de matchmaking debe ser única
    // para que dos jugadores cualesquiera se encuentren entre sí.
    const id = env.SIGNALING.idFromName('goldenballoon-global');
    return env.SIGNALING.get(id).fetch(req);
  }
};
