# Servidor de matchmaking GRATIS y siempre despierto — Cloudflare Workers

## Por qué este cambio (V4.9)

El servidor en **Render Free se duerme a los 15 minutos** sin tráfico y tarda
hasta ~50 s en despertar: la búsqueda de partida llegaba a morir antes de
empezar. **Cloudflare Workers no duerme**: responde en milisegundos, y su plan
gratuito incluye **100.000 peticiones al día** en Workers y otras 100.000 al
día en Durable Objects, de sobra para la señalización de Golden Balloon
(salud, cola de matchmaking, salas y lista de relays). La partida en sí es UDP
directa entre teléfonos; este servidor solo presenta a los jugadores.

## Despliegue (una sola vez, ~5 minutos, sin tarjeta)

Requisito: una cuenta gratuita de Cloudflare y Node.js en el PC.

```bash
cd server/cloudflare
npx wrangler login      # abre el navegador y autorizas tu cuenta
npx wrangler deploy
```

Wrangler publicará algo como:

```
https://goldenballoon-signaling.<tu-subdominio>.workers.dev
```

Comprueba que responde:

```
https://goldenballoon-signaling.<tu-subdominio>.workers.dev/health
→ {"ok":true,"service":"goldenballoon-p2p-signaling","version":"4.9.0",...}
```

## Conectar la app con el nuevo servidor

La URL del servidor se compila en la app (variable `GB_SIGNALING_URL`):

```bash
GB_SIGNALING_URL="https://goldenballoon-signaling.<tu-subdominio>.workers.dev" \
  tools/android/build_v49.sh
```

Sin esa variable, la app sigue usando el servidor de Render por defecto.

## Alternativa sin reescribir nada: Koyeb

Si prefieres seguir con el servidor Node tal cual (`server/p2p-signaling`),
Koyeb tiene una instancia gratuita que **solo duerme tras 1 hora** sin tráfico
y despierta en 1–5 s (frente a los ~50 s de Render): importa el repositorio,
elige la carpeta `server/p2p-signaling` y despliega. Después compila la app
con `GB_SIGNALING_URL` apuntando a la URL de Koyeb.

## Notas

- El estado (salas y cola) vive en memoria en un único Durable Object global.
  Si Cloudflare lo recicla, las salas *en espera* se pierden y los jugadores
  vuelven a buscar; las partidas en curso no se ven afectadas.
- Límites del plan gratuito (nov 2026): 100.000 peticiones/día a Workers y
  100.000/día a Durable Objects con backend SQLite. Cada sondeo de
  matchmaking del juego cuenta como una petición: con la cadencia actual
  (~1 sondeo/1,2 s por jugador buscando) el cupo cubre miles de búsquedas al
  día.
