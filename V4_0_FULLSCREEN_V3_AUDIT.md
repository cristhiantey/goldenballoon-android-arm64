# Golden Balloon V4.0 — auditoría de pantalla completa V3.0 → V3.1.1

## Referencia verificada

El APK base usado como V3.0 es `GoldenBalloon-Android-Adaptive-v5.apk` y su SHA-256 es:

`b8d9a8bcf077e79b1e7b1d7da7edb7d441ee55d40c2269e3f6226252e9daad37`

Ese hash coincide exactamente con `GoldenBalloon-Android-V3.apk` publicado en el release `v0.3.0-android-experimental`.

## Regresión encontrada

V3.0 no cambia manualmente el tamaño físico del `SurfaceView`. Mantiene el comportamiento SDL/Android normal y solo aplica la preferencia de fullscreen mediante `setSystemUiVisibility(...)`.

V3.1.1 añadió, para perfiles de compatibilidad, un `SurfaceHolder.setFixedSize(...)` que limita el lado mayor del buffer a 960 px o 640 px. En dispositivos donde el compositor/SDL no vuelve a escalar ese buffer exactamente al tamaño visual, el resultado es una carrera dibujada como una imagen pequeña dentro de la pantalla.

## Corrección aplicada a V4.0

- Se prohíbe reducir el buffer físico del `SurfaceView`.
- `SurfaceHolder.setSizeFromLayout()` restaura siempre el tamaño decidido por el layout Android.
- Se reafirma esa política al crear y reanudar la actividad, recuperar foco, cambiar orientación/configuración y alternar fullscreen/insets.
- El perfil automático calcula la salida a partir del contenedor Android, no de un buffer potencialmente anómalo.
- Los perfiles de compatibilidad reducen solo la resolución interna mediante `Video.RenderScale` (0.5x/0.75x cuando corresponde), sin reducir la superficie SDL.
- Se conserva el comportamiento fullscreen de V3.0 y la adaptación automática sin estirar.

## Validación realizada

`tools/android/test_v40_fullscreen_surface.py`:

`PASS: V4 keeps the V3.0 full-layout SurfaceView contract; compatibility scaling is internal only.`

Prueba nativa de escala Android:

`PASS: Android internal resolution 0.5x/0.75x without changing output dimensions.`

Prueba nativa de adaptación de pantalla:

`PASS: automatic fit, 4:3 safe region, fixed letterboxing and old stretch preference across five screen sizes.`

Tamaños ejercitados por esa prueba: 2400x1080, 1920x1080, 2560x1600, 1080x2400 y 800x600.

## Límite de esta validación

La regresión y la corrección están verificadas a nivel de código y pruebas nativas. No se declara validación física universal: todavía conviene instalar el APK resultante en el teléfono del usuario que reproduce el fallo para confirmar su driver/compositor específico.
