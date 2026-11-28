# Informe de auditoría — Golden Balloon V4.7.1 PATCH36

## Hallazgo raíz

El rechazo del mod DKR no se explica por la decodificación XDelta: la salida puede ser un N64 ROM válido y mantener el título Diddy Kong Racing. La validación antigua seguía exigiendo cart ID `DY` cuando no había CRC retail coincidente y consultaba offsets fijos de LUT por revisión. Así, una cabecera modificada `NEDE`/`0x10` y una LUT desplazada quedan fuera del modelo aunque el cuerpo sea DKR.

## Revisión histórica

Se compararon las fuentes disponibles de V4.6, V4.5 y V4.4 con PATCH36. En las tres líneas anteriores se repiten los dos supuestos incompatibles con este mod: fallback de cabecera atado al cart ID `DY` y LUT tomada de la fila retail, sin escaneo dinámico. PATCH36 ya había añadido tamaño variable y cadena XDelta; esta corrección amplía esa base sin cambiar la firma JNI, el package ID, `versionName=V4.7.1` ni `versionCode=40736`.

## Cambios de arquitectura

- Identificación CRC > cabecera. Se reconoce el título interno exacto y se tolera cart ID/nibble alto editado solo para país E/P con revisión baja conocida. El build base explícito del VCDIFF, cuando existe, se comprueba contra la ROM limpia verificada y se fija para toda la cadena.
- Localización dinámica de LUT: offset retail primero; escaneo alineado a 4 bytes si falla; span fijo de `0xD0`; límites, offsets monótonos, prioridad de 50 secciones y rechazo de ambigüedad.
- Propagación de los valores encontrados a `rom_io.c`, loader de assets, end ROM y perfil de gameplay. Se eliminan los defaults runtime de LUT/ROM_END US 1.1.
- Validación de tablas/índices de audio, texto y modelos, con comprobaciones de terminador/rangos y mensajes de rechazo explicativos en español.
- El JNI conserva su firma y las protecciones existentes: fuente limpia estricta, intermedios/salida `modified`, hasta 32 pasos y buffer de salida hasta 64 MiB. No escribe sobre la ROM original.
- `dist/web/rom-id.js` queda alineado con la implementación C y la prueba del espejo cubre metadatos y decisiones de ocho cabeceras.

## Resultado de pruebas locales

- Suite Python: **127 passed**.
- Compilación host estricta (`-std=c99 -Wall -Wextra -Werror`): `rom_id.c`, `rom_validation.c` y `modern_character_gameplay_profile.c` aprobados.
- Fixture nativa sintética: acepta cabecera editada `NEDE`/`0x10`, 50 secciones y LUT en `0xE1240`; calcula `validatedRomEnd=0xB5A740`. Rechaza LUT ambigua, truncada, count fuera de span, offsets no monótonos, otro título y revisiones/regiones incompatibles.
- Espejo C/JS: 5 filas de revisión y 8 decisiones de identificación equivalentes.
- `tools/android/check_revision.py`: pruebas C host, save-data host, parseo de fuentes Java y catálogo español pasan.
- `tools/check_no_rom.sh`: PASS.

## Lo que no se pudo verificar

No se adjuntaron `us.v77` ni `kazooie_-_syeo.xdelta`; por eso no se ejecutó el XDelta real ni se verificó la LUT `0xE1240` en la salida real. El tamaño final reportado y su estructura se reprodujeron únicamente en un fixture sintético que genera los datos de prueba en tiempo de ejecución. No existe Android SDK/NDK en el entorno, por lo que no se recompiló APK ni se enlazó el JNI con el xdelta3 real. Renderizado, audio, guardados, carreras completas y ciclo de vida Android siguen pendientes de dispositivo. El APK adjunto permanece como la compilación PATCH36 anterior a estos cambios de fuente.
