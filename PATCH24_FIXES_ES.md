# Golden Balloon V4.7.1 · PATCH24 — compatibilidad ROM US 1.0 y mods Legacy

## Base e identidad

La actualización se aplica sobre `GoldenBalloon-V4.7.1-PATCH23-PATCH21-INTERNAL-PATH-SOURCE.zip`, revisando también las reglas heredadas de ROM y el gestor Legacy. Conserva el package ID `org.goldenballoon.mobile`, el nombre visible `V4.7.1`, la configuración de firma externa y las ABI `arm64-v8a,armeabi-v7a`. El código de versión Android para esta fuente es `40724` (PATCH24).

## Cambios

- **ROM US 1.0 (`us.v77`)**: se activa en la lista de revisiones admitidas, usa su propia tabla de offsets y requiere coincidencia del SHA-1 de imagen completa `0cb115d8716dbbc2922fda38e533b9fe63bb9670`. Las revisiones PAL 1.0 y japonesa siguen rechazadas. US 1.1 y europea 1.1 mantienen sus SHA-256 de referencia.
- **Seguridad de textos**: el índice resuelto de `GAME_TEXT` vuelve a comprobarse después de añadir el offset del idioma. Si una traducción no existe en la tabla más corta de US 1.0, se recurre a la entrada inglesa solicitada; si tampoco está dentro de límites, el mensaje se cierra en lugar de acceder fuera de tabla.
- **Más compatibilidad de mods**: `LegacyModManager` admite cadenas XDelta para bases limpias US 1.0 y US 1.1. Cada paso nativo confirma que la salida siga identificada como la revisión declarada y que conserve la estructura de la tabla de recursos.
- **Compatibilidad hacia atrás sin mezclar bases**: un `.xdelta` suelto y un ZIP sin manifiesto siguen usando US 1.1 por defecto. Para aplicar un mod US 1.0, el ZIP debe incluir en su raíz `rom-base.json` con `schema=1`, `baseRomBuild=us.v77` y `baseRomSha1` igual a la huella de referencia. El manifiesto para US 1.1 usa `baseRomBuild=us.v80` y `baseRomSha256` igual a su huella oficial. La app no desactiva verificaciones de integridad para conseguir compatibilidad.
- **Gestión más clara**: el gestor muestra la revisión base de cada mod, explica el formato `rom-base.json` y adapta el mensaje de error al tipo de base. Los requisitos de la tienda (aunque su panel de instalación sigue desactivado en la interfaz) pueden incluir metadatos `baseRomBuild`, `baseRomSha256` y `baseRomSha1`.
- **Red y alcance**: no se cambia la lista de huellas del multijugador online; US 1.0 no se declara compatible para partidas online sincronizadas. Esta actualización amplía carga de ROM y mods Legacy, no garantiza que cualquier hack de código MIPS altere el motor recompilado ni que todos los mods de audio/gráficos funcionen.

## Manifiesto `rom-base.json` para US 1.0

Ejemplo de un archivo JSON en la raíz del ZIP (sin incluir ni redistribuir una ROM):

```json
{
  "schema": 1,
  "baseRomBuild": "us.v77",
  "baseRomSha1": "0cb115d8716dbbc2922fda38e533b9fe63bb9670"
}
```

El ZIP contiene además los parches `.xdelta` y, cuando necesita más de uno, un `patches.txt` o `patches.manifest` con el orden de la cadena según el formato que ya acepta el gestor. El manifiesto debe estar en la raíz; no se adivina la revisión por el nombre del archivo.

## Límites conocidos

No se proporciona ni modifica una ROM en esta entrega. El SHA-1 se utiliza como huella de referencia histórica de US 1.0; no sustituye la revisión del encabezado, los CRC, tamaño, orden de bytes ni validación de LUT. Las revisiones PAL 1.0 y japonesa siguen fuera del conjunto admitido. El runtime está compilado para datos US 1.1: aunque se añadió protección para la tabla de textos y subentradas, no se presenta esta versión como validación de paridad visual, audio, guardado, todos los circuitos o todos los parches creados por la comunidad.

## Compilación

Usar `bash tools/android/build_v47.sh` con Android SDK/NDK instalados. Para un APK de distribución se necesita la keystore de lanzamiento autorizada; no se incluye en el ZIP de fuente. En este entorno se verificaron pruebas estáticas y los dos tests C específicos, pero no se generó un APK ni se ejecutó una ROM real en Android.
