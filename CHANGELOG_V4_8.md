# Golden Balloon V4.8 — Registro de cambios

**Versión:** V4.8 · `versionCode 40800` · paquete `org.goldenballoon.mobile`
**Base:** V4.7.1 PATCH36 (LUT dinámica XDelta, doble motor US 1.0 / US 1.1)
**Tipo de versión:** corrección de errores + multijugador online

> En esta versión se utilizó inteligencia artificial (Muse, de Meta) como
> herramienta de auditoría y corrección de código, bajo la dirección y
> revisión del autor del proyecto. Todos los cambios están documentados aquí
> y verificados con las suites de pruebas del repositorio.

## Multijugador online — correcciones principales

### Causa raíz del fallo de emparejamiento
La dirección del servidor de señalización configurada por defecto
(`goldenballoon-p2p-signaling.onrender.com`) **no tiene ningún servicio
desplegado**: responde HTTP 404. Sin ese servicio, ningún APK puede emparejar
jugadores por Internet, por correcto que sea el cliente. La corrección
completa exige desplegar `server/p2p-signaling` (gratis, ver
`GUIA_DESPLIEGUE_SERVIDOR.md`) y compilar con la URL real en
`GB_SIGNALING_URL`. La V4.8 además corrige todo lo que el cliente y el
servidor hacían mal cuando el servidor sí existe:

### Cliente (menú nativo del motor, `NativeQuickMatchService`)
1. **Fase de despertar separada de la búsqueda.** Si el servicio está dormido
   (plan gratuito, ~60 s de arranque en frío), la V4.7.1 gastaba en despertarlo
   los mismos 60 s de la cuenta atrás de búsqueda y casi siempre terminaba en
   «sin partida». Ahora el menú nativo muestra primero
   «CONECTANDO CON EL SERVIDOR…» con su propio presupuesto de tiempo
   (`InternetRoomApi.awaitHealthy`) y la cuenta atrás de 60 s de búsqueda
   empieza solo cuando el servidor ya responde.
2. **Latencias de relay en el flujo nativo.** La partida rápida del menú no
   enviaba `relayLatencies`, así que el servidor elegía relay a ciegas
   (round-robin, posiblemente de otro continente). Ahora mide los relays
   (`InternetRoomApi.measureRelayLatencies`, igual que ya hacía Ajustes) y el
   servidor fija el mejor relay común para toda la sala.
3. **Preflight con salida inmediata.** Un error de verificación (ROM no
   verificable o servidor inalcanzable) ya no hace girar la cuenta atrás
   completa: termina al instante con el motivo en pantalla. Los errores
   transitorios durante la búsqueda conservan los reintentos de siempre.
4. **Fin de búsqueda con salida útil.** Si no hay rivales, el mensaje ya no
   queda vacío: indica reintentar o crear una sala con código desde el menú
   Multijugador y compartirla con un amigo.
5. **Identidad de build actualizada** a `4.8` en los dos flujos de búsqueda
   (menú nativo y Ajustes, `GameSettings`): la clave de cola del servidor
   incluye el build, y seguir anunciando `4.7` fragmentaba la cola.

### Servidor de señalización (`server/p2p-signaling`, v4.8.0)
6. **Cola multi-sala (bug grave).** La cola guardaba **una sola sala por
   clave** (`build:modo:aforo:huellaROM`): dos anfitriones simultáneos se
   sobrescribían, una sala quedaba huérfana y su anfitrión agotaba la espera
   teniendo un rival esperando en la otra sala. Ahora la cola es un mapa de
   salas por clave y el emparejamiento recorre las salas en espera de más
   antigua a más reciente. Nueva prueba de regresión incluida
   (21/21 pruebas del servidor en verde).
7. **Lease de cola de 60 s → 90 s renovable**, coherente con el ritmo de
   sondeo del cliente: una sala en espera ya no desaparece del explorador
   de salas mientras su anfitrión sigue buscando.

## Otros bugs corregidos
8. **Suite de pruebas frágil** (`tools/android/test_v40_native_multiplayer.py`):
   ejecutaba `clang` al importarse sin comprobar que existiera; sin `clang`,
   **toda** la suite moría en la recolección sin ejecutar ni una prueba.
   Ahora ese chequeo se salta si no hay `clang`, como ya hacía la prueba
   hermana de PATCH 40714.
9. **Informe de diagnóstico** (`CrashDiagnostics`) ya no dice V4.7.1.
10. **La capa Java no compilaba tal como venía en el ZIP PATCH36** (la APK
    distribuida debió salir de otra copia). `javac` rechazaba el árbol con
    cinco errores, todos corregidos sin cambiar el comportamiento:
    - `GameSettings`: variable local `badge` definida dos veces en el mismo
      método (el `Spinner` del indicador de mando pasa a llamarse
      `badgeSpinner`).
    - `LauncherActivity`: `Intent.setClipData()` devuelve `void` y no puede
      encadenarse en la asignación del `Intent`; la llamada queda en su
      propia sentencia.
    - `GameSettings`: tres capturas de variables no finales desde
      lambda/clase interna (`report`, `backup`) que ahora usan copias
      `final` explícitas (`reportFinal`, `backupFinal`).
    Tras la corrección, la capa Java compila limpia con
    `javac --release 8` contra la plataforma android-35 y el APK V4.8 se
    genera con el flujo documentado en `tools/android/package_sdk.py`.

## Versión y firma
- `versionCode` **40800**, `versionName` **V4.8**, etiqueta
  «Golden Balloon V4.8». Nuevo script `tools/android/build_v48.sh`;
  `tools/android/package_sdk.py` actualizado a los nuevos valores por
  defecto con su guarda de versión.
- **Firma nueva permanente del proyecto.** El APK V4.7.1 se firmó con una
  clave de depuración local cuya clave privada no se conservó (no formaba
  parte del código fuente), por lo que **ninguna** versión posterior puede
  instalarse encima de la V4.7.1 conservando esa firma. La V4.8 estrena la
  clave de publicación permanente del autor:
  - Certificado: `CN=Golden Balloon, O=Golden Balloon Project, C=BR`
  - Huella SHA-256: `D2:49:CA:59:4E:F8:68:94:20:A1:60:35:06:7A:F6:DC:D4:2E:F7:5B:F9:6D:4A:FE:8E:3A:4E:F8:4D:37:EB:60`
  - **Instalación de la V4.8:** exporta tus partidas desde la V4.7.1,
    desinstálala e instala la V4.8. Es la única vez: desde la V4.8, todas
    las actualizaciones futuras firmadas con esta clave se instalan encima
    sin error de firma.
  - La clave privada **no** está en este repositorio ni debe subirse nunca.

## Verificación realizada
- Servidor de señalización: `node --test` → **21/21 pruebas superadas**
  (incluye la nueva prueba de cola multi-sala).
- `tools/check_no_rom.sh` → PASS (sin ROM ni firmas de cartucho en el árbol).
- `tools/android/check_revision.py` → PASS.
- Suite Python del repositorio: **126 superadas, 1 fallo de entorno** —
  `test_real_direct_udp_packet_loopback` no puede ejecutarse en el sandbox
  de auditoría porque este bloquea el tráfico UDP a loopback (verificado de
  forma independiente); debe re-ejecutarse en un entorno con red local
  permitida. Las aserciones de identidad de versión de las suites históricas
  se actualizaron a la identidad V4.8 (40800), como en cada salto de versión
  anterior del proyecto, y el error de recolección por falta de `clang`
  quedó corregido en el punto 8.
- **APK V4.8 generado y verificado:** `org.goldenballoon.mobile`,
  `versionCode 40800`, `versionName V4.8`, minSdk 26 / targetSdk 35,
  firmas v2+v3 válidas con el certificado nuevo
  (SHA-256 `D2:49:CA:59…EB:60`), zipalign correcto, mismo contenido y
  motores que la APK V4.7.1 (32 ficheros).
- El motor nativo (`.so`) es el mismo de la V4.7.1 PATCH36 ya distribuida
  (incluye la LUT dinámica); la V4.8 recompila la capa Java/Android y el
  servidor. **No** se ha probado una partida online real entre dos teléfonos
  en redes distintas: esa prueba requiere el servidor desplegado (punto de
  la causa raíz) y dos dispositivos.

## Créditos
- **Autor y mantenedor del proyecto Golden Balloon:** Cristhiantey
  ([@cristhiantey](https://github.com/cristhiantey)) — corrección de
  errores, dirección y publicación de esta versión.
- **Comunidad de descomposición de Diddy Kong Racing** (DavidSM64 y
  contribuidores): código base del juego — ver `NOTICE.md` y
  `THIRD_PARTY.md`.
- **Asistencia de IA:** se utilizó inteligencia artificial (Muse, de Meta)
  para la auditoría del multijugador, la corrección de los bugs listados y
  la documentación de esta versión, siempre bajo revisión del autor.
- Este repositorio **no contiene** la ROM ni ningún asset del juego original:
  cada usuario debe aportar su copia legal. Ver `DISCLAIMER.md`.
