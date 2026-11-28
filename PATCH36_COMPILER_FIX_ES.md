# Golden Balloon V4.7.1 PATCH36 — corrección de compilación XDelta

## Error reportado

`legacy_delta_jni.c:139:23: error: use of undeclared identifier 'XD3_NOSPACE'`

## Causa raíz

La fuente fija Xdelta3 3.2.0 en `cmake/gb_legacy_delta.cmake`. Esa API no declara `XD3_NOSPACE`. El helper `xd3_decode_memory()` devuelve el código POSIX `ENOSPC` cuando el buffer de salida indicado por el llamador no tiene capacidad suficiente. `legacy_delta_jni.c` ya incluye `<errno.h>`.

## Corrección

- Se sustituyeron las tres referencias a `XD3_NOSPACE` por `ENOSPC`: crecimiento/reintento, clasificación simbólica y diagnóstico del límite máximo.
- Se mantiene el crecimiento progresivo de 12 MiB hasta 64 MiB; el decoder vuelve a ejecutarse desde el principio con el buffer ampliado, sin reutilizar una salida parcial.
- Se actualizaron las pruebas PATCH16/PATCH17/PATCH36 y se añadió una regresión específica para el contrato de la API Xdelta3 3.2.0.
- No se modificó ninguna firma JNI ni la declaración Java de `LegacyDelta.nativeApplyXdelta`.

## Verificación ejecutada en este entorno

- Pruebas específicas de XDelta: aprobadas.
- Suite automatizada del proyecto: se ejecuta por separado y sus resultados se registran en `PATCH36_COMPILER_TEST_RESULTS.txt`.
- Compilación sintáctica C del puente JNI con un header de contrato que refleja la API pública Xdelta3: registrada en resultados.
- Compilación Java de `LegacyDelta.java` y generación de header JNI: registrada en resultados.

## Limitación

Este entorno no contiene Android SDK/NDK (`android.jar`, NDK 28.2.13676358, CMake SDK 3.22.1) y no tiene acceso de red para que `build.py --prepare` descargue los sources fijados. Por ello no se afirma que se haya producido un `.so` ARM64 o un APK Android. El error concreto `XD3_NOSPACE` queda corregido conforme a la API real.
