# Golden Balloon V4.7.1 · PATCH25 — motor US 1.0 real e indicador de revisión

## Problema corregido

PATCH24 validaba la huella y la tabla de recursos de US 1.0, pero el motor Android principal seguía compilado con `VERSION_us_v80`. Como el código de Diddy Kong Racing contiene ramas condicionales diferentes para `VERSION_us_v77` y `VERSION_us_v80`, cambiar solo los offsets no equivale a ejecutar el código de juego de US 1.0.

## Implementación

- **Dos motores Android:** CMake clona la configuración completa del target nativo después de aplicar sus flags, includes, definiciones, fuentes y bibliotecas. `mdkr64` produce `libmain.so` con `VERSION_us_v80`; `mdkr64_us10` produce `libmain_us10.so` y reemplaza esa definición por `VERSION_us_v77`.
- **Selección por ROM validada:** `DeviceProbe` llama al validador nativo, solicita `nativeRomBuild()` solo tras la validación estricta y envía el `decompBuild` detectado. `GameActivity` vuelve a comparar la huella completa de la ROM almacenada o el marcador Legacy, seleccionando únicamente `main_us10` para `us.v77`; `us.v80` y `pal.v80` usan el motor v80.
- **No cargar ambos motores en un proceso:** el proceso de juego selecciona la biblioteca antes de entrar al motor. `NativeRoom` ahora reutiliza esa biblioteca en lugar de cargar a la fuerza `main.so`, evitando que la función JNI de fingerprint cargue un segundo perfil de juego. El servicio de diagnóstico permanece en su propio proceso y usa `main.so` para validar las ROMs.
- **Indicador visible:** el launcher muestra la revisión verificada y el perfil de código. El juego presenta un distintivo durante el inicio y `session.log` indica por separado el perfil compilado y la revisión validada por el motor. Las revisiones desconocidas no se muestran como US 1.0.
- **Empaquetado y versión interna:** el APK exige ambas bibliotecas por ABI. Se incrementa el `versionCode` de fuente a `40725` (PATCH25), manteniendo la etiqueta visible `V4.7.1`, el package ID `org.goldenballoon.mobile`, ARM64/ARMv7 y la firma externa.

## Límites conservados

- US 1.0 sigue limitada al uso offline/local indicado por las reglas existentes; no se habilita el fingerprint de multijugador por Internet.
- EU 1.1 conserva el perfil de código v80 y sus offsets regionales. EU 1.0, Japón y otras revisiones siguen fuera del soporte.
- Los mods Legacy deben conservar su revisión base verificada; los `.xdelta` sueltos y ZIP antiguos siguen usando US 1.1 por defecto.

## Verificación y limitaciones

Las 73 pruebas automatizadas locales pasan. Además, se configuró y compiló un pequeño proyecto CMake aislado a partir del bloque de duplicación para comprobar que genera un artefacto v80 y otro con la definición `VERSION_us_v77`. No es una compilación del motor Android completo. Este entorno no tiene Android SDK/NDK ni una ROM limpia de prueba, así que no se genera APK y no se afirma que se haya completado un arranque real en teléfono. Antes de distribuir, se debe compilar con el SDK/NDK previsto, validar que el APK incluye ambas bibliotecas y arrancar US 1.0 limpia en un dispositivo, revisando `session.log`.
