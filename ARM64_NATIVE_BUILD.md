# Golden Balloon V4.7.1 PATCH28 — build nativo ARM64 sin APK

Este camino compila únicamente las bibliotecas Android del mismo proyecto; no invoca `javac`, D8, `aapt2`, `zipalign` ni `apksigner`, y no produce un APK.

## Salida

- `out/native-artifacts/arm64-v8a/libmain.so`: motor v80 (US 1.1), `VERSION_us_v80`.
- `out/native-artifacts/arm64-v8a/libmain_us10.so`: motor v77 (US 1.0), `VERSION_us_v77`.
- `out/native-artifacts/arm64-v8a/BUILD-MANIFEST.txt`: ABI, toolchain, perfiles y SHA-256.

La interfaz Android, `MobilePrefs` y los ajustes de vídeo permanecen en la misma aplicación y almacenamientos compartidos. No se crea un segundo `applicationId` ni un APK separado.

## Requisitos

- Android SDK con NDK `28.2.13676358` (o definir `ANDROID_NDK_HOME`/`ANDROID_NDK_ROOT` a ese NDK).
- CMake 3.22.1 y Ninja (del SDK o por `PATH`).
- Python 3, compilador Java no necesario para esta ruta.
- Acceso a red durante la preparación si no están en caché los archivos verificados de SDL2, HarfBuzz y SheenBidi.

## Comando

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export GB_BUILD_JOBS=2
./tools/android/build_native_arm64.sh
```

También se puede definir explícitamente `ANDROID_NDK_HOME`, `ANDROID_CMAKE` y `ANDROID_NINJA`.

## Qué valida y qué no

La ruta configura CMake con `ANDROID_ABI=arm64-v8a`, construye los dos objetivos reales `mdkr64` y `mdkr64_us10`, y comprueba que los resultados son ELF64/AArch64. No prueba por sí sola la carga JNI ni el arranque en un teléfono; para eso se necesita un dispositivo y una ROM legítima que el usuario aporte. Tampoco certifica compatibilidad de cada ROM solamente por haber generado los `.so`.
