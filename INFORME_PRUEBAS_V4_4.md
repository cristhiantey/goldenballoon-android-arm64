# Informe de pruebas — Golden Balloon V4.4

**Fecha:** 23 de octubre de 2026. Los resultados distinguen pruebas host de pruebas Android reales.

## Ejecutadas y aprobadas

| Prueba | Resultado | Qué comprueba |
|---|---|---|
| `python3 tests/test_v44_android_contracts.py` | PASS | Contratos estáticos de ruta GLES, perfiles, log fresco por sesión, diagnóstico, restauración de preferencias, ausencia de menú público, mapa de personajes y versionado V4.4. |
| `python3 tools/android/check_revision.py` | PASS | Compila/ejecuta pruebas host C de configuración de vídeo, volumen de audio, pad router, salida Android y shader GLES. |
| Tabla de personajes | PASS | Ida y vuelta de los diez IDs catálogo↔enum de motor y tratamiento de IDs inválidos. No prueba toda la carrera en Android. |
| Pruebas `SaveDataManagerHostTest` | PASS | Importar/exportar ZIP, límites de entrada/tamaño, protección contra traversal y recuperación de operaciones interrumpidas. |
| Java syntax check | PASS | Análisis sintáctico de fuentes Java, no type-check de Android SDK. |
| Catálogo de Ajustes Android | PASS | 395 comprobaciones de esquema/opciones. |
| Servicio de conexión | PASS | Siete pruebas de autenticación, desconexión, reutilización de slots, tamaño/orden de paquetes y TLS. No acredita el gameplay WAN. |
| APK debug entregado | Inspección de certificado | `keytool` pudo leer el certificado de debug; no es el APK V4.4 ni demuestra continuidad de firma con V4.2. |

## No ejecutadas

- Compilación completa Android/NDK y empaquetado de APK.
- Test de instalación y actualización in-place con firma de V4.2.
- Prueba física del cierre a 2 segundos en ARM32 con 2 GB.
- Crash Java/nativo controlado y validación de `ApplicationExitInfo` en dispositivo.
- Verificación real de envío del ZIP a Telegram.
- Selección de personajes, carrera, desconexión y latencia en dos teléfonos.
- Sala global por código, matchmaking 2/4 y benchmark de red; no están implementados en esta ruta Android.
- Benchmark de FPS, memoria máxima, temperatura y batería en dispositivos modestos.

## Comandos reproducibles

Desde la raíz de las fuentes:

```bash
python3 tests/test_v44_android_contracts.py
python3 tools/android/check_revision.py
python3 -m py_compile tools/android/build.py tools/android/package_sdk.py tools/android/verify_apk.py tools/android/check_revision.py tests/test_v44_android_contracts.py
```

Para crear un APK, el entorno debe tener el Android SDK, NDK y herramientas exactas descritas en `tools/android/build.py`. Para la build de publicación se deben proporcionar las credenciales de la clave autorizada a través de las variables `GB_SIGNING_KEYSTORE`, `GB_SIGNING_ALIAS` y `GB_SIGNING_STORE_PASSWORD`; nunca se incluye una clave privada en el ZIP fuente.
