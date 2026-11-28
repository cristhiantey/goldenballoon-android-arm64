# Compilación V4.1 ligera

Esta distribución conserva el código nativo, la interfaz Android, SDL2 y todos
los recursos necesarios. Se omitieron únicamente el SDK/NDK local, cachés,
salidas de compilación y los archivos comprimidos de dependencias; `build.py`
los descarga y verifica automáticamente durante la primera compilación.

Desde la raíz del proyecto:

```bash
python3 tools/android/build.py --sdk-only --install-sdk \
  --abis arm64-v8a,armeabi-v7a --jobs 2
```

El APK resultante queda en `out/GoldenBalloon-Android-multiabi-debug.apk`.
