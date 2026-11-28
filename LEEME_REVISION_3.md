# Golden Balloon Android — revisión 3 multi-ABI experimental

Esta revisión trabaja sobre el port existente y conserva la lógica original del
juego, sus créditos y sus restricciones de ROM. No incluye ROM, música,
texturas ni assets extraídos: el jugador debe importar su copia legal desde la
pantalla inicial.

## Cambios de esta revisión

- APK multi-ABI predeterminado para `arm64-v8a` y `armeabi-v7a`.
- Compilación de una sola ABI mediante `--abis arm64-v8a` o
  `--abis armeabi-v7a`.
- Menú Android con controles visuales más consistentes, iconos de engranaje,
  FPS y mando, y tema de colores configurable por fondo, tarjetas, texto,
  acento, texto secundario e iconos.
- Opciones del motor ordenadas alfabéticamente dentro de cada sección.
- Detección de mandos USB/Bluetooth mediante los dispositivos de entrada de
  Android. Se muestra un mando dibujado y el nombre del dispositivo; por
  defecto los botones táctiles se ocultan mientras hay un mando conectado.
- Perfiles de HUD táctil editables, guardables y cargables. Formatos admitidos:
  `.gbhud.json` (nativo), `.json` con `controls` o `layout`, y `.hud` como
  arreglo JSON antiguo de 22 coordenadas normalizadas.
- Validación estricta de perfiles HUD: tamaño máximo 128 KiB, diez controles,
  palanca obligatoria y coordenadas entre 0 y 1.

## Compilación en Google Colab

Usa el cuaderno externo `GoldenBalloon_Android_Colab_Compiler.ipynb`; deliberadamente no se incluye ningún `.ipynb` dentro del ZIP de fuentes. Sube este ZIP desde la interfaz del cuaderno. La salida predeterminada es:

```text
out/GoldenBalloon-Android-multiabi-debug.apk
out/GoldenBalloon-Android-multiabi-symbols.zip
```

El compilador instala JDK 17, Android API 35, Build Tools 35.0.0, NDK
28.2.13676358 y CMake 3.22.1. Requiere Internet en la primera ejecución. La interfaz está fijada a `arm64-v8a,armeabi-v7a` y `--jobs 2` para reducir variaciones entre ejecuciones.

La compilación correcta no certifica que cada GPU, controlador OpenGL ES,
teléfono o ROM funcione. Debe probarse el APK en el dispositivo objetivo.
