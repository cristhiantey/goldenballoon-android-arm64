# Golden Balloon Android V3 — ARMv7 Compatibility Patch

Estado: código parcheado y APK universal compilado y verificado estructuralmente. **Pendiente de prueba física en PowerVR GE8320 y de regresión en ARM64. No se afirma que el cierre reportado esté resuelto.**

## Base conservada

Se trabajó sobre `GoldenBalloon-Android-Adaptive-v5-fuentes.zip`, versión disponible más reciente de las fuentes Adaptive asociadas por nombre al APK adjunto. No se sustituyó por una revisión anterior para cambiarle el nombre a V3. El nombre interno de esta entrega es `V3 Patch`, versionCode 6. La correspondencia exacta entre las fuentes recibidas y la compilación original del APK no puede probarse sin su trazabilidad de build.

Se conservaron Fast3D, lógica de juego, interfaz Adaptive/V3, iconos, engranaje, FPS, controles táctiles, ocultamiento al conectar mando, vibración del mando, importación de ROM, guardados y opciones existentes. El manifest conserva `android:process=":game"`. El ZIP se construyó conservando todos los archivos de la fuente recibida y sustituyendo exclusivamente los modificados. No contiene ROM, assets extraídos, SDK, claves privadas ni directorios de compilación.

## Causa del cierre: no determinada en el dispositivo

La captura describe un cierre pero no contiene Logcat, señal, backtrace ni última etapa. Encontré y corregí estos defectos/riesgos concretos:

1. **Fallback incompleto de EGL.** El código abandonaba el inicio si `SDL_CreateWindow` fallaba; solo reintentaba versiones al fallar `SDL_GL_CreateContext`. SDL Android crea la EGLSurface dentro de la creación de ventana. Ahora se reintenta la transacción ventana + contexto para GLES 3.2, 3.1 y 3.0, con profundidad 24 y alternativa 16 por versión, limpiando cada intento fallido. Se comprueba la versión realmente obtenida y se rechaza un contexto inferior a ES3. Esto corrige una ruta de salida comprobable en el código; no demuestra que fuera la ruta del teléfono reportado. [Contrato SDL2](https://wiki.libsdl.org/SDL2/SDL_GL_SetAttribute).
2. **JNI tras fallo de carga.** `GameActivity.onCreate/onResume` podía continuar llamando JNI aun cuando SDL marcaba `mBrokenLibraries`. Ahora se evita esa continuación y se registra la excepción de carga completa. El diálogo de error sigue a cargo de SDL.
3. **Sobre-alineación ARMv7.** Para una arena de 16 MiB, el código exigía alineación de 256 MiB para mantenerla fuera de los tokens N64. Esto puede aumentar la presión sobre el espacio virtual de un proceso de 32 bits. Android ARMv7 intenta primero la alineación del tamaño de la arena, comprueba la dirección real y conserva la alternativa original si cae en el rango reservado. La ruta ARM64 permanece igual. Se registran reserva, dirección y fallo antes del `abort` existente. No se ha demostrado un fallo de asignación en el teléfono.

El APK original ya tenía las seis bibliotecas correctas: no había bibliotecas ARM64 disfrazadas de ARMv7. Su verificador ya separaba ELF32 de la exigencia de alineación ELF64. Los shaders originales usaban GLSL ES 300, no se encontró un `#version 320 es` obligatorio como causa original.

## Renderer y diagnóstico

- Registro del proceso, ABI, CPU/hardware Android, bibliotecas cargadas y excepciones JNI; SDL inicializado; solicitud EGL y error de cada intento; GLES obtenido, GL_VENDOR, GL_RENDERER, GL_VERSION y GLSL_VERSION.
- Versiones de shader seleccionadas a partir del contexto real: ES 3.0 → 300 es; 3.1 → 310 es; 3.2 → 320 es. Se aplica a shaders del juego, filtros y sombras en los tres puntos de envío de fuentes.
- PowerVR/Imagination detectado mediante las cadenas GL reales. Antes de crear recursos, se aplica la transacción de configuración existente con MSAA=0 y RenderScale=1.0; se registra su resultado. Las opciones siguen disponibles posteriormente. No se bloquea la edición del usuario.
- Se conservan comprobaciones de extensiones, framebuffer y formatos ES3 del backend existente; profundidad de ventana 24/16 y formatos de profundidad de escena existentes. Se añaden eventos de creación/estado de framebuffer y diagnóstico de enlace de sombras; se inicializan buffers de errores de shaders.
- Registro de ROM, validación, Fast3D, renderer, arena y entrada al bucle. El orden refleja el código real: la ROM se valida antes de SDL.
- Las etapas nativas nuevas se escriben tanto en `session.log` como en Logcat. Los errores detallados existentes de shaders también quedan en `session.log`. El launcher ya puede exportar `session.log` y `session-previous.log`.
- No se instalan manejadores de señales ni se modifica debuggerd. SIGSEGV/SIGBUS/SIGILL/SIGABRT y backtraces deben recogerse mediante Logcat/bugreport del sistema.

## ARMv7 y NEON: alcance comprobado

La fuente recompila como ELF32 ARM. Se revisaron los adaptadores de punteros y layouts; `uintptr_t` ya está utilizado en la arena y los tokens nativos, con ramas ILP32/LP64 y aserciones de layouts de ROM. No se sustituyeron indiscriminadamente los enteros de 64 bits usados para hashes, contadores o aritmética amplia.

El proyecto ARMv7 y sus dependencias compiladas reciben `-mfpu=vfpv3-d16`; SDL desactiva los blitters ensamblados ARMNEON. El objeto de la arena verificado declara VFPv3-D16 sin atributo Advanced SIMD. SDL conserva sus rutas escalares y detección de capacidades, y el inicio registra `SDL_HasNEON()`.

**Limitación:** el NDK 28 rechaza `ANDROID_ARM_NEON=FALSE` global; el primer intento fallido está conservado en el log. Se utiliza la opción de compilación por módulos. Las bibliotecas finales aún declaran NEON en los atributos ELF por objetos/dependencias del runtime; esto por sí solo no demuestra ejecución incondicional ni ausencia de SIGILL. **No se certifica compatibilidad de todo el APK con CPUs sin NEON.** No se ha hecho una auditoría instrucción por instrucción de libc++/compiler-rt. El soporte máximo para equipos antiguos sin NEON requeriría una cadena de herramientas/runtime apropiada y prueba específica. [Documentación NDK sobre NEON y compilación por módulos](https://developer.android.com/ndk/guides/cpu-arm-neon).

## Compilación y verificaciones

| Comprobación | Resultado |
|---|---|
| NDK 28.2.13676358, SDK API 35, CMake 3.22.1 | Instalados y utilizados |
| ARM64 | Compilación y enlace reales, ELF64 AArch64 |
| ARMv7 | Compilación y enlace reales, ELF32 ARM |
| Bibliotecas en cada ABI | libmain.so, libSDL2.so, libc++_shared.so |
| LOAD de ELF64 | >=16 KiB |
| ELF32 | No se exige alineación ELF64 de 16 KiB |
| zipalign | Correcto, incluidas bibliotecas de páginas de 16 KiB |
| Firma APK | Verificada, firma de depuración |
| Manifest | versionCode 6, V3 Patch, minSdk 26, targetSdk 35 |
| Symbols | Build ID coincide para las seis bibliotecas |
| Debug info de main/SDL2 | Presente para ambas ABI |
| Prueba de fallback | Cinco escenarios simulados aprobados |
| PowerVR físico / ARM64 físico | No disponibles; no ejecutados |

La prueba ejecuta la función de producción de arranque SDL con respuestas simuladas: éxito ES3.2, fallo de ventana, fallos de contexto hasta ES3.0, fallo total y contexto ES2 inesperado. Comprueba limpieza y aplicación del perfil PowerVR. No sustituye pruebas de EGL, shaders ni juego sobre hardware real.

El Symbols ZIP incluye main y SDL2 sin retirar información de depuración, y el libc++ suministrado por el NDK; no se inventa información de depuración que el NDK no suministra.

Para recompilar desde la fuente:

```bash
python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 2
```

Si el SDK ya está instalado, usar `--sdk /ruta/al/sdk` y omitir `--install-sdk`. El build no requiere Gradle.

## Instalación y firma

Este APK es de diagnóstico. Su certificado SHA-256 es `7ee3cb52b24e51ced073c94bffdcf349963f4d167a6a004e321d9aa61ffbae8c`; el adjunto usa `7befbd09972310febf999e892809cfafec4ad27f882380ec88114099983de18b`.

**No puede actualizar directamente la instalación firmada con el certificado anterior.** Para actualizar conservando los datos privados debe firmarse con la clave original. No desinstales tu versión actual sin exportar/verificar una copia de guardados y configuraciones. Las claves privadas no se incluyen en la fuente. La lógica de guardados permanece intacta, pero desinstalar Android puede borrar los datos privados.

## Logcat si vuelve a fallar

Con depuración USB habilitada y ADB autorizado en el teléfono, inicia la captura en un ordenador antes de abrir el juego:

```bash
adb devices
adb logcat -b all -v threadtime > goldenballoon-logcat.txt
```

Abre el launcher, pulsa Jugar, reproduce el fallo y termina la captura con Ctrl+C. No filtres por PID: el launcher, `:game` y debuggerd tienen procesos distintos. Antes de abrir el juego otra vez, exporta el diagnóstico desde el launcher. En este APK de depuración también puedes obtenerlo así:

```bash
adb shell run-as org.goldenballoon.mobile cat files/session.log > goldenballoon-session.log
adb shell run-as org.goldenballoon.mobile cat files/session-previous.log > goldenballoon-session-previous.log
adb shell getprop ro.product.cpu.abilist > goldenballoon-abis.txt
adb shell getprop ro.product.model > goldenballoon-modelo.txt
adb shell getprop ro.build.version.release > goldenballoon-android.txt
adb bugreport goldenballoon-bugreport.zip
```

`session-previous.log` puede no existir tras el primer inicio. La exportación del launcher sirve si `run-as` no está permitido en otra compilación. Revisa el bugreport antes de compartirlo porque puede incluir datos del teléfono ajenos al juego.

Para simbolizar, extrae el Symbols ZIP y usa la ABI indicada por el backtrace:

```bash
/ruta/al/ndk/ndk-stack -sym /ruta/symbols/armeabi-v7a -dump goldenballoon-logcat.txt
```

Envía Logcat, registro de sesión, modelo, versión Android, ABI utilizada y una descripción de la última pantalla. Una llamada de asignación, EGL o shader fallida debe contrastarse con estos datos antes de declarar una causa exacta.

## Archivos modificados

- `android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java`
- `cmake/android.cmake`
- `game/src/thread3_main.c`
- `platform/android/android_bridge.c`
- `platform/fast3d/gfx_opengl.c`
- `platform/main_pc.c`
- `platform/platform_sdl_min.c`
- `platform/stubs_dkr.c`
- `tools/android/package_sdk.py`

Añadidos:

- `platform/android/android_diagnostics.h`
- `tools/android/test_v3_egl_fallback.py`
- `V3_PATCH.md` (este informe).
