# Golden Balloon V4.7.1 PATCH28 — comparación de perfiles y compilación nativa ARM64

## Resultado ejecutivo

Se revisaron los tres árboles de código aportados: Golden Balloon PATCH28, `Diddy-Kong-Racing-master` y `DKR-R-main`. No se requiere crear una segunda aplicación Android para separar el motor US 1.0: el CMake de Golden Balloon ya define dos bibliotecas para el mismo ABI y el código Android selecciona la biblioteca a partir de la revisión validada.

La compilación de bibliotecas Android no pudo ejecutarse en este entorno: no hay Android SDK/NDK instalado y no se pudo resolver `dl.google.com` para descargar el NDK. Para que el usuario pueda compilar únicamente las bibliotecas, sin empaquetar APK, se añadió `tools/android/build_native_arm64.sh`.

## Comparación de los proyectos

### Diddy-Kong-Racing-master (descompilación)

- `README.md` declara que se contemplan todas las versiones y que US 1.0 (`us.v77`, SHA-1 `0cb115d8716dbbc2922fda38e533b9fe63bb9670`) es la revisión predeterminada.
- El código de `src/menu.c` contiene ramas condicionadas por `VERSION >= VERSION_80`; los índices de la tabla de códigos secretos cambian entre las revisiones. La versión 1.0 ya está descompilada; la portabilidad de ese código a un backend nativo sigue siendo responsabilidad del proyecto que lo integra.
- Este repositorio es la descompilación del juego N64, no una integración Android/ARM64 del renderer de Golden Balloon.

### DKR-R-main (recompilación independiente)

- `README.md` acepta dumps US v1.0 y US Rev A/v1.1.
- `runtime-recomp/CMakeLists.txt` requiere directorios generados de CPU distintos para v77 y v80 (`DKR_GENERATED_SOURCE_V77` y `DKR_GENERATED_SOURCE_V80`) y enlaza los payloads de ambas revisiones en un ejecutable.
- `README.md` indica que las releases Android ya no están soportadas. `docs/ANDROID-CI.md` explica que el workflow compila un subconjunto de integración de plataforma/renderer y **no** compila el juego completo, no genera APK y no prueba gameplay en dispositivo.
- DKR-R utiliza una arquitectura de recompilación y RT64 diferente; no es un reemplazo directo del renderer OpenGL ES del port Golden Balloon.

## Estado en Golden Balloon

- `CMakeLists.txt` configura `mdkr64` con `VERSION_us_v80` y crea `mdkr64_us10` reutilizando las mismas fuentes, includes, opciones y librerías; elimina `VERSION_us_v80` del segundo target y define `VERSION_us_v77`.
- El empaquetador normal compila ambos targets para cada ABI solicitado, por lo que el objetivo del nuevo script es idéntico excepto que se detiene en los `.so` y no ejecuta la fase Java/D8/aapt2/zipalign/apksigner.
- `GameActivity.java` selecciona `libmain_us10.so` para `us.v77` y `libmain.so` para `us.v80` tras la identificación almacenada. `MobilePrefs` y `video.ini` permanecen en la misma aplicación y almacenamiento; no se dividieron por perfil ni se modificó la interfaz.
- La corrección del formato de la tabla de magic codes por revisión ya está incluida en PATCH28: el wrapper de validación usa el layout v77 o v80 de acuerdo con la macro de compilación.

## Intento real de compilación en este entorno

Comandos/verificaciones ejecutados:

```bash
cd <raíz-del-proyecto>
bash -n tools/android/build_native_arm64.sh
python3 -m pytest -q
./tools/android/build_native_arm64.sh
```

Resultados:

- `bash -n tools/android/build_native_arm64.sh`: aprobado.
- `python3 -m pytest -q`: **82 passed**.
- `./tools/android/build_native_arm64.sh`: detenido correctamente con código 2 durante la comprobación previa porque no se encuentra Android NDK `28.2.13676358`.
- No existe `ANDROID_HOME` ni `ANDROID_NDK_HOME` en el entorno y no se encontró `android.toolchain.cmake`.
- La prueba de red a `https://dl.google.com/android/repository/repository2-1.xml` falló por DNS (`Could not resolve host: dl.google.com`).
- **No se generaron bibliotecas ARM64 en esta ejecución.** No se fabricaron ni renombraron bibliotecas de otra arquitectura para aparentar una compilación Android.

## Cómo compilar solo las bibliotecas ARM64 en un entorno con el NDK

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export GB_BUILD_JOBS=2
./tools/android/build_native_arm64.sh
```

La herramienta espera NDK `28.2.13676358`, CMake y Ninja, prepara las dependencias con hashes fijados, configura `ANDROID_ABI=arm64-v8a` y compila los targets reales `mdkr64` y `mdkr64_us10`.

Los artefactos previstos son:

- `out/native-artifacts/arm64-v8a/libmain.so` — v80 / US 1.1.
- `out/native-artifacts/arm64-v8a/libmain_us10.so` — v77 / US 1.0.
- `out/native-artifacts/arm64-v8a/BUILD-MANIFEST.txt` — metadatos y hashes.

La compilación de las dos bibliotecas aún no demostraría por sí sola el arranque del juego. La aceptación funcional requiere instalar los binarios empaquetados en una aplicación compatible y probar ambas ROM en dispositivo; no se incluye ninguna ROM comercial.
