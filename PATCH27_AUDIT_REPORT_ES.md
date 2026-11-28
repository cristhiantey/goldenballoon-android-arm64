# Informe de auditoría — Golden Balloon V4.7.1 PATCH27

**Alcance:** ZIP fuente PATCH26 aportado, código de selección de ROM/perfil, límites de LUT, empaquetador Android, ruta de inicio de recursos, prueba del parser y APK debug aportado.

## Resumen ejecutivo

La auditoría confirma una deficiencia de diagnóstico y manejo de errores en `game/src/objects.c` y `platform/asset_swap.c`. Antes del parche el cargador emitía un error fatal genérico tras el descodificador y terminaba con `abort()`, sin identificar el predicado de la tabla que falló. PATCH27 hace que el parser nativo reporte el primer predicado fallido con contexto, acota lecturas de las tablas de recursos, conserva la verificación de huella completa y solicita la salida controlada del juego si el recurso no es válido.

**No se ha determinado la condición estructural exacta que ocurre con el recurso de una ROM US 1.0 real.** No se proporcionó una ROM US 1.0 completa y válida ni una extracción independiente del bloque `ASSET_MISC_MAGIC_CODES` que pudiera contrastarse con la huella de referencia. No se deben inventar índices, tamaños ni un layout alternativo. Por tanto, esta entrega no declara resuelto el arranque de US 1.0 y no reemplaza la prueba final de dispositivo.

## Hallazgos fundamentados

### 1. Punto de fallo y motivo de la falta de evidencia

- `game/src/objects.c`, función `allocate_object_pools()`: el camino llama a `decrypt_magic_codes()` y después a `asset_swap_misc_magic_codes()`. La antigua interfaz solo devolvía éxito/fracaso y el llamador colapsaba todas las causas en un texto genérico seguido de `abort()`.
- `platform/asset_swap.c`: la tabla contiene un conteo, tres offsets por entrada y cadenas NUL. Las comprobaciones ya existentes podían fallar por tabla corta/vacía, bloque de índices truncado, primer offset incoherente, offset antes o después de los límites del recurso, o ausencia de NUL. La condición concreta no quedaba registrada.
- El comentario del validador documenta para `us.v80` 29 entradas, un bloque de índices de 176 bytes y primer offset 176. Eso sirve como invariante conocida de ese layout; no prueba que el layout de `us.v77` tenga que ser igual o distinto.
- `game/include/asset_enums.h` usa una enumeración compartida para los subrecursos; declarar `VERSION_us_v77` no crea por sí mismo índices enumerados específicos por revisión.
- En PATCH27 el parser mantiene los predicados de aceptación, entrega el primer error y sus datos y revierte swaps parciales cuando falla. El cargador valida límites contra tamaños reales, calcula bytes con `sizeof(s32)` y registra índice, rangos, longitudes, número de entradas, tamaño del bloque y primer offset de cadena.

### 2. Selección de perfiles y verificaciones conservadas

- `RomBuildInfo.java` asigna `us.v77` a `main_us10` y `us.v80` a `main`.
- `LegacyModManager.java` compara la imagen completa con las huellas de referencia; el identificador de cabecera por sí solo no basta. La huella normalizada de US 1.0 es SHA-1 `0cb115d8716dbbc2922fda38e533b9fe63bb9670`; la de US 1.1 es SHA-256 `7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf`.
- `platform/rom_validation.c` conserva la negativa ante un digest distinto. `platform/rom_id.c` define LUT de revisión distintas: US 1.0 `0x0ECB60..0x0ECC30` y final de ROM `0xAC9630`; US 1.1 `0x0ED0E0..0x0ED1B0` y final de ROM `0xB8CFD0`.
- CMake continúa clonando las fuentes del motor y sus propiedades de compilación para `mdkr64_us10`, con `VERSION_us_v77` y salida `libmain_us10.so`; `mdkr64` mantiene `VERSION_us_v80` y `libmain.so`. El empaquetador incluye ambos perfiles por las ABI configuradas.
- El APK previamente aportado se inspeccionó y contiene `libmain.so` y `libmain_us10.so` para `arm64-v8a` y `armeabi-v7a`. Esto solo confirma su empaquetado: no demuestra qué motor cargó en una sesión concreta ni valida el APK nuevo, que no se pudo construir aquí.
- Java registra la biblioteca que realmente solicita cargar. El motor registra en la ruta de validación el archivo, el perfil compilado, la revisión verificada, el veredicto de integridad y los límites LUT.

### 3. Manejo del fallo y aviso de versión

- Los errores de estructura en `allocate_object_pools()` producen un mensaje `[BOOT]` específico y llaman a `platform_request_exit(EXIT_FAILURE)`, en vez de cerrar el proceso mediante `abort()`. `thread3_main.c` comprueba la solicitud de salida tras la inicialización antes de continuar al bucle del juego. No se ha convertido una tabla inválida en tabla aceptada.
- También se acota el recorrido de los terminadores de `ASSET_OBJECT_HEADERS_TABLE`, `ASSET_MISC_TABLE` y se comprueban tamaño y alineamiento de la tabla de traducción.
- El distintivo de `GameActivity.java` permanece aproximadamente 1500 ms, se desvanece durante 250 ms y se retira; los datos técnicos permanecen en los registros.

## Qué no pudo demostrarse

1. No se pudo observar `condition=...` usando una imagen completa de DKR US 1.0 cuya huella pase la validación. Por eso no se atribuye el fallo a un índice erróneo, tamaño erróneo, endian incorrecto, descodificador incorrecto o layout distinto.
2. No hay ROM completa de juego en los archivos disponibles. El vídeo aportado muestra que no aparece una imagen del juego y que se vuelve al launcher, pero no muestra la tabla ni el primer predicado que falla.
3. El entorno no tiene `adb`, `gradle` ni variables/rutas configuradas de Android SDK/NDK; no se compiló un APK de PATCH27 y no se ejecutó en un dispositivo.
4. La regresión funcional de US 1.1 (renderizado, audio, controles y recursos) sigue pendiente en dispositivo real. La compatibilidad US 1.0 hasta la primera imagen también sigue pendiente.

## Siguiente paso reproducible que cierra la causa raíz

1. Compilar PATCH27 en un entorno configurado de Android SDK/NDK con las ABI distribuidas y verificar el APK recién creado con `tools/android/verify_apk.py`.
2. Usar de forma local una copia limpia legítima de US 1.0; el proyecto no incluye ni distribuye ROM comercial. Validar que su digest de imagen completa pasa y comprobar los logs `[BOOT] stage=rom-validation`, `magic-code resource` y `ASSET_MISC_MAGIC_CODES validation failed ... condition=...` o `... validated`.
3. Si falla, usar el primer predicado y las longitudes/offsets reportados para contrastar el layout con los metadatos/extracción de esa misma revisión y aplicar un mapeo específico solo si esa diferencia está demostrada.
4. Repetir con US 1.1, corroborando primera imagen, renderizador, audio, controles y recursos. Solo tras ambos arranques puede declararse resuelta la compatibilidad.

## Veredicto

PATCH27 es una entrega de código fuente con diagnósticos precisos, pruebas automatizadas locales y fallo de arranque manejado de forma controlada. **El fallo funcional de inicio de US 1.0 no está demostrado como corregido.** La causa exacta de la condición de la tabla y la prueba de imagen real siguen expresamente pendientes.
