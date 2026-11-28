# Golden Balloon V4.7.1 — PATCH19

## Alcance

PATCH19 se generó a partir del código fuente de PATCH18 y se limita a los cambios solicitados: flujo de partida rápida en el motor nativo, tratamiento del HTTP 405, cuenta regresiva y lobby animado, opciones de emparejamiento dentro del motor, presentación de memoria de la tienda, controles táctiles y catálogo de relays compatibles candidatos.

## Cambios implementados

### 1. Partida rápida y HTTP 405

- El motor nativo muestra una pantalla de búsqueda independiente con cuatro retratos existentes (Diddy, Banjo, Tiptup y Pipsy), animación vertical, puntos animados, contador `01:00` y música de menú existente.
- La búsqueda tiene una cuenta regresiva visible de 60 segundos tras la validación local de configuración/ROM. Si el servidor no devuelve una partida confirmada en ese periodo, el menú presenta exactamente `No se ha encontrado una partida.` y permite reintentar o volver.
- El trabajo de red se ejecuta fuera del hilo de renderizado, con timeouts acotados, preflight `/health`, validación del contrato JSON y fingerprint de ROM, clave de idempotencia para la petición inicial y barrera contra callbacks de búsquedas antiguas tras cancelar/reintentar.
- `InternetRoomApi` interpreta un HTTP 405 como señal de que la URL configurada sirve una versión incompatible o tiene un enrutamiento incorrecto; no crea una partida ficticia.
- El backend de este repositorio tiene un `POST /v1/matchmaking/quick` y devuelve `Allow: POST, OPTIONS` cuando se usa el método incorrecto. La prueba local confirma el contrato del backend incluido.
- **Límite:** el servidor público configurado no pudo verificarse desde el entorno de auditoría. Para que el HTTP 405 desaparezca en producción hay que desplegar `server/p2p-signaling` y apuntar el cliente a esa URL HTTPS. No tengo acceso a las credenciales del proveedor para actualizar el despliegue público, así que no se afirma que el endpoint público ya haya sido reparado.

### 2. Opciones nativas

El submenú del motor nativo contiene opciones de partida rápida para capacidad (2–4 jugadores) y región. Los valores se envían al servicio de matchmaking sin abrir el panel Android para esos ajustes. Los ajustes técnicos globales, incluida la URL del servidor, siguen en el panel avanzado Android.

### 3. Tienda y memoria

- Se mantiene carga diferida de miniaturas, tamaño de portadas limitado, relación de aspecto sin recorte, presupuesto de caché acotado, cancelación de tareas y recuperación controlada de errores de memoria.
- El estado visible deja de mostrar un tamaño de caché calculado que podía no corresponder al mínimo real de caché en dispositivos con poca memoria. Ahora muestra `Memoria optimizada · miniaturas limitadas`.
- La tienda no se elimina: el catálogo sigue disponible y un error de memoria pausa las portadas y ofrece `Reintentar tienda`.
- No se pudo realizar una prueba de presión de memoria en Android físico en este entorno.

### 4. Controles táctiles

Se integra la presentación blanca/plateada con volumen 3D, reflejos, borde, glifos existentes, escala adaptable y pulso animado al presionar. Las coordenadas normalizadas y el ajuste individual/global de tamaño siguen soportados. No se cambian los controles lógicos del juego.

### 5. Relays y límites de compatibilidad

- El catálogo nativo usa candidatos comunitarios del protocolo AemuPostoffice que aparecen en la lista oficial comunitaria de servidores adhoc de PPSSPP: entre ellos el relay brasileño `jpa36a7.glddns.com`, servidores de EE. UU./Europa, `relay-sa.arenaanywhere.site`, `cat.wjg.jp` y `140.245.237.12`. Referencias oficiales: https://www.ppsspp.org/docs/multiplayer/adhoc-servers/ y https://github.com/hrydgard/ppsspp/blob/master/assets/adhoc-servers.json.
- Los hosts son operados por terceros; PATCH19 no garantiza que estén disponibles, que permitan el tráfico de Golden Balloon o que tengan latencia aceptable desde un dispositivo concreto. La disponibilidad real no se ha probado desde dos redes externas.
- El código identifica el transporte como AemuPostoffice, con TCP de control (27312) y puerto de relay de paquetes (27313). **No se conecta coturn** porque TURN/ICE no es intercambiable con el protocolo nativo sin adaptar el cliente. Referencia: https://github.com/coturn/coturn.
- El servicio HTTP de señalización asigna el matchmaking; no transporta por sí mismo los paquetes de partida. Los relays de juego y el endpoint de señalización son componentes distintos.
- Render Free puede servir para probar señalización HTTP, pero sus servicios se suspenden tras 15 minutos sin tráfico entrante y pueden tardar aproximadamente un minuto en despertar; tiene límites de uso/ancho de banda. No es un relay UDP nativo ni una garantía de disponibilidad. Referencia: https://render.com/docs/free.
- Las salas privadas mediante código continúan deshabilitadas como en PATCH18 hasta una prueba completa de señalización y transporte de gameplay entre dos dispositivos en redes distintas.

## Pruebas y compilación

- `python3 -m pytest -q tests`: **38 passed**.
- `node --check server.js`: **correcto**.
- `node --check test/server.test.js`: **correcto**.
- `npm test` en `server/p2p-signaling`: **20 tests passed, 0 failed**. Incluye el caso HTTP 405 con cabecera `Allow`, matchmaking para 2/3/4 participantes, validación de ROM, cancelación y catálogo de relays.
- Intento real de build Android con `GB_BUILD_JOBS=2 GB_ANDROID_ABIS=arm64-v8a ./tools/android/build_v47.sh`: **falló antes de compilar** porque SDL2 2.32.8 no se pudo descargar: `Temporary failure in name resolution` tras cuatro intentos.
- No hay `ANDROID_HOME`, `ANDROID_SDK_ROOT` ni `ANDROID_NDK_HOME` configurados, y `pkg-config` no encuentra SDL2. Por tanto no se generó ni se adjunta APK PATCH19.
- No se han ejecutado pruebas instrumentadas en dispositivo, pruebas Bluetooth con dos teléfonos ni pruebas de conectividad P2P/relay entre redes externas. No deben considerarse superadas.

## Instalación/despliegue

1. Extrae el ZIP del código fuente.
2. Despliega `server/p2p-signaling` con Node.js 20+ detrás de HTTPS; para Render, usa `server/p2p-signaling/render.yaml` desde la raíz del repositorio. Espera a que `GET /health` devuelva `service: goldenballoon-p2p-signaling` y `version: 4.7.3-patch19`.
3. Configura `GB_SIGNALING_URL=https://TU_HOST` al compilar o introduce la URL HTTPS correcta en los ajustes avanzados de red. Un backend antiguo que rechace `POST /v1/matchmaking/quick` seguirá devolviendo 405 hasta que se despliegue el backend correcto.
4. Instala mediante un APK compilado en un entorno con Android SDK, NDK, SDL2 y dependencias disponibles. El código visible de versión permanece `V4.7.1`; el `versionCode` se incrementó a `40719`.
5. Antes de considerar el modo online listo para producción, prueba dos dispositivos Android con la misma ROM/build, primero en la misma red y después en redes Wi-Fi/móviles distintas; comprueba partida, entrada de paquetes de gameplay, desconexión, timeout y reconexión.

## Declaración final

PATCH19 integra cambios de código y pasa las pruebas automatizadas declaradas, pero **no se ha validado de extremo a extremo en un APK instalado ni en dos dispositivos**. El ZIP es el código fuente completo de PATCH19; no debe interpretarse como certificación de conectividad online o de relays de terceros.
