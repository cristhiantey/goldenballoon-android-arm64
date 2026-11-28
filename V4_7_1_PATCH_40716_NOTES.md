# Golden Balloon V4.7.1 · PATCH 40716

## Cambios de esta revisión
- Incremento de versión Android a `versionCode=40716`, `versionName=V4.7.1`; paquete `org.goldenballoon.mobile` sin cambios. La firma de publicación sigue requiriendo el keystore original autorizado.
- La tarjeta de cada elemento de la tienda muestra su propio estado y barra de progreso durante descarga, verificación e importación, además del resumen general. La barra se vincula al elemento activo y no se presenta como terminada hasta completar la operación.
- El error del decoder XDelta ahora incluye el código interno y los bytes de salida, con una indicación más accionable. No se rebaja la validación de ROM US 1.1, el SHA-256 de la base ni la comprobación de salida; no se puede convertir un parche incompatible en compatible desactivando esas protecciones.
- Se mantiene el protocolo de salas privadas con código reservado por el servidor de señalización y la selección de aforo existente. No se fabrica un código local cuando no hay señalización, porque ese código no sería resoluble por el otro dispositivo.

## Límite importante de XDelta
El error mostrado no demuestra por sí solo que la ROM base sea incorrecta. También puede significar que el parche publicado está truncado, utiliza una cadena de parches anterior o no es un VCDIFF compatible con el decoder integrado. La versión informa más datos para distinguirlo, pero no puede reparar el contenido de un parche defectuoso ni inferir una cadena no publicada. Se conserva intacto `game.rom` y la salida solo se activa tras validación.

## Compilación
```bash
GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a GB_VERSION_CODE=40716 GB_VERSION_NAME=V4.7.1 ./tools/android/build_v47.sh
```
Requiere SDK/NDK Android instalados. Para una versión firmada se necesita el keystore original. Este paquete contiene código fuente; no afirma que se haya generado un APK firmado o probado en dispositivos reales.

## Validación realizada en este entorno
- `python -m pytest -q tests`: 27 pruebas pasaron.
- `bash -n tools/android/build_v47.sh`: sintaxis del wrapper correcta.
- No se ejecutó compilación Android real ni prueba P2P entre dispositivos en este entorno; los cambios de UI deben verificarse en emulador/dispositivo con SDK/NDK y un servicio público de señalización configurado.
