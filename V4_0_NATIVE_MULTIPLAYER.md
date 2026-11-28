# Golden Balloon Android V4.0 — Multijugador nativo

Base: código fuente V3.2 suministrado por el usuario. V4.0 se aplica encima de V3.2; no reemplaza el sistema local existente.

## Menú principal
La pantalla de título conserva `START`, `OPTIONS` y muestra `MULTIJUGADOR` como tercera opción. Al entrar en `MULTIJUGADOR` se usa una interfaz renderizada por el propio juego, con sonidos/fuente del menú nativo.

## Modos
- **CPU**: conserva la ruta V3.2 para seleccionar rival CPU y jugar sin segundo teléfono.
- **LOCAL**: conserva `NativeRoom`, Wi‑Fi Direct y Bluetooth de V3.2. Crear/unirse a la sala se puede iniciar desde el menú nativo del juego.
- **ONLINE**: abre el selector de servidores y salas Golden V4.0.

## Servidores y latencia
El selector contiene presets públicos AemuPostoffice. Cada fila mide el endpoint de control y comprueba además que el puerto de relay esté disponible. La cifra mostrada como `NN ms` es la latencia de conexión TCP al endpoint de control; no es ICMP ping.

Color relativo dentro de la lista:
- verde: los valores más bajos;
- amarillo: latencia intermedia;
- rojo: los valores más altos o latencia muy elevada;
- OFFLINE: endpoint no compatible/no disponible durante la medición.

`R` vuelve a medir los servidores; `A` selecciona el servidor y abre las salas.

## Compatibilidad preservada
V4.0 mantiene los hooks de V3.2 en `joypad.c`, `thread3_main.c`, `android_native_match.c` y `NativeRoom.java`. El cliente Online alimenta los pads remotos por la misma ruta nativa de entrada en Android, sin sustituir el multiplayer local.

## Límite actual del motor
La capa de lobby puede representar hasta 6 miembros, pero el motor de carrera original sigue teniendo 4 puertos/controladores locales. V4.0 no debe anunciar seis humanos simultáneos en carrera hasta que esa arquitectura sea refactorizada.

## Compilar
El overlay debe copiarse encima del V3.2 exacto. Para un árbol completo/ligero, las dependencias pesadas de SDL2 y `third_party/archives` pueden descargarse durante el build:

`python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 2`

El build está estampado como `0.4.0`, `versionCode 10`, `Golden Balloon V4.0`.
