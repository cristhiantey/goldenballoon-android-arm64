# Auditoría Golden Balloon V4.7.1 PATCH35

## Base revisada

Se tomó `GoldenBalloon-V4.7.1-PATCH34-SOURCE.zip` como base inmediata, se comparó con PATCH33/PATCH34 y se inspeccionaron los archivos de ejemplo aportados para DKR. La modificación se centra en la ruta Android de importación Legacy, los mensajes de validación nativa y los contratos de pruebas.

## Hechos observados

- `dkr-oot64-1.1(sixtyfour).zip` es un ZIP íntegro (CRC probado) con dos entradas: README y `DKR-OOT-64-1.1.xdelta`.
- El parche ocupa 429.910 bytes y comienza con la firma VCDIFF `D6 C3 C4 00`; el indicador de cabecera contiene application header y la longitud es 160 bytes.
- El application header contiene la ruta de salida del mod y la ruta de origen `Diddy Kong Racing (U) (M2) (V1.0) [!].z64`. La ruta solo es metadato de creación, no una prueba criptográfica.
- El README identifica el mod como `Diddy Kong Racing - Ocarina of Time`; su número `1.1` se refiere a la versión del mod.
- La captura aportada por el usuario muestra Golden Balloon con el mod preparado sobre `Base US 1.0`, salida de 12 MiB y SHA-256 verificado.
- Xdelta3 utiliza VCDIFF/RFC 3284 y el proyecto compila los compresores secundarios `none`, DJW, FGK y LZMA. Los nombres/tamaños de archivos no determinan compatibilidad; la ROM fuente y el decoder sí.

## Cambios auditados

- Se añadió `describePackage`, ejecutado automáticamente antes del decoder, para detectar raw VCDIFF y ZIP por contenido, validar entradas y mostrar cantidad/tamaño/estructura del paquete.
- Se añadió lectura limitada del application header VCDIFF para presentar una pista de ROM origen, sin usarla como prueba o autorización.
- Se incorporaron estados `FORMATO DETECTADO` y `PAQUETE VALIDADO` antes del resultado definitivo.
- La validación nativa separa una salida no-DKR de una salida DKR cuya revisión no coincide, y utiliza el mensaje estructural para explicar el rechazo.
- Las validaciones anteriores de SHA oficial de ROM, base US 1.0/1.1, salida exacta de 12 MiB y LUT se mantienen. La ROM original sigue en solo lectura.

## Pruebas ejecutadas

- `pytest -q`: **118 passed, 0 failed**.
- `python3 tools/android/check_revision.py`: **PASS** en las pruebas C host, SaveDataManager host, Java syntax parsing, catálogo español (395 checks) y servicio Android controller/relay (7 tests).
- `bash -n tools/android/build_v47.sh`: **PASS**.
- `python3 -m py_compile tools/android/package_sdk.py tests/test_v471_patch_40735_xdelta_auto_detection.py`: **PASS**.
- ZIP DKR-OOT: CRC PASS; una entrada XDelta detectada por firma; metadatos y README inspeccionados.

## No verificado

- `tools/android/test_xdelta_compat_matrix.py` devuelve **SKIP (77)** porque no existe `xdelta3` en `PATH`; no se declara round-trip nativo aprobado.
- No se adjuntó una ROM DKR limpia US 1.0/1.1 de 12 MiB en este turno. Aunque la captura del usuario muestra el mod ya preparado en su aplicación, no se pudo repetir la decodificación en el entorno de auditoría.
- No se configuraron Android SDK/NDK; no se compiló ni instaló APK. Java fue parseado sintácticamente, no sometido a type-check Android completo.
- No se firmó un APK; la keystore original permanece fuera del proyecto.

## Alcance de compatibilidad

PATCH35 mejora la autodetección y el diagnóstico de parches XDelta3/VCDIFF estándar con codecs `none`, DJW, FGK y LZMA. No promete compatibilidad con Xdelta 1.x, formatos delta distintos, codecs no compilados, mods para ROM DKR PAL/Japón ni salidas expandidas por encima de 12 MiB. Esas rutas se deben detectar y rechazar con estado claro, no etiquetar como compatibles.
