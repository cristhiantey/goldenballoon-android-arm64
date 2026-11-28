# Golden Balloon para Android ARM y ARM64

**Actualización HUD adaptable, versión 1.8.2 / código 5:** consulta `CAMBIOS_ADAPTIVE_V5.md`.

**Actualización anterior naranja, versión 1.8.1 / código 4:** consulta `CAMBIOS_ORANGE_V4.md`. La interfaz, los mandos y el requisito GLES se actualizaron después de la revisión 3.

> Guía de la revisión 3 Android multi-ABI. El flujo soportado para esta entrega es el cuaderno externo de Google Colab. Usa Python 3.12+ para extraer SDL de forma segura.

Este paquete adapta el proyecto original del ZIP a Android. Compila el código C/C++ del juego a AArch64 con el NDK y lo integra en una aplicación Android con SDL2 y OpenGL ES 3.0. No ejecuta código MIPS de la ROM: conserva el juego nativo existente y obtiene de tu ROM los recursos gráficos, sonidos y niveles durante la ejecución.

**Estado:** port experimental con compilación y empaquetado verificados. Consulta `VALIDACION_ANDROID.md`. No se ha ejecutado una carrera en un teléfono: la compilación correcta no garantiza ausencia de pantallas negras, fallos de audio o cierres en un controlador concreto.

## Lo que incluye

- Código original del juego, licencias y documentación, con cambios acotados en la plataforma y el renderer.
- App `org.goldenballoon.mobile`, nombre Golden Balloon e icono del proyecto.
- Arquitecturas `arm64-v8a` y `armeabi-v7a`, Android 8.0/API 26 o superior, OpenGL ES 3.0. El APK multi-ABI incluye ambas; también se puede compilar una sola con `--abis`.
- Importación mediante el selector de documentos de Android, sin permisos generales de almacenamiento.
- Validación estricta de tamaño, orden de bytes, revisión, SHA-256 e índices de recursos; reutiliza el validador original.
- Controles multitáctiles: stick, A, B, Z, L, R, Start y cuatro botones C. Los mandos siguen pasando por SDL2.
- Juego horizontal con giro entre ambas orientaciones, pausa/audio de SDL al pasar a segundo plano y reinicio de proceso al volver a jugar.
- Partidas privadas persistentes y exportación ZIP. No hay interfaz de restauración de partidas en esta versión.
- Pantalla inicial con límites de presentación de 30, 60 o 120. Esto es un límite, no una garantía de FPS. Mantiene la simulación original.
- Registro actual y anterior exportables para diagnosticar el arranque.
- La ruta soportada para esta entrega es SDK directo sin Gradle/Maven, ejecutada desde el cuaderno externo de Google Colab.
- El cuaderno de Google Colab **no forma parte del ZIP de código fuente**; se distribuye como archivo separado para evitar duplicados y versiones obsoletas dentro del proyecto.

No incluye ROM, recursos extraídos de ROM, conexión multijugador nativa, port iOS, emulador ni backend Vulkan/WebGPU para Android. ARM64 y ARMv7 son arquitecturas de CPU: el soporte de GPU depende además de OpenGL ES y su controlador.

## Compilar en Google Colab

Esta revisión se entrega con un cuaderno **externo** llamado `GoldenBalloon_Android_Colab_Compiler.ipynb`. El cuaderno no está incluido dentro del ZIP de fuentes. Es el flujo de compilación soportado para esta entrega.

1. Abre Google Colab y sube `GoldenBalloon_Android_Colab_Compiler.ipynb`.
2. Ejecuta su única celda de interfaz.
3. En la interfaz, sube el ZIP de código fuente limpio de esta revisión.
4. Pulsa **Compilar APK multi-ABI**. El flujo usa JDK 17, Android API 35, Build Tools 35.0.0, NDK 28.2.13676358 y CMake 3.22.1.
5. Descarga `GoldenBalloon-Android-multiabi-debug.apk`, el ZIP de símbolos y el log desde la propia interfaz.

La compilación está fijada a `arm64-v8a,armeabi-v7a`, Debug firmado y `--jobs 2`. No necesita ROM. El cuaderno valida que se está ejecutando dentro de Google Colab y no ofrece rutas Gradle, Windows, macOS, Docker, WSL ni GitHub Actions.

El comando interno que ejecuta el cuaderno es:

```bash
python3 tools/android/build.py --sdk-only --install-sdk \
  --sdk /content/goldenballoon-cache/android-sdk \
  --abis arm64-v8a,armeabi-v7a --jobs 2
```

`tools/android/build.py` sigue siendo la implementación interna reproducible del builder, pero en esta entrega el flujo soportado y documentado para el usuario es el cuaderno externo de Google Colab.

## ROM admitida y guardados

Usa una copia propia sin comprimir, de **12 MiB exactos (12 582 912 bytes)**. Acepta `.z64`, `.v64` y `.n64`: el motor normaliza el orden de bytes en memoria.

| Revisión | SHA-256 de la imagen normalizada |
|---|---|
| US 1.1 / `us.v80` | `7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf` |
| EU 1.1 / `pal.v80` | `584d59412b3a8c675f5569516a0406128028929e31544490a4dbc3ab16a038b9` |

La validación rechaza ROM modificada, dañada o de otra revisión. No se desactivaron estas comprobaciones para ocultar un fallo de arranque. Importar una ROM inválida conserva la ROM válida anterior.

Partidas: almacenamiento interno de la app, subcarpeta `saves`. Usa **Exportar partidas guardadas** antes de desinstalar o borrar datos. El compilador externo de Colab conserva la clave de depuración en `/content/goldenballoon-cache/build-tools/goldenballoon-debug.keystore` durante la sesión; no se incluye dentro del código fuente. Una firma de depuración sirve para pruebas, no es una publicación de producción.

## Diagnóstico si sigue apareciendo pantalla negra

1. Vuelve a la pantalla inicial y pulsa **Compartir registros**. Si se cerró el proceso, el lanzador permanece independiente.
2. Indica modelo exacto del teléfono, versión de Android, GPU, revisión de ROM y momento del fallo.
3. Con ADB, guarda también el informe del cierre nativo:

```bash
adb logcat -b crash -d > android-crash.txt
adb shell dumpsys package org.goldenballoon.mobile > package-info.txt
```

`session.log` contiene validación de ROM, versión del renderer, compilación de shaders y errores del motor. Android debuggerd captura las fallas nativas; no se instala el manejador de señales de escritorio. El ZIP de símbolos multi-ABI permite simbolizar las direcciones usando `ndk-stack` o `llvm-addr2line` del NDK. Un fallo anterior a `SDL_main` puede aparecer únicamente en Logcat.

No se fuerza un bucle infinito de reintentos gráficos ni se promete solucionar todas las pantallas negras sin medir el dispositivo.

## Cambios y comprobaciones

Consulta `VALIDACION_ANDROID.md` para los resultados y límites conocidos. Las dependencias de fuentes están en `third_party/archives`, con hashes fijados en `tools/android/build.py`. SDK/NDK, cachés de compilación y binarios temporales no se distribuyen dentro del ZIP de código.

Referencias técnicas: [SDL2 para Android](https://wiki.libsdl.org/SDL2/README-android), [soporte de páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes), [NDK con CMake](https://developer.android.com/ndk/guides/cmake), [OpenGL ES 3.0 / GLSL ES 3.00](https://registry.khronos.org/OpenGL/specs/es/3.2/GLSL_ES_Specification_3.20.pdf).
