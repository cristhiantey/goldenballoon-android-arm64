# Golden Balloon V4.9 — Registro de cambios

**Versión:** V4.9 · `versionCode 40900` · paquete `org.goldenballoon.mobile`
**Base:** V4.8 (40800)
**Autor y mantenedor:** Cristhiantey
([@cristhiantey](https://github.com/cristhiantey)) — corrección de errores,
dirección y publicación de esta versión.
**Asistencia de IA:** esta versión se preparó con asistencia de inteligencia
artificial para la auditoría y la corrección de código, bajo
la dirección del autor.

## El problema principal: el multijugador no aparecía

Reportado por el autor: al entrar al juego para crear una partida **no
aparecía ninguna interfaz de multijugador**. Causa raíz encontrada en la
auditoría, con tres candados encadenados:

1. El motor nativo nace con el menú oculto
   (`multiplayer_menu_enabled = 0` en `platform/android/android_bridge.c`).
2. La capa Java solo lo activaba si el ajuste interno `multiplayerEnabled`
   valía `true`, y su valor por defecto era **`false`**
   (`GameActivity`, dos sitios).
3. La única forma de encenderlo era un interruptor enterrado en la pantalla
   de ajustes de Android («Habilitar menú multijugador nativo»), fuera del
   juego.

Resultado: un jugador normal jamás veía «MULTIJUGADOR» en la pantalla de
título, y sin esa entrada no hay partida rápida, ni salas, ni Wi-Fi Direct,
ni Bluetooth.

## Correcciones

### Menú nativo siempre visible (el arreglo central)
- `GameActivity`: el menú multijugador nativo se activa **siempre** al
  arrancar (`nativeMultiplayerConfig(true)`), sin depender de ningún ajuste.
- `android_bridge.c`: el valor por defecto nativo pasa a activado (`1`) para
  las futuras compilaciones del motor. (En esta APK el motor nativo es el
  mismo binario verificado de la V4.8; la activación la hace la capa Java al
  inicio, antes de la pantalla de título, con el mismo efecto.)

### La interfaz ya no configura la red (pedido del autor)
- `GameSettings`: la pestaña **«P2P / Internet» desaparece** de los ajustes
  de Android. Fuera el interruptor de activación, el nombre, la región, la
  URL del servidor, el escáner de lobbies y los botones de sala LAN/local:
  **toda la configuración es automática** y el multijugador vive donde tiene
  que vivir, en el menú nativo del juego (título → MULTIJUGADOR). Los valores
  que el motor necesita se fijan solos (nombre «Jugador», región AUTO,
  jugadores 2–4 desde las opciones nativas de partida).

### Wi-Fi Direct
- **Crear sala fallaba si quedaba un grupo anterior** (`createGroup`
  devolvía `BUSY`): era el fallo típico al crear la segunda vez. Ahora, si
  ya existe un grupo Wi-Fi Direct, la sala se crea sobre ese grupo y sigue
  esperando al jugador 2 en vez de cerrarse con error.

### Bluetooth
- **Entrar a una sala solo listaba teléfonos ya emparejados** y, sin
  ninguno, moría con un error: por eso «no aparecía ningún teléfono». El
  selector ahora muestra los emparejados **y descubre los cercanos en
  directo**, añadiéndolos a la lista según aparecen; al elegir uno se
  conecta como antes.

### Servidores gratuitos sin arranque en frío
- Nuevo **`server/cloudflare/`**: puerto completo del servidor de
  señalización a **Cloudflare Workers + Durable Objects** (misma API:
  `/health`, matchmaking rápido con cola multi-sala y contrato de 90 s,
  lobbies, relays y eventos/señales por sala), verificado con una prueba
  funcional (anfitrión en espera → invitado emparejado). Cloudflare **no
  duerme**: adiós a los ~50 s de despertar de Render Free. Guía de
  despliegue gratuito en `server/cloudflare/GUIA_CLOUDFLARE.md` (incluye la
  alternativa Koyeb para el servidor Node sin cambios).
- El servidor Node queda en la versión **4.9.0** (mismos valores por
  defecto). La app sigue apuntando por defecto al servidor actual; para
  usar el de Cloudflare basta compilar con `GB_SIGNALING_URL` (ver la guía).

## Lo que no cambia
- Motores nativos y ROM: idénticos a la V4.8. La firma es la **misma clave
  permanente** de la V4.8: la V4.9 **se instala encima** de la V4.8 sin
  desinstalar.
- El despliegue del servidor (Render/Koyeb/Cloudflare) sigue siendo un paso
  de la cuenta del autor: sin un servidor en línea, la partida rápida por
  Internet no puede encontrar rivales; el multijugador local (Wi-Fi Direct,
  Bluetooth y LAN) no necesita servidor.

## Verificación realizada
- Compilación Java completa de la capa Android sin errores.
- Suite de pruebas del proyecto y `node --test` del servidor.
- Prueba funcional del Worker de Cloudflare en local (matchmaking 2
  jugadores, `/health`, lobbies).
- APK firmado con la clave permanente, `zipalign` y firmas v2+v3
  verificadas; `versionCode 40900` / `versionName V4.9`.


## Actualización 11 de diciembre de 2026 — mods unificados y modo gama baja

Esta es la build V4.9 publicada (versionCode 40900, misma firma permanente:
se instala encima de la V4.8 sin desinstalar ni perder datos).

### Agregado
- **Tienda de mods integrada** con el catálogo real DKR-R (más de 100
  elementos: personajes, texturas, pistas y magic), buscador, filtros,
  portadas e instalación directa con verificación SHA-256.
- **Botón único «＋ Instalar mod»**: antes cada tipo iba por separado;
  ahora un solo botón detecta por contenido si es un pack nativo, texturas,
  una pista .dkrmap o un parche Legacy xdelta (suelto o en ZIP) y lo
  instala por la ruta correcta.
- **Escaneo de carpeta de mods** para instalar uno a uno o todos.
- **«Buscar ROM en el almacenamiento»**: escanea archivos .z64/.v64/.n64
  y los identifica por huella (US 1.0, US 1.1 o EU 1.1), sin fiarse del
  nombre del archivo.
- **Biblioteca de ROMs**: cada versión limpia queda guardada y los mods
  Legacy se decodifican contra su ROM base exacta, aunque la activa sea
  otra revisión. Nunca se fuerza un parche xdelta sobre otra revisión.
- **Instalación en segundo plano** con barra flotante (nombre, etapa y
  porcentaje) también sobre el juego, y aviso «✓ instalado» con
  «Reiniciar y aplicar» / «Más tarde».
- **Perfil «Gráficos para gama baja»**, el más bajo de todos: superficie de
  renderizado reducida, 30 FPS y ajustes mínimos escritos antes de que el
  motor arranque, para que teléfonos sencillos puedan mover el juego. En
  gama media el juego ya corre perfecto. Se agradecen reportes en los
  comentarios/issues indicando el modelo del teléfono.

### Modificado
- **Interfaz de mods y configuración renovada**: pestañas en barra
  segmentada (Tienda · Instalados · Texturas · Pistas · Legacy) y
  animaciones de toque en toda la configuración (botones que se hunden y
  rebotan, pestañas con muelle, interruptores con pop, tarjetas en
  cascada).
- **Compartir registros completo**: ahora comparte absolutamente todo el
  informe de cierre y rendimiento, para poder encontrar cualquier fallo.
- **Diálogo de cierre inesperado** moderno, con informe seleccionable; el
  registro queda solo interno y rotativo.

### Corregido
- Menú multijugador siempre visible, Wi-Fi Direct reutiliza el grupo
  anterior, Bluetooth descubre teléfonos cercanos, la búsqueda de partida
  ya no se cancela en un segundo y cada jugador tiene una identificación
  estable. Detalle en las secciones anteriores de este registro.

### Estado honesto
- **El multijugador online por internet todavía NO está funcionando.**
  Sigue en desarrollo y se integrará más adelante: el servidor de
  señalización (incluida la versión para Cloudflare Workers de
  `server/cloudflare/`) aún no está desplegado en producción.
- Es una versión de prueba: reporta qué te funcionó y qué falló, con el
  modelo de tu teléfono, especialmente en gama baja.
