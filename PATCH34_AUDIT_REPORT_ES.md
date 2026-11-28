# Informe de auditoría — Golden Balloon PATCH34

## Base y versiones comparadas

La base de trabajo es `GoldenBalloon-V4.7.1-PATCH33-SOURCE.zip`. Se contrastaron las fuentes disponibles V4.6, V4.5, V4.4, V4.3 y V4.2 para conservar package ID, selección de ROM y perfiles de motor anteriores. La ruta Legacy/XDelta está integrada en la línea V4.7.1; las fuentes V4.2–V4.6 sirven como referencia del proyecto y no contienen un importador XDelta previo que se deba sustituir por otra implementación.

Se revisaron además los APK anteriores solo como referencia de identidad/artefactos; no se alteró el package ID ni se reconstruyó la identidad de firma. Los crash reports V4.4–V4.6 disponibles describen `LOW_MEMORY`/salida de actividad o cierre solicitado, no una excepción nativa que pruebe el fallo de importación XDelta de la captura. No se atribuye a PATCH34 la corrección de esos cierres históricos.

## Hallazgos reproducibles

- Los dos `.xdelta` sueltos aportados tienen la firma VCDIFF estándar `D6 C3 C4 00`.
- El ZIP Haunter contiene dos `.xdelta` independientes, además de un README que identifica como base una ROM original DKR v1.0 sin byte-swap.
- PATCH33 seleccionaba todos los `.xdelta` encontrados en un ZIP sin manifiesto y los encadenaba por orden natural. Para el ZIP Haunter, ese comportamiento podía intentar aplicar una variante encima de la otra. PATCH34 corrige la interpretación del paquete.
- La clasificación anterior dependía de la extensión del archivo seleccionado. Proveedores de documentos pueden ocultar o cambiar esa extensión; PATCH34 identifica VCDIFF/ZIP por cabecera.
- El decoder existente está fijado a xdelta3 `v3.2.0` y compila `SECONDARY_LZMA`, `SECONDARY_DJW` y `SECONDARY_FGK`. No se presenta esa matriz como compatibilidad universal con forks ni con codecs no implementados.
- El validador nativo sigue imponiendo ROM DKR US 1.0/US 1.1 limpia y exacta, salida de 12 MiB y validación de estructura/LUT. No se debilitó para aceptar más mods.

## Pruebas realizadas en este entorno

- `pytest -q`: **113 passed**.
- `JavaSyntaxCheck` para los fuentes Java Android: **PASS** (parseo sintáctico; no equivale a type-check con Android SDK).
- `bash -n tools/android/build_v47.sh`: **PASS**.
- `python3 -m py_compile` para los scripts Python y la nueva prueba PATCH34: **PASS**.
- `tools/android/test_xdelta_compat_matrix.py`: **SKIP (código 77)** porque no existe un ejecutable `xdelta3` instalado. La matriz prevista cubre `none`, `DJW`, `FGK` y `LZMA`, con archivos de prueba de 12 y 16 MiB; no se declara aprobada.

## No verificado / límites

- No se pudo ejecutar una aplicación real de `mario`, `mumbo_jumbo` ni las variantes Haunter: no se adjuntó una ROM DKR limpia US 1.0/US 1.1 para el decoder nativo. El texto o nombre de un mod no sustituye la huella de ROM.
- No se ejecutó CMake/NDK ni se compiló/instaló un APK: este entorno no tiene configurados `ANDROID_HOME` ni `ANDROID_NDK_HOME`.
- No se generó APK firmada. La keystore autorizada original no forma parte de las fuentes y debe permanecer bajo control del propietario.
- No se certifican todos los forks de XDelta, formatos delta no VCDIFF, compresiones secundarias externas ni ROMs PAL/Japón/expandidas.
- La verificación visual final del indicador y la importación con selector de Android requieren una compilación y prueba en dispositivo.

## Conclusión

PATCH34 corrige el bug confirmado de ZIP con variantes, elimina la dependencia de la extensión para reconocer VCDIFF y añade un resultado permanente que distingue éxito verificado, fallo y cancelación, mostrando la revisión US exacta. Las regresiones de fuente pasan. La compatibilidad efectiva de cada mod aún depende de su ROM base y de que el decoder pueda validar una salida DKR íntegra; no se afirma una compatibilidad universal no demostrada.
