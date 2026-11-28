# Golden Balloon V4.3 — compilación y validación Android

## Estado de esta entrega

Este paquete contiene el código fuente completo basado en la entrega V4.2, junto a cambios V4.3 y los informes de auditoría/pruebas. No se incluye un APK V4.3 porque en el entorno de trabajo no estaban instalados Android SDK, NDK, CMake de Android ni herramientas de firma, y no se pudo ejecutar una compilación Android real.

**Bloqueos conocidos para producción:** la pausa del multijugador P2P sigue siendo local, el comportamiento WAN/rollback no se verificó en dos dispositivos, la firma privada original de publicación no se proporcionó y el consumo de memoria no se midió en hardware real. No se deben presentar estos puntos como funciones corregidas.

## Requisitos de compilación

- Linux x86_64 (el instalador de SDK incluido está limitado explícitamente a esta plataforma).
- JDK compatible; el script fue diseñado para usar JDK 17. La compilación usa `javac --release 8` contra API Android, por lo que también hay que comprobar cualquier diferencia del entorno Java.
- Python 3.12+ con parches de seguridad de `tarfile` para extracción segura de SDL.
- Conexión para descargar dependencias y paquetes de Android durante la preparación inicial.
- SDK Android API 35, Build Tools 35.0.0, NDK `28.2.13676358` y CMake `3.22.1`; el script puede instalarlos en `.build-tools/android-sdk` si no se configura una ruta diferente.
- Espacio suficiente para el SDK/NDK, dependencias extraídas, objetos nativos y símbolos de ambas ABI.

Este proyecto conserva su empaquetador SDK-only `tools/android/build.py`; no usa Gradle/Maven y el árbol de V4.2 no contenía un `gradlew` utilizable. Por eso no se ha añadido un wrapper Gradle ficticio: el procedimiento reproducible usa CMake, `aapt2`, D8, `zipalign` y `apksigner` del SDK.

## Compilación debug multi-ABI

Desde la raíz del proyecto:

```bash
chmod +x tools/android/build_v43.sh
GB_BUILD_JOBS=2 GB_ANDROID_ABIS='arm64-v8a,armeabi-v7a' \
  tools/android/build_v43.sh
```

El script define `GB_VERSION_CODE=40300` y `GB_VERSION_NAME=V4.3` de manera predeterminada y valida que el código de versión sea mayor que 40200. El APK debug se firma con una clave debug local que **no se incluye en este ZIP**.

Para compilar solo una ABI:

```bash
GB_ANDROID_ABIS='armeabi-v7a' tools/android/build_v43.sh
GB_ANDROID_ABIS='arm64-v8a' tools/android/build_v43.sh
```

Los resultados van en `out/`. Después de compilar, comprueba el APK multi-ABI con:

```bash
python3 tools/android/verify_apk.py out/GoldenBalloon-Android-multiabi-debug.apk
```

El nombre de archivo puede variar si se compila una sola ABI; pasa el nombre generado al verificador.

## Recompilación en Replit / Linux

Usa un workspace Linux x86_64 persistente. En Replit, la instalación del SDK/NDK puede no estar permitida o superar las cuotas de almacenamiento/tiempo del workspace; en ese caso configura un SDK que ya exista mediante `ANDROID_HOME` o `ANDROID_SDK_ROOT`, o usa una máquina Linux x86_64 con los componentes requeridos. Verifica la presencia de:

```bash
java -version
python3 --version
"${ANDROID_HOME:-${ANDROID_SDK_ROOT:-.build-tools/android-sdk}}/ndk/28.2.13676358/build/cmake/android.toolchain.cmake"
"${ANDROID_HOME:-${ANDROID_SDK_ROOT:-.build-tools/android-sdk}}/platforms/android-35/android.jar"
"${ANDROID_HOME:-${ANDROID_SDK_ROOT:-.build-tools/android-sdk}}/build-tools/35.0.0/aapt2"
```

Si el workspace no proporciona SDK/NDK ni permite descargas, la compilación se detendrá con un error explícito; no se construye un APK falso ni se simula un compilado nativo.

## Compilación de publicación y firma

**No generes otra clave para sustituir la clave original.** Obtén de forma autorizada el keystore usado para firmar el APK que ya está instalado por los usuarios y configúralo como secretos del entorno, no como texto en el repositorio:

```bash
export GB_RELEASE_BUILD=1
export GB_SIGNING_KEYSTORE='/ruta/segura/clave-publicacion-original.jks'
export GB_SIGNING_ALIAS='alias-original'
export GB_SIGNING_STORE_PASSWORD='(inyectado desde un gestor de secretos)'
# Solo si la contraseña de la clave privada no es igual a la del almacén:
export GB_SIGNING_KEY_PASSWORD='(inyectado desde un gestor de secretos)'
tools/android/build_v43.sh
```

No escribas contraseñas en scripts ni las subas al repositorio. La compilación de release se bloquea si falta el keystore o el alias/contraseña del almacén. Este chequeo evita una firma accidental distinta, pero no puede demostrar por sí mismo que el keystore proporcionado sea el original: compara la huella del certificado resultante con la de la release autorizada antes de distribuir.

## Pruebas disponibles

Las pruebas reproducibles y su estado real están en `INFORME_PRUEBAS_V4_3.md`. Para ejecutar verificaciones estáticas:

```bash
python3 tests/test_v43_android_contracts.py
python3 -m py_compile tools/android/build.py tools/android/package_sdk.py tools/android/verify_apk.py
```

La inspección de sintaxis Java no sustituye una compilación contra Android SDK ni una ejecución en teléfono. Las pruebas de pausa P2P, selección visual de personaje, latencia/pérdida, memoria, actualización sobre V4.2 y guardados del juego requieren SDK/NDK, dos clientes y/o dispositivos reales, y claves originales cuando se pruebe actualización firmada.
