# Informe de pruebas — Golden Balloon V4.3

**Fecha:** 12 de octubre de 2026. Este informe distingue pruebas ejecutadas de verificaciones pendientes.

## Pruebas ejecutadas

| Prueba | Comando/inspección | Resultado | Alcance |
|---|---|---|---|
| Importación/exportación ZIP | `SaveDataManagerHostTest`, ejecutado desde `tools/android/check_revision.py` con stubs Android mínimos | PASS: import/export, traversal, ZIP vacío, límite 512 entradas, wrapper `saves/`, recuperación interrumpida y confirmada | Ejecuta la lógica Java real del gestor sobre filesystem host. No valida MediaStore ni los permisos Android reales |
| Contratos Android V4.3 | `python3 tests/test_v43_android_contracts.py` | PASS | Comprueba el contrato fuente de ruta GLES, perfiles, diagnóstico, guardados y ABIs; no es prueba de runtime |
| Suites host de vídeo/audio/control/salida/shader | `python3 tools/android/check_revision.py` | PASS: video_config, audio_volume, pad_router, android_output, GLES affine shader | Compiladas con `-Wall -Wextra -Werror` y ejecutadas en host |
| Sintaxis Java | Parte de `tools/android/check_revision.py` | PASS | Análisis sintáctico de los fuentes Java; sin type-check de Android SDK |
| Catálogo de ajustes Android | Parte de `tools/android/check_revision.py` | PASS: 395 comprobaciones de esquema/opción | El catálogo exportado se verificó con un validador C |
| Pruebas del servicio de conexión | Parte de `tools/android/check_revision.py` | PASS: 7 pruebas | Autenticación, disconnect/slots, paquetes inválidos o excesivos y TLS; no valida el P2P de la carrera en el dispositivo |
| Política de versiones/URLs | `ReleasePolicyTest` compilado y ejecutado con `javac/java` | PASS | Orden de releases, bloqueo de downgrade, URLs HTTPS y orígenes confiables |
| Tabla canónica de personajes | Incluida en `tools/android/check_revision.py` como prueba `online_character_map` | PASS: 10 IDs y passthrough de índices inválidos | Prueba la traducción de IDs, no las pantallas ni el arranque online completo de dos dispositivos |
| Detección de conversiones de direcciones | `python3 tests/check_address_domains.py` | PASS | Regresión de límites ya existente; no garantiza ausencia de todos los problemas ARM |
| Estructura del APK V4.2 | `python3 tools/android/verify_apk.py <APK V4.2>` | PASS para ELF32/ELF64 y alineación 16 KiB del ELF64 | Verifica el APK de referencia V4.2; **no** valida el APK nuevo |
| Auditoría de Android renderer | Revisar CMake Android, `android_bridge.c`, `DeviceProbe.java`, empaquetador | Cambio aplicado: el source list Android excluye `gfx_vulkan.c`, no define `MDKR_VULKAN_BACKEND`, ya no crea/empaca `libgbprobe.so`; bridge fija `MDKR_RENDERER=gl` | Revisión estática, aún no compilada |
| Perfiles launcher | Revisar `LauncherActivity.java` y `DeviceProbe.java` | Selector textual de tres perfiles, migración de preferencia heredada y args actualizados | Revisión estática, persistencia/UI pendiente en dispositivo |
| Importación de guardados | Revisar `SaveDataManager.java` | staging, máximo 512 entradas/64 MiB, rutas y duplicados, recuperación backup, validación post-commit presentes | Inspección de código; no se ejecutaron casos ZIP Android reales |
| Diagnóstico | Revisar `CrashDiagnostics.java` y llamadas en Activity | UUID, PID, etapa, memoria/PSS, excepciones Java, journal acotado, reporte en inicio siguiente | Inspección estática; falta provocar crash controlado y verificar Descargas en Android |
| Firma del APK de referencia | `keytool -printcert -jarfile <APK V4.2>` | Certificado `CN=Android Debug, O=Android, C=US`; SHA-256: `6A:AC:E3:81:76:D2:7C:F3:9C:78:72:4B:09:84:4A:61:2F:C7:5A:03:83:DA:04:A6:1F:4E:0A:64:74:64:02:39` | Identifica este APK debug, no la clave de release de la app pública |
| ABI en APK V4.2 | Listado ZIP de `lib/` | Incluye `arm64-v8a` y `armeabi-v7a`, con libmain/SDL2/libc++ | Inspección estructural de la versión de referencia, no prueba de V4.3 |

## Verificaciones reproducibles incluidas

Ejecutar desde la raíz del ZIP:

```bash
python3 tests/test_v43_android_contracts.py
python3 tools/android/check_revision.py
python3 -m py_compile tools/android/build.py tools/android/package_sdk.py tools/android/verify_apk.py tests/test_v43_android_contracts.py
mkdir -p /tmp/gb-v43-java-check
javac -d /tmp/gb-v43-java-check tests/android/JavaSyntaxCheck.java
mapfile -t JAVA_SOURCES < <(find android/app/src/main/java third_party/SDL2/android-project/app/src/main/java -name '*.java' -print)
java -cp /tmp/gb-v43-java-check JavaSyntaxCheck "${JAVA_SOURCES[@]}"
```

La sintaxis Java pasó mediante el runner ya existente `tools/android/check_revision.py`; no realiza type-check frente a android.jar. `python3 -m py_compile` también pasó para el builder, empaquetador, verificador APK y prueba estática nuevos.

## Intentos bloqueados por falta de herramienta

- `python3 tests/check_android_gles_driver.py` no pudo comenzar sus verificaciones: requiere la variable `ANDROID_NDK_HOME`, que no está configurada en el entorno. No se interpreta como fallo del código.

## No ejecutadas / pendientes

- Compilación CMake Android con NDK 28.2.13676358 para `arm64-v8a` y `armeabi-v7a`.
- Compilación/validación de manifiesto, APK, zipalign y firma V4.3.
- Instalación limpia y actualización in-place sobre V4.2 con certificado de publicación original.
- Iniciar ROM y cambiar orientación/segundo plano/volver al juego, incluido Redmi 9A.
- Pruebas de ZIP bueno, ZIP corrupto, rutas de traversal, ZIP grande, rollback por fallo de escritura, archivos reales de save anteriores y restore posterior.
- Forzar Java exception y muerte nativa, verificar reporte siguiente inicio/Descargas/no duplicados.
- Confirmar personaje en ambos clientes, pause consensus, host exit/client disconnect y reanudación.
- Medir retroceso bajo RTT/jitter/loss/reorder, comparar tick/posición/sequence y comprobar interpolación.
- Memoria del proceso bajo carga sostenida con escenas reproducibles; objetivo de 700 MiB no medido.

## Resultado honesto

No se generó ni se instaló un APK V4.3 porque faltaban SDK/NDK/CMake Android en el entorno. No hay resultado de runtime/benchmark ni de red que justifique declarar el multijugador corregido. La pausa P2P sigue local por el contrato de rollback del código existente. Las verificaciones anteriores y posteriores a empaquetar se deben completar antes de publicación.
