# Golden Balloon V4.9 — Parche (misma versión, versionCode 40900)

**Autor y mantenedor:** Cristhiantey
([@cristhiantey](https://github.com/cristhiantey)), con asistencia de IA
(Muse, de Meta) para la auditoría y la corrección de código.

Correcciones pedidas por el autor tras probar la V4.9:

## 1. La búsqueda de partida se cancelaba de inmediato
Causa raíz: al pulsar «Partida rápida», el juego comprobaba el servidor
(`/health`) antes de buscar. La URL por defecto devuelve **404** (el
despliegue no existe) y esa comprobación abortaba al instante con el error,
así que la búsqueda moría en ~1 segundo, antes de buscar a nadie. Además, un
fallo de esa comprobación previa cerraba el bucle de búsqueda al momento.

Arreglo:
- `/health` ya no aborta al primer error: reintenta durante toda la ventana
  de despertar del servidor.
- La búsqueda **ya no termina por un fallo previo**: dura su cuenta atrás
  completa de 60 s, reintentando la conexión y el emparejamiento, y al final
  distingue «sin rivales» de «servidor no disponible».
- El cliente ya anuncia la build correcta de esta versión (`4.9`; iba `4.8`).

## 2. Identificación de cada jugador (anfitrión e invitado)
- Cada instalación genera **una identificación de jugador única y estable**
  (`p2pPlayerId`, guardada en las preferencias) y la envía al buscar partida.
- El servidor (Node y Cloudflare) la registra por jugador y la devuelve en
  la sala: `playerId` propio y `roomPlayers[]` con `id`, `name` y `role`
  (`host` = el que buscó primero y creó la sala; `guest` = el que se unió).
- El cliente verifica al emparejar que la sala confirmada incluye su propia
  identificación antes de preparar la conexión.

## 3. El multijugador online se rige por las opciones
- Vuelve la pestaña **«P2P / Internet»** en Ajustes, reducida a lo esencial:
  el interruptor **«Habilitar menú multijugador nativo»** y el estado de la
  sala local. Nada de campos de red: el resto sigue automático en el juego.
- El motor recibe ese ajuste al arrancar y al cambiarlo: **activado → la
  opción MULTIJUGADOR aparece en la pantalla de título; desactivado →
  desaparece del motor**. Por defecto viene activado.

## Nota honesta sobre el servidor
El emparejamiento por Internet necesita el servidor de señalización en
línea. El de la URL por defecto (Render) **nunca fue desplegado** y devuelve
404: sin desplegar uno (Cloudflare gratuito en `server/cloudflare/`, con su
guía, o Koyeb/Render con `server/p2p-signaling`), la búsqueda ahora espera
sus 60 s y lo dice con claridad, pero no puede encontrar rivales. El
multijugador local (Wi-Fi Direct, Bluetooth, LAN) no depende del servidor.
