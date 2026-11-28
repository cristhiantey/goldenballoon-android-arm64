# Informe de auditoría — PATCH32

## Resultado principal

Se encontró y corrigió un desacuerdo entre el manejo de la caché de modelos del motor Android nativo y el código retail US v1.0. En el código retail de referencia, `gModelCacheCount` avanza al reservar un slot en todas las revisiones. En PATCH29, el incremento estaba limitado por `VERSION >= VERSION_79`, por lo que v77 no actualizaba el contador de nuevas entradas. El manejo de rollback también estaba condicionado a esa versión.

El segundo defecto confirmado era una guardia incompleta de `model_instance_init`: se detectaba `NULL`, pero no se retornaba antes de leer `model->numberOfAnimations`. También se revisó la carga de animaciones: sus índices, offsets comprimidos, tamaños descomprimidos y resultados de DMA/inflación no tenían un contrato de rechazo uniforme antes de leer la primera palabra de la animación.

## Archivos cambiados

- `game/src/object_models.c` — reserva y rollback de caché para ambas revisiones, slots vacíos durante carga, verificaciones de contadores/índices, retorno seguro al recibir un modelo nulo, límites de modelos/animaciones y limpieza de cargas parciales.
- `game/src/gzip.c` — un fallo al leer la cabecera comprimida retorna tamaño cero, no el tamaño residual del último recurso leído.
- `tools/android/build_v47.sh` — código incremental 40732 y nombre PATCH32; paquete y firma original se mantienen como requisitos externos.
- `tools/android/package_sdk.py` — valor por defecto y umbral de versionCode 40732.
- `tools/android/test_v40_native_multiplayer.py` — expectativa del versionCode actualizada.
- `tools/android/test_patch32_v77_model_cache.py` — nueva suite de contratos estáticos de regresión.
- `PATCH_HISTORY.md` y notas PATCH32 — documentación de origen, cambios y límites de verificación.

## No alterado

- Código de launcher Java y manifiesto del paquete.
- Selección/fingerprint de ROM y tablas LUT v77/v80.
- Tablas `ASSET_MISC_MAGIC_CODES` corregidas en PATCH28.
- Código del motor US 1.1 más allá de la ruta compartida de caché, que conserva la misma secuencia de éxito y fallo del loader.
- Sistemas de mods, multijugador, audio, gráficos, perfiles y recursos.

## Evaluación de riesgo

La ruta corregida se ejecuta al cargar y liberar modelos durante escenas y carreras. Su impacto está limitado a la contabilidad de slots y a fallos de carga; no cambia el contenido de modelos ni sus IDs. El guard de puntero nulo hace que un error de carga se propague como fallo controlado en vez de desreferenciar memoria nula.

La referencia DKR-R confirma que esta clase de fallo existió en v77 y aporta una estrategia análoga de recuperación de slots. La causa exacta de la sesión del usuario no está acreditada porque los reportes adjuntos son de versiones anteriores y no incluyen un tombstone de PATCH29/US 1.0.

## Validación

El informe de pruebas PATCH32 enumera exactamente las verificaciones realizadas. No se ha compilado ni ejecutado el motor. La prueba final pendiente es una sesión real US 1.0 que complete la carga de escena, spawn inicial, carrera sostenida, cambio de pista y salida al menú en Android.


### Integridad de inicialización y reservas anidadas
La búsqueda del terminador de la tabla de modelos ahora queda limitada por `asset_table_size()`. Se verifican los tamaños de las tablas de IDs y offsets de animación antes de permitir cargas. La reversión de slots distingue entre una reserva final y un hueco anterior a un slot vivo creado por una carga anidada, evitando reducir indebidamente el high-water count. También se comprueba que el buffer compartido del encabezado gzip exista antes de solicitar la lectura del header.

La ruta de cache hit también descarta marcadores `-1`/`0` y punteros reconstruidos como nulos antes de crear la instancia. `free_3d_model()` libera únicamente la instancia si su modelo asociado es nulo, evitando otra desreferencia fatal.
