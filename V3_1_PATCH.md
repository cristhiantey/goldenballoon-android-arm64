# Golden Balloon Android V3.1 — ARMv7 Compatibility Patch

Esta entrega es un parche sobre la fuente V3 existente. Conserva la lógica del juego, Fast3D, SDL2, la interfaz, los controles táctiles, el mando, los guardados y la importación de ROM. No contiene ROM ni activos propietarios.

## Compilación reproducible

```bash
python3 tools/android/build.py --sdk-only --install-sdk \\
  --abis arm64-v8a,armeabi-v7a --jobs 2
```

La compilación usa NDK 28.2.13676358, API 35, CMake 3.22.1 y Android minSdk 26. El empaquetador acepta las dos ABI y escribe la arquitectura ELF correcta en cada carpeta. El APK de esta entrega usa la clave debug local del entorno de compilación; para una actualización sobre una instalación existente se debe compilar con la clave privada de firma original mediante `GB_SIGNING_KEYSTORE`, `GB_SIGNING_ALIAS` y las variables de contraseña descritas en `tools/android/package_sdk.py`.

## Cambios V3.1

- Preflight aislado en el proceso `:probe`: ABI, memoria, CPU, EGL/GLES 3.2→3.1→3.0, shaders, FBO, vendor, renderer, versión y GLSL.
- El juego continúa en `:game`; un fallo nativo no termina el launcher.
- Overlay de arranque con etapas, porcentaje y último estado persistido en `files/boot-state.json`.
- Perfil seguro para PowerVR: MSAA 0, escala 1.0, profundidad 24/16 y validación de framebuffer.
- Carga dinámica de las funciones GLES para no enlazar símbolos opcionales que el driver no exporta.
- GLSL ES elegido por la versión real del contexto: 300/310/320 es; compilación, enlace y logs individuales.
- `libgbprobe.so` comprueba el cargador Vulkan del dispositivo con `vkCreateInstance`, dispositivos físicos y cola gráfica. La ruta de juego de esta APK se mantiene en Fast3D GLES; ANGLE no se empaqueta porque la descarga de sus fuentes no terminó de forma reproducible en este entorno y no se deben distribuir binarios de terceros sin verificarlos para ambas ABI. Si el dispositivo ofrece Vulkan, queda registrado y el fallback GLES se usa sin forzar una ruta que podría producir SIGILL o un cierre.
- Pestaña `Update` con comprobación semver contra las releases del repositorio, selección por ABI, HTTPS con lista de hosts, límites de tamaño/espacio, SHA-256, certificado de firma y ELF antes de instalar; Android conserva la confirmación del usuario. Los APK temporales se eliminan solo después de que el sistema confirme la instalación.
- ARMv7 se compila con `-mfpu=vfpv3-d16`, SDL NEON desactivado y sin instrucciones NEON obligatorias.

## Causa del cierre ARMv7

No hay un tombstone/logcat del Redmi 9 en esta sesión, por lo que no es posible demostrar una causa única. La auditoría encontró y corrigió las rutas de riesgo que ocurrían entre `Jugar` y la creación del renderer: alineación del arena en 32 bits, supuestos de puntero/ABI, creación de EGL sin fallback y uso de funciones GLES no disponibles. El preflight registra la última etapa; con `adb logcat` y el `boot-state.json` de un fallo se puede identificar el punto exacto restante.

## Resultado conocido

La APK universal compilada contiene `libmain.so`, `libSDL2.so`, `libc++_shared.so` y `libgbprobe.so` para `arm64-v8a` y `armeabi-v7a`. `readelf` confirma ELF64 AArch64 para arm64 y ELF32 ARM para ARMv7; los segmentos LOAD arm64 están alineados a 16 KiB. La prueba de fallback EGL cubre contexto 3.2, fallo de ventana, caída a 3.0, fallo total, rechazo de GLES2 y fallo de ANGLE. La prueba de actualización cubre semver, downgrade, tags inválidos y hosts HTTPS no confiables.

No se dispuso de un PowerVR GE8320 físico. La compilación y las pruebas de host no sustituyen la ejecución en el Redmi 9. Si aún se cierra, adjunta el logcat indicado en el informe de entrega.
