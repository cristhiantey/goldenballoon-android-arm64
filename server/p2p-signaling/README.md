# Golden Balloon V4.7 — P2P signaling service

Deployable HTTP room signaling and latency-aware matchmaking service for **2–4 player rooms**. The Android V4.7 client sends `build=4.7`; matchmaking deliberately keeps different client builds in separate queues to avoid incompatible game versions being paired. It pairs quick-match clients, exposes a public waiting-lobby list with visible player names and returns a pinned native relay candidate. In PATCH19 the public create-private-room and join-by-code endpoints are deliberately disabled (HTTP 410) until end-to-end signaling and actual native gameplay transport pass a two-device test; the temporary identifier used internally by quick matchmaking is not an invitation code. The native app has a UDP direct fast path when the peers' networks permit it and uses the selected third-party relay for compatibility.

This HTTP service is **not itself a packet relay**. Game inputs are carried by the native AemuPostoffice transport in the Android game engine, not through HTTP. Public relays listed in the source are third-party, not health-checked or guaranteed to be online. Do not advertise the online mode as globally reliable unless the deployed service and selected relay have been verified from external networks.

## Deploy and client URL configuration

- Node.js 20+; `npm start`; listens on `PORT` (default 8080).
- Docker: `docker build -f server/p2p-signaling/Dockerfile -t gb-signaling .` from repository root.
- Render: use `server/p2p-signaling/render.yaml` from repository root. The current `plan: free` may sleep; first boot can exceed a few seconds. Android now polls `/health` with a bounded warm-up window (~60 s), but production online play should use an always-on plan.
- Fly/VPS: deploy the same Dockerfile, expose the service behind TLS, and verify `curl -fsS https://YOUR_HOST/health` returns `{"ok":true,...}`. Keep the service alive and configure monitoring and rate limits for production.
- Build the Android APK with `GB_SIGNALING_URL=https://YOUR_HOST GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a GB_VERSION_CODE=40719 ./tools/android/build_v47.sh`. The compile-time value is the default shown in settings; the user's settings field can override it. Never ship public HTTP, and do not assume `goldenballoon-p2p-signaling.onrender.com` exists until that exact service is deployed and checked.
- If server is sleeping, UI shows “Despertando servidor…” while `GET /health` retries. A missing DNS record, bad TLS, or non-2xx response remains an actionable error; retries do not manufacture a room code.

### UDP direct and relay boundary

The room service only assigns codes, enforces identity/capacity and returns a pinned relay. It does not relay gameplay packets itself. The native client tries authenticated UDP direct and continues through its existing AemuPostoffice fallback relay when the direct route is unavailable. This is **not TURN**; no TURN allocation/protocol is implemented or configured by this service. A real TURN server requires a separate compatible client/credential implementation, so don't set an arbitrary TURN hostname here and claim it works.

## API

- `GET /health`
- `GET /v1/relays` → configured relay candidates with their public hosts and native relay port. The Android client may measure TCP connection setup time to accessible candidates; this is a relay-selection heuristic, not a guarantee of game-path RTT.
- `POST /v1/rooms` and `POST /v1/rooms/join` → HTTP `410 private_rooms_disabled` in PATCH19. These APIs must not be used by older clients to display private codes.
- `POST /v1/matchmaking/quick` JSON `{ "build":"4.7", "mode":"race", "region":"BR", "maxPlayers":2, "romFingerprint":"us.v80:…", "playerName":"Ana", "relayLatencies":[] }` → `searching` or `matched`. Set `maxPlayers` to 2, 3, or 4; capacity, mode and build are queue-key fields; region is not a matchmaking barrier, so users in different regions can still match. Measured candidates are scored across regions and the same selected relay is returned to all peers. Repeat after `pollAfterMs` while searching.
- `GET /v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=2&romFingerprint=us.v80%3A...&name=ana` → public waiting lobbies, player names, capacity, region hint and ROM-compatibility status. The optional `name` filter searches visible player names; region is deliberately not a server-side filter. Only incomplete queue rooms are shown, and the list never exposes player tokens.
- Requests may include `playerName` (maximum 24 characters) and `region`. The name is visible in the room list; the region is a relay preference, not a country lock. Leaving a queue removes only the participant who left and keeps the remaining lobby discoverable.
- `POST /v1/rooms/CODE/events` JSON `{ "token":"…", "after":0 }` → queued events and cursor.
- `POST /v1/rooms/CODE/signal` JSON `{ "token":"…", "kind":"offer|answer|ice|ready|ping", "payload":{} }`.
- `POST /v1/rooms/CODE/leave` JSON `{ "token":"…" }`.

Quick-match session IDs are transient server-internal identifiers. Tokens are cryptographically random. Rate limiting is in-memory and per process; production deployments with multiple replicas need shared storage/rate limits. Quick-match rooms are ephemeral and expire after 30 minutes by default. No ROMs, game states or personal profile data are stored.

## Deployment and qualification boundary

- Deploy this Node service behind HTTPS and put the public URL in Game Settings → Multijugador → P2P por Internet.
- PATCH19 deliberately does not provide a user-facing private room code or join-by-code flow. Do not re-enable those controls unless the same service and native gameplay transport are verified from two devices on separate external networks.
- The app uses the native AemuPostoffice wire/input path plus the engine's UDP direct optimization. This signaling process does not relay game packets.
- Current relay hosts are presets from the project's native relay list; they are third-party endpoints and are not automatically monitored. Operators can override them with `GB_RELAY_HOSTS` and `GB_RELAY_PORT`.
- Before claiming stable global online play, test the same code from at least two different external networks, confirm input-frame synchronization, packet loss/jitter recovery, 2/3/4-player start barriers, timeout and relay failure. The repository's static tests do not replace these network tests.

## Free-tier hosting and relay compatibility (PATCH19 audit)

A free tier is not the same as an always-on or guaranteed-free gameplay relay. Re-check provider terms before deployment because limits can change:

- **Render Free** can host this Node.js HTTPS signaling service for evaluation. Free web services can spin down after 15 minutes without inbound traffic, may take about a minute to start, have monthly instance-hour and bandwidth quotas, and free instances use ephemeral storage. Use external health checks only if permitted by the provider's current terms; do not store room state on disk. Official docs: https://render.com/docs/free and https://render.com/docs/faq . The public service URL is not configured or proven live by this source patch.
- **Cloudflare Workers Free** can be an alternative for HTTP/WebSocket signaling after adapting and testing the service to the Workers runtime. Its official limits currently document a daily request quota and a very small CPU-time budget for the free plan. It is **not** an inbound UDP game-packet relay: https://developers.cloudflare.com/workers/platform/limits/ . Do not use it as if it were a TURN server.
- **coturn** is an open-source STUN/TURN implementation, not a drop-in relay for this game's native AemuPostoffice datagrams. Its server could be tested for WebRTC/ICE after a corresponding client/transport implementation, or hosted on a suitable VM. Official project: https://github.com/coturn/coturn . A basic Debian/Ubuntu installation begins with `sudo apt update && sudo apt install coturn`; deployment still requires secure long-term credentials or time-limited credentials, TLS/certificate configuration if using TLS, firewall rules, and external-network tests. The commonly used TURN ports include 3478 TCP/UDP and relay UDP ports in a configured range (for example 49152–65535); open only the range actually configured and follow coturn's current documentation. Never bake TURN secrets into the APK.
- **Oracle Cloud Always Free** has eligible VM offerings, but account registration/verification and card requirements can vary, regions and capacity are not guaranteed, and exceeding eligible usage can cause charges after upgrade. It is not a universal “no card / permanently zero cost” guarantee. Official docs: https://www.oracle.com/cloud/free/ and https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier.htm .

PATCH19 does not operate or guarantee its own relay network. The client uses a native AemuPostoffice catalog based on the upstream PPSSPP maintained server list (including community relays in Brazil, the US, Europe, South Africa, Middle East, Asia, Japan and India; TCP control 27312 and packet relay 27313). Source list: https://github.com/hrydgard/ppsspp/blob/master/assets/adhoc-servers.json . Availability and terms are controlled by third parties and are not guaranteed by Golden Balloon. coturn/ICE/TURN is not wired into this custom transport. The configured public signaling hostname could not be resolved in the audit environment, so deployment must be verified before quick matchmaking can work. An operator must prove signaling plus actual game packets across independent mobile/Wi-Fi networks before enabling private rooms again.

