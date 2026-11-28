# PATCH28 — cambios de Golden Balloon V4.7.1

**Versión visible:** `V4.7.1`  
**Código interno:** `40728`  
**Paquete Android:** `org.goldenballoon.mobile`

## Causa corregida

El validador de la tabla `ASSET_MISC_MAGIC_CODES` exigía tres offsets por entrada independientemente del motor. Eso es correcto para `us.v80`, pero incorrecto para `us.v77`, donde el menú usa dos offsets por código. La traza real mostró 29 entradas y primer offset 118, que corresponde exactamente al bloque v77 `(1 + 29 * 2) * 2 = 118`, no al bloque v80 de 176 bytes.

## Cambios

- `platform/asset_swap.c`: validador con layout explícito de 2/3 offsets, seleccionado por `VERSION_us_v77` en el wrapper de producción.
- `platform/asset_swap.h`: constantes, API del helper de pruebas y error explícito para layout no soportado.
- `tests/native/magic_codes_table_test.c`: cobertura de ambos formatos, caso v77 de 29 entradas/960 bytes, offsets inválidos, recursos truncados, cadenas sin NUL y buffer inalterado ante error.
- `tests/test_patch27_magic_codes_table.py`: compila y ejecuta el parser dos veces, una con v80 y otra con `-DVERSION_us_v77`, comprobando que el wrapper es específico por perfil.
- `docs/ROM_REVISIONS.md`: actualiza la conclusión de soporte y registra el hallazgo reproducible.
- `tools/android/build_v47.sh` y `tools/android/package_sdk.py`: nuevo `versionCode=40728`, manteniendo `versionName=V4.7.1`.
- Pruebas de contratos antiguas: actualizan sus expectativas del código de versión vigente y el texto del launcher para PATCH28.

## Conservado

- La selección automática `us.v77 -> libmain_us10.so` y `us.v80 -> libmain.so`.
- El motor v80 y su formato de tabla de 3 offsets.
- OpenGL ES, SDL2, audio, entrada, las LUT por revisión, la huella completa de ROM y los límites de subrecursos.
- El código de la ROM y la política de no incluir ROMs comerciales.
