# GoldenBalloon V4.7 PATCH14 — P2P directo, matchmaking y multijugador local

## Alcance integrado

- Se mantiene el flujo de sala/control y el descubrimiento de pares que ya usa el cliente Aemu; la ruta de datos de los paquetes `INPUT` y `INPUT_BATCH` prioriza UDP punto a punto.
- Cuando el envío UDP directo no está disponible se envía el paquete mediante relay. Con la ruta directa sana se transmite una copia de reparación al relay cada 12 paquetes de entrada para aliviar pérdidas ocasionales sin duplicar todo el tráfico.
- El cliente negocia candidatos UDP a través de STUN y en Android intenta, de forma asíncrona, un mapeo UDP UPnP IGD en el router anfitrión. La regla solicitada tiene una concesión de una hora. Si el router no permite UPnP, la negociación continúa con STUN.
- El cliente sigue bombeando los datos de carrera durante una ventana de recuperación del canal de control. No se declara que eso sustituya la señalización o la detección inicial de jugadores.
- El matchmaking REST agrupa por build, modo, aforo y huella ROM validada. Las salas privadas incluyen código, dirección del servicio de señalización y huella ROM para que la invitación se pueda resolver desde otro teléfono.
- Un paquete de protocolo aditivo `GB_WIRE_ROM_IDENTITY` hace que clientes PATCH14 comparen también la huella de ROM en la sala nativa. Si se detecta una huella distinta, el jugador no queda marcado como listo y el host no puede iniciar la carrera mientras persista el conflicto. Los clientes antiguos que no anuncian huella no se rechazan automáticamente, para no romper interoperabilidad.
- Las opciones locales Wi-Fi Direct y Bluetooth siguen dentro de Configuración. Al conceder permisos, se reanuda la acción; Wi-Fi Direct vuelve a buscar pares periódicamente y el cliente solo elimina un grupo que haya creado él mismo. El intercambio local valida versión y huella de ROM en ambos extremos.

## Límites de red que siguen siendo reales

Esta es una arquitectura **direct-first**, no una implementación completa de ICE/TURN. La señalización/control y descubrimiento siguen usando el servicio Aemu existente; el relay queda para fallback cuando UDP directo falla o para reparar pérdidas. STUN más UPnP mejora la conectividad en routers compatibles, pero no garantiza conexión directa en NAT simétrico, CGNAT, redes de operadores o routers que bloqueen UPnP. En esos casos se conserva el fallback de relay; no se promete una conexión sin relay en todas las redes.

El servicio `server/p2p-signaling` es código fuente local del proyecto: para que el matchmaking REST sea público y permita buscar jugadores entre redes hay que desplegarlo en un endpoint HTTPS accesible y configurar esa URL en el apartado P2P. No se inventa ni se incorpora una URL pública que no se haya desplegado y probado. Sin ese servicio se mantiene el explorador nativo de salas de Aemu.

El protocolo UDP heredado de juego no incorpora cifrado criptográfico de los inputs. El token de peer ayuda a comprobar que el paquete proviene de un miembro anunciado, pero no equivale a una capa de seguridad autenticada completa.

## Compilar

Desde la raíz del repositorio, con Android SDK, NDK, CMake y herramientas de compilación instalados:

```bash
GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a GB_VERSION_CODE=40714 ./tools/android/build_v47.sh
```

Para ejecutar las pruebas del servicio de señalización:

```bash
cd server/p2p-signaling
node --test test/*.test.js
```

## Verificaciones realizadas en este entorno

- Pruebas de regresión Python del proyecto.
- Pruebas nativas/host de transporte Aemu, rutas de matchmaking y multijugador local.
- Compilación host del cliente C con `-Wall -Wextra -Werror`, incluida la ruta condicionada por `__ANDROID__` usando el arnés host disponible.
- Pruebas del servidor de señalización (rooms privados, aforo, matching de ROM y errores de datos).
- Integridad del ZIP fuente final.

No se afirma una compilación final del APK ni una prueba con dos teléfonos físicos: el entorno usado para esta actualización no dispone de `android.jar` y no puede validar comportamiento real de los routers/operadores. El mapeo UPnP y la conectividad NAT deben probarse en redes físicas distintas.
