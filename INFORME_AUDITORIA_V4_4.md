# Auditoría técnica — Golden Balloon V4.4

**Fecha:** 23 de octubre de 2026  
**Base inspeccionada:** fuentes GoldenBalloon V4.3 y APK de depuración multi-ABI aportados.  
**Tipo:** auditoría estática + pruebas host reproducibles. No equivale a validación en teléfono ni a una release firmada.

## Resumen ejecutivo

Se preparó una revisión de fuentes V4.4 enfocada en cuatro puntos: diagnóstico claro del cierre del proceso de juego, recuperación de preferencias dañadas, corrección del orden de IDs de los personajes en el transporte `NativeRoom` y eliminación del camino visible de servidores públicos/relays desde Android.

**No se generó un APK instalable V4.4 en este entorno.** No están disponibles Android SDK/NDK, `aapt2`, `zipalign`, `apksigner` ni un dispositivo conectado. La sintaxis Java y pruebas C/Java ejecutables en host pasan, pero no verifican el ciclo de vida JNI/SDL, la GPU ni el juego en un móvil real.

## Cambios aplicados

### 1. Diagnóstico del inicio y de cierres inesperados

- Cada sesión guarda versión, `versionCode`, PID/proceso, fabricante/modelo, hardware, ABIs, Android/API, memoria física total, heap Java máximo/uso, heap nativo, PSS, etapa de inicio y resumen GLES/GPU.
- El registro de eventos de diagnóstico se limita a 64 KiB.
- Las excepciones Java no capturadas guardan clase, mensaje, hilo y una traza acotada.
- En Android API 30+ consulta `ActivityManager.getHistoricalProcessExitReasons()` para obtener el motivo que el sistema conserve. En API 31+ intenta guardar la traza de un crash nativo cuando Android la ofrece.
- En el siguiente inicio, si detecta que el proceso `:game` murió sin cierre limpio, presenta un informe legible y botones para compartir/exportar. Si Android no conserva un motivo concreto, el reporte lo etiqueta como desconocido; no inventa una causa.
- Cada nueva partida reemplaza el estado de diagnóstico de la sesión anterior. `session.log` comienza vacío y se elimina el antiguo `session-previous.log`; la exportación ya no mezcla ese archivo anterior.
- El botón de Telegram prepara el ZIP y abre la hoja de envío de Telegram con el archivo adjunto y el enlace de soporte. **El usuario todavía debe elegir destino y confirmar el envío**; un enlace de invitación `t.me` no proporciona acceso automático para publicar un archivo en un canal.

### 2. Ajustes y recuperación

- `MobilePrefs` utiliza `AtomicFile` para el fichero principal y una copia `mobile-settings-backup.json`.
- Si el JSON principal no se puede leer, conserva una copia del contenido dañado con nombre fechado e intenta recuperar el backup antes de usar preferencias vacías.
- La escritura del fichero principal se confirma atómicamente y después renueva el backup; si este último falla, se registra un aviso y se conserva el backup anterior.
- Las preferencias `onlineEnabled` heredadas se apagan y `nativeOnlineConfig(false, ...)` se aplica desde el inicio y al reconfigurar la app, para evitar que una configuración antigua reactive sondeos a relays públicos.

Esta protección cubre el JSON de preferencias de la app; **no es una reparación universal de todos los ficheros de configuración del motor ni de partidas corruptas**.

### 3. Orden de personaje en P2P

El catálogo visual online y el `Character` enum del motor usan órdenes diferentes. `mdkr_android_retail_race_values()` entregaba los IDs del enum interno a la sala nativa, mientras que el camino de lanzamiento interpreta esas selecciones como IDs del catálogo y las convierte a enum mediante `mdkr_online_character_to_engine()`. Eso aplica una traducción incorrecta y puede materializar otro personaje, incluido el jugador 2.

Se añadió `mdkr_online_character_from_engine()` y se convierte el ID a orden de catálogo en el punto de captura. El camino de spawn realiza la conversión inversa existente. La prueba host verifica ida/vuelta de los diez personajes y el manejo de ID inválido. El síntoma debe volver a probarse en dos teléfonos; la prueba de tabla no sustituye una carrera real.

### 4. Multijugador Android

- Se quitó del menú nativo la opción `MULTIJUGADOR ONLINE` y se sacó de Ajustes el selector público de relays.
- El arranque Android no inicia el cliente legado de servidores.
- La pantalla P2P se dirige a los transportes existentes: crear/entrar por Wi-Fi Direct o Bluetooth. El menú conserva la barrera de inicio de selección y el protocolo de carrera nativa de dos teléfonos.
- El flujo Android actual de `NativeRoom` es **P2P local entre dos teléfonos cercanos**, no un sistema global de salas por código.

### Funciones deliberadamente no declaradas como implementadas

No se ha implementado una sala mundial por código pegable, un buscador global de partidas rápidas ni un roster de cuatro jugadores. En la fuente que se ha podido auditar, `NativeRoom` solo implementa el transporte directo local por Wi-Fi Direct/Bluetooth para dos teléfonos. La implementación WebRTC/relay presente en otras partes del árbol no está integrada en este camino Android.

Para ofrecer sala por código y matchmaking WAN hacen falta señalización/rendezvous para intercambiar candidatos, ICE/STUN y, en redes restrictivas, TURN o un transporte de respaldo, además de autenticación, reglas de sala, versión/ROM compatible, sincronización de roster de 2/4 jugadores, reconexión y pruebas de jitter/pérdida. No se simula esa capacidad con un botón que en realidad no conecta.

### 5. Renderizado, Vulkan y fluidez

La ruta Android de esta fuente excluye `gfx_vulkan.c` y fija `MDKR_RENDERER=gl`; no es un motor Vulkan nativo operativo. V4.4 conserva OpenGL ES como ruta predeterminada de compatibilidad, y Super Lite aplica una escala interna menor y desactiva opciones costosas ya expuestas por el motor. No se añadió ANGLE/Vulkan como dependencia obligatoria: la documentación de Android indica que ANGLE puede ejecutar OpenGL ES sobre Vulkan, pero es una capa opcional en Android 15+, no una garantía universal.

El renderizado es local en cada teléfono; en el transporte directo de dos teléfonos no existe un servidor autoritativo de renderizado. No se puede garantizar “sin lag” sin medir el juego con RTT, jitter, pérdida, orden de paquetes y carga de CPU/GPU reales.

## Firma y actualización V4.2

Una actualización in-place requiere el mismo `applicationId`, un certificado de firma compatible (o una rotación con prueba válida) y un `versionCode` superior o igual al instalado. El APK debug V4.3 aportado tiene certificado SHA-256:

`CD:0D:47:68:D3:7D:17:5F:47:FB:6D:6E:E8:51:15:E9:15:82:B3:F9:61:AE:58:3A:7E:C9:D0:63:20:A0:FA:5A`

El informe de auditoría heredado de V4.3 registra para un APK V4.2 de referencia otra huella:

`6A:AC:E3:81:76:D2:7C:F3:9C:78:72:4B:09:84:4A:61:2F:C7:5A:03:83:DA:04:A6:1F:4E:0A:64:74:64:02:39`

No se adjuntó aquí el keystore privado original V4.2. No es correcto inventar otra clave, ni inferir una firma igual a partir de que ambos certificados digan “Android Debug”. Por ello se incluye un wrapper de build V4.4 que acepta la clave original por variables de entorno, pero **no se ha producido ni se puede certificar un APK que actualice la instalación V4.2 sin desinstalar**. Antes de publicar, se debe comprobar la huella real del APK instalado/firmado oficialmente y usar el keystore autorizado.

## Validación y límites

El runner `python3 tools/android/check_revision.py` pasa pruebas C de vídeo, audio, mandos, salida Android y shader GLES; la tabla de personajes; pruebas host de importación/exportación de guardados; sintaxis Java; catálogo Android (395 comprobaciones); y siete pruebas del servicio de conexión.

No ejecutado: build CMake Android para `arm64-v8a` y `armeabi-v7a`, type-check Java contra el SDK Android, instalación de APK, prueba de cierre en ARM32/2 GB, prueba de selección P2P en dos dispositivos, benchmark de FPS/memoria o migración real con la firma de V4.2.

**Dictamen:** V4.4 queda entregada como fuente parcheada y documentada para revisión/compilación. No debe etiquetarse como release estable final hasta pasar build Android, firma autorizada, arranque real y carrera P2P de dos dispositivos.
