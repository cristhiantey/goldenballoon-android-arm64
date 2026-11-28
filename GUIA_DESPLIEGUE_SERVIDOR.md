# Guía: desplegar el servidor de señalización (matchmaking online)

**Sin este paso, el modo online por Internet no puede funcionar.** El APK no
incluye ningún servidor: el emparejamiento necesita un servicio HTTPS
público que ambos teléfonos compartan. El código ya está en
`server/p2p-signaling` y el despliegue en Render es gratuito.

## Opción A — Render (gratis, recomendada)

1. Sube este repositorio a tu GitHub (si aún no está).
2. Entra en [render.com](https://render.com) con tu cuenta de GitHub.
3. **New → Web Service** y elige este repositorio.
4. Render detecta `server/p2p-signaling/render.yaml` (runtime Docker,
   plan free, health check en `/health`). Si no lo detecta, configura a mano:
   - Root Directory: `server/p2p-signaling`
   - Runtime: Docker
   - Plan: Free
5. El nombre del servicio define la dirección, por ejemplo
   `https://goldenballoon-p2p-signaling.onrender.com`. Puedes elegir otro
   nombre libre; lo importante es el paso 7.
6. Espera a que el despliegue termine y abre en el navegador:
   `https://TU-SERVICIO.onrender.com/health`
   Debe responder JSON con `"service":"goldenballoon-p2p-signaling"`.
   La primera vez puede tardar ~1 minuto (arranque en frío del plan free).
7. **Compila el APK con esa dirección exacta:**
   ```bash
   export GB_SIGNALING_URL='https://TU-SERVICIO.onrender.com'
   bash tools/android/build_v48.sh
   ```
   O, sin recompilar, cada jugador puede pegarla en la app:
   *Ajustes → Red / P2P → URL del servidor de señalización.*
   **Todos los jugadores deben usar la misma dirección.**
8. Prueba real: dos teléfonos en redes distintas (por ejemplo, uno con
   Wi-Fi y otro con datos móviles), misma ROM, menú
   **Multijugador → Partida rápida**. La primera búsqueda del día puede
   tardar hasta ~60 s extra mientras el servidor despierta; la app muestra
   «CONECTANDO CON EL SERVIDOR…» durante esa fase.

### Limitaciones honestas del plan gratuito
- El servicio **duerme** tras ~15 min sin uso y se pierde el estado en
  memoria (salas y colas): es un servidor de emparejamiento, no de partidas;
  las carreras ya emparejadas no dependen de él.
- No hay TURN/ICE completo: en redes con NAT simétrico o CGNAT agresivo la
  conexión directa UDP puede fallar y se usa el relay Aemu de reserva,
  operado por terceros (su disponibilidad no la controla este proyecto).

## Opción B — Tu propio servidor (VPS, Docker)

```bash
cd server/p2p-signaling
docker build -t goldenballoon-signaling .
docker run -d -p 8080:8080 --name gb-signaling goldenballoon-signaling
```

Pon delante un proxy HTTPS (Caddy, nginx + Let's Encrypt, Cloudflare
Tunnel…) y usa esa dirección HTTPS en el paso 7. Variables opcionales:
`PORT`, `ROOM_TTL_MS`, `GB_RELAY_HOSTS`, `GB_RELAY_PORT`.

## Comprobaciones rápidas

```bash
curl https://TU-SERVICIO.onrender.com/health
curl https://TU-SERVICIO.onrender.com/v1/relays
cd server/p2p-signaling && npm test   # 21 pruebas
```
