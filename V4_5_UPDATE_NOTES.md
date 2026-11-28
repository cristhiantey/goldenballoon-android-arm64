# Golden Balloon Android V4.5 — actualización de interfaz y P2P

## Cambios

- Configuración acotada y centrada, encabezado centrado y pie con tres acciones: **Aplicar cambios**, **Aplicar y volver** y **Salir al launcher** (rojo).
- Iconos de navegación vectoriales sin emoji: Android VectorDrawable utilizado por la interfaz, con fuentes SVG equivalentes en `android/app/src/main/assets/ui/icons/`.
- Pestaña P2P simplificada. La primera vista mantiene búsqueda, crear sala, pegar/copiar código y unirse; la URL HTTPS de señalización, capacidad y región están plegadas dentro de **Servidor personalizado · opciones avanzadas**.
- El flujo sin URL abre el navegador de salas P2P nativo del motor y usa el pool de relays públicos integrado en `platform/android/v4_online_client.c`; no se fuerza una URL de señalización inventada. Se muestran salas que el relay realmente publique. Los relays son servicios comunitarios/de terceros y su disponibilidad puede cambiar.
- Búsqueda rápida con indicador indeterminado y animación del texto mientras el servicio de señalización responde. Al abrir desde el menú nativo, las entradas “Partida rápida” y “Crear sala privada” activan su acción correspondiente al abrir esta pantalla.
- Nueva pestaña **Trucos nativos · solo local** conectada a los bits de Magic Codes existentes en el motor (pistas espejo, personajes grandes/pequeños, globos, bananas, potenciadores, zippers, tracción total y otros modificadores oficiales). Las modificaciones se encolan en el puente Android y se aplican en el hilo del motor; se rechazan durante P2P online.
- Se conserva **Inicio rápido**, y el truco local propio que muestra Taj, Wizpig y Terry permanece separado. No se crean supuestos trucos de vuelo libre o desbloqueo universal de pistas, porque no corresponden a una función nativa confirmada por el código disponible. Avión y hovercraft siguen siendo vehículos normales del juego.
- Versionado de compilación elevado a `V4.5` / `40501` por defecto; el APK final requiere el Android SDK/NDK correspondiente y compilación con el script incluido.

## Estado de red: importante

La lista integrada de relays permite al motor nativo probar endpoints públicos y navegar las salas publicadas ahí. No equivale a un servicio de cola global verificado de extremo a extremo. La búsqueda automática por cola y la asignación coordinada de relay para códigos privados requieren desplegar y configurar un servidor de señalización HTTPS accesible. La lista de relays de terceros puede dejar de responder o usar infraestructura externa.

## Compilar

Desde la raíz de fuentes, con JDK y Android SDK/NDK instalados:

```bash
GB_VERSION_CODE=40501 GB_VERSION_NAME=V4.5 tools/android/build_v45.sh
```

Si se publica como actualización de un APK existente, se debe conservar la misma clave de firma y mantener un `versionCode` mayor que el ya publicado.

## Verificación de este paquete

Pruebas realizadas en el entorno disponible:

- `python3 tests/test_v45_android_contracts.py` — PASS.
- `python3 tests/test_v45_features.py` — PASS; XML de 10 VectorDrawables y 10 SVG validado.
- `python3 tools/android/test_v40_native_multiplayer.py` — PASS; incluye comprobación sintáctica del flujo nativo.
- `node --test server/p2p-signaling/test/server.test.js` — PASS (9 pruebas).
- `python3 -m py_compile tools/android/package_sdk.py` y `bash -n tools/android/build_v45.sh` — PASS.

**No se incluye un APK V4.5 compilado.** Este entorno no tiene Android SDK/NDK ni `android.jar`, y no pudo descargar las herramientas por un fallo de resolución DNS. El empaquetado final debe hacerse con el script anterior en un entorno con SDK/NDK configurados. Hace falta además probar matchmaking y la carrera WAN en dispositivos reales antes de considerarlos verificados.
