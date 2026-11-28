# Auditoría PATCH29 — Golden Balloon V4.7.1

## Base revisada

Fuente nativa Android PATCH28, contrato de build y pruebas acumuladas hasta PATCH28; se consultaron también los reportes de V4.4–V4.6 adjuntos. Se mantuvo el package ID, la versión visible y la firma externa.

## Hallazgos confirmados

1. PATCH28 ya corrige el layout v77 de `ASSET_MISC_MAGIC_CODES`: dos offsets por entrada para US 1.0 y tres para v80. Se conserva ese cambio.
2. `LegacyModManager.prepare()` forzaba los archivos `.xdelta` sueltos a US 1.1 incluso cuando `game.rom` ya se había validado como US 1.0. PATCH29 selecciona ahora la base a partir de la ROM limpia realmente importada y validada; el decodificador nativo continúa aplicando sus guardas estrictas.
3. El decodificador reservaba 64 MiB para salida, aunque el motor rechaza cualquier imagen distinta de 12 MiB. PATCH29 reduce el buffer al tamaño exacto aceptado; se conserva en CMake el límite de ventana XDelta de 64 MiB, que es un control distinto.
4. El exportador omitía `crash-exception-latest.txt`, aunque `CrashDiagnostics` lo genera para excepciones Java; PATCH29 lo incluye en el ZIP de diagnóstico.
5. El indicador mostraba identidad de ROM/motor, pero no un estado visible por revisión. PATCH29 usa fondo y texto verdes para las revisiones soportadas/verificadas, y texto neutral para revisión no verificada.

## Hallazgo no confirmado

El cierre descrito tras la animación no puede asociarse a una causa concreta con los archivos disponibles. Los informes adjuntos son de V4.4–V4.6 y no aportan un tombstone ni una sesión de la ROM US 1.0 actual. La corrección v77 previamente identificada se mantiene, pero este entorno no puede reproducir un nuevo fallo de gameplay ni validar su solución.

## Verificación local

- `pytest -q`: 86/86 pruebas pasan.
- `bash -n tools/android/build_v47.sh`: PASS.
- `python3 -m py_compile tools/android/package_sdk.py tools/android/test_v40_native_multiplayer.py`: PASS.
- No se afirma compilación Android ni prueba real: no hay Android SDK/NDK configurado ni ROM limpia para la ejecución integral.
