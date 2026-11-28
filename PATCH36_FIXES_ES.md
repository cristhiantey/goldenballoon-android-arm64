# Golden Balloon V4.7.1 PATCH36 — cabeceras modificadas y LUT dinámica para XDelta DKR

## Problema reproducido

Un parche de Diddy Kong Racing puede decodificarse correctamente y producir una ROM estructuralmente DKR, pero PATCH36 la rechazaba por dos supuestos de ROM retail:

1. El identificador exigía los bytes de cartucho `DY`, aunque algunos mods cambian el cart ID y el nibble alto de `0x3F`. En el caso descrito, la cabecera es `NEDE` y `0x3F = 0x10`; el título sigue siendo `Diddy Kong Racing` y el país/revisión bajos apuntan a US 1.0.
2. La validación consultaba únicamente la posición de LUT conocida de la revisión original. No podía descubrir una tabla movida ni adaptarse a secciones que cambian de tamaño.

## Política nueva

- CRC1+CRC2 conserva prioridad absoluta sobre la cabecera. Si no coincide ningún par retail, el fallback requiere medio de cartucho N64, título interno exacto `Diddy Kong Racing`, país `E` o `P` y nibble bajo de revisión coherente con la base declarada. Para esos países se toleran el cart ID editado y el nibble alto editado.
- PAL 1.0 y Japón continúan fuera de las revisiones que ejecuta este runtime. PAL 1.1 conserva la admisión previa solo como ROM limpia con huella íntegra; no se habilita como base XDelta Legacy. La ruta Legacy sigue restringida a US 1.0 (`us.v77`) y US 1.1 (`us.v80`).
- La revisión esperada se toma primero del VCDIFF application header (`baserom.us.v77`, `baserom.us.v80` o `expected_build=...`) cuando esté presente. Todos los pasos de una cadena deben declarar la misma base y debe coincidir con la ROM limpia cuya huella ya fue verificada. Sin declaración, se hereda la revisión de esa ROM limpia.
- Una ROM base limpia mantiene tamaño exacto de 12 MiB y huella de referencia. Solo las salidas/intermedios administrados por XDelta usan política `modified`, con tamaño variable, alineación a 4 bytes y límite de 64 MiB.

## Localización dinámica de LUT

`dkr_rom_locate_lut()` prueba primero el offset retail de la revisión base. Si no pasa, escanea posiciones alineadas a 4 bytes. Un candidato debe cumplir:

- Tabla maestra de `0xD0` bytes. Las cinco filas retail mantienen `lutEnd - lutStart = 0xD0`.
- Cantidad de secciones entre 1 y 512 y `(count + 2) * 4 <= 0xD0`.
- Primer offset igual a cero; offsets restantes monótonos y último offset dentro de `size - lutEnd`.
- Preferencia por un único candidato de 50 secciones. Si hay más de uno, se rechaza por ambigüedad. Sin candidato de 50, se exige un único candidato alternativo válido.

Al localizarla, rellena `assetLutStart`, `assetLutEnd = start + 0xD0`, `assetLutCount` y `validatedRomEnd`. `romEnd` de la revisión base se contrasta también contra el tamaño real del archivo. Los offsets localizados se propagan desde `rom_io.c` a `gDkrAssetsLutStart`, `gDkrAssetsLutEnd` y `gDkrRomEnd`; ya no hay inicializadores runtime fijos de US 1.1.

## Validación estructural y seguridad

- Se comprueban límites de cada sección antes de leerla, además de las secciones requeridas de audio, texto y modelos.
- `GAME_TEXT_TABLE` se valida contra `GAME_TEXT`, incluidos orden, terminador y máximo de 960 bytes por entrada.
- `OBJECT_MODELS_TABLE` se valida contra `OBJECT_MODELS`, incluidos índices monótonos, longitudes mínimas y terminador.
- Los trece índices de `AUDIO_TABLE` se validan contra `ASSET_AUDIO`, junto con los rangos no vacíos que consume `audio.c`.
- Se conservan las comprobaciones de rango de subentradas del motor y los límites de lectura de GAME_TEXT.
- Una LUT ausente, truncada, no monótona, fuera de archivo o ambigua, una cabecera/base incompatible, una región no soportada o un tamaño inválido producen un motivo de error en español. Los títulos de otros juegos no pasan el filtro DKR.
- JNI conserva la firma, acepta cadenas de hasta 32 parches y amplía la salida hasta 64 MiB. Cada intermedio y la salida final deben pasar la validación `modified`; la ROM original no se sobrescribe.

## Archivos clave

La lista completa del delta frente al ZIP PATCH36 recibido está en `PATCH36_MODIFIED_FILES.txt`. Los cambios centrales están en `platform/rom_id.*`, `platform/rom_validation.*`, `platform/rom_io.c`, `platform/modern_character_gameplay_profile.c`, `game/src/asset_loading.c`, `platform/segment_consts.c`, `platform/android/legacy_delta_jni.c` y `LegacyModManager.java`. El espejo `dist/web/rom-id.js` se comprueba junto al identificador C mediante `tests/check_rom_revision.py`.

## Estado de verificación

- `python3 -m pytest -q`: 127 pruebas aprobadas.
- Fixture C sintética: `NEDE`/`0x10`, LUT de 50 secciones en `0xE1240`, final calculado `0xB5A740`; se rechazan LUT ambigua/truncada/no monótona, un título de otro juego y bases PAL/JPN incompatibles.
- El espejo C/JS coincide en las cinco filas de revisión y ocho casos de decisión de cabecera, incluida prioridad CRC.
- `rom_id.c`, `rom_validation.c` y `modern_character_gameplay_profile.c` compilan con `-Wall -Wextra -Werror` en el host. `tools/android/check_revision.py` también pasa sus pruebas C/Java host, parseo Java y pruebas Python del controlador.
- `tools/check_no_rom.sh`: PASS; el repositorio no incluye imágenes de ROM ni incrusta la firma N64 como constante de 32 bits.

**No se ha aplicado el archivo real `kazooie_-_syeo.xdelta` contra `us.v77`**: el ZIP PATCH36 y el APK adjuntos no contienen esos dos archivos de prueba. Por tanto, el resultado sintético reproduce los offsets/tamaño descritos pero no certifica que el archivo real decodifique o que su LUT real se encuentre en `0xE1240`. Tampoco se recompiló APK: no hay Android SDK/NDK disponible en el entorno. Renderizado, audio, guardados y una sesión Android real quedan pendientes de prueba en dispositivo. El APK PATCH36 que se adjuntó no se actualizó.
