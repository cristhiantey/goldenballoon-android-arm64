# Golden Balloon V4.7.1 PATCH28 — diagnóstico de causa raíz

## Resultado

**Causa raíz confirmada en el código y consistente con el registro real:** el validador nativo de `ASSET_MISC_MAGIC_CODES` asumía el formato de la revisión v80 para ambos perfiles. US 1.0 (`us.v77`) usa dos offsets de cadena por código; US 1.1 (`us.v80`) usa tres. El código de menú ya distingue los formatos, pero el validador añadido en PATCH27 no lo hacía.

## Evidencia del dispositivo aportada

`probe-report.txt` registra `ABI=arm64-v8a`, la GPU Mali-G610 MC3, OpenGL ES 3.2 y una prueba real satisfactoria de compilación/enlace GLSL y dibujo/lectura de framebuffer. También identifica la ROM validada como `us.v77`.

`session.log` registra, en orden: ROM validada, SDL inicializado, contexto EGL creado, renderer Fast3D inicializado y arena asignada. El error sucede después, en `allocate_object_pools()`:

```text
resource index=65 word_range=1404..1644
byte_range=0x15F0..0x19B0 section_bytes=6752
resource_bytes=960 decrypt_bytes=960 element_bytes=4
condition=first-offset-mismatch entries=29 index_bytes=176 first_string_offset=118 failing_entry=0 failing_offset=118
```

Los límites y longitudes coinciden: `(1644 - 1404) * sizeof(s32) = 960`, por lo que el tamaño entregado al descifrador coincide con el tamaño del subrecurso. La estructura descifrada informa 29 entradas. El primer offset, 118, no es arbitrario: `(1 + 29 * 2) * sizeof(u16) = 118`. Es el tamaño del índice v77. El validador anterior aplicaba `(1 + 29 * 3) * sizeof(u16) = 176`, que es el formato v80.

## Corroboración en el código

- `game/src/menu.c`: en las ramas anteriores a `VERSION_79`, la búsqueda de códigos indexa dos offsets por entrada (`gNewCheatID * 2`) y la lista/los créditos usan un stride de 2. Para `VERSION_79`/`VERSION_80`, el stride es 3.
- `platform/asset_swap.c` de PATCH27: la rutina de validación calculaba incondicionalmente `indexHalfwords = 1 + count * 3` y revisaba `count * 3` offsets. Esta discrepancia es el fallo exacto.
- El selector de ROM ya eligió `us.v77`; el registro del juego muestra `compiled_profile=us.v77`. La prueba gráfica pasó antes del fallo. La evidencia no apunta a que falte ARM64 ni a una incapacidad de OpenGL ES.

## Repositorios públicos

El repositorio oficial del port `akratch/goldenballoon` declara en su README que actualmente ejecuta US 1.1 y Europa 1.1, y que US 1.0 se reconoce pero se rechaza por nombre: <https://github.com/akratch/goldenballoon>.

El repositorio de descompilación `DavidSM64/Diddy-Kong-Racing` declara que todas las revisiones están soportadas y que US 1.0 (`us.v77`, SHA-1 `0cb115d8716dbbc2922fda38e533b9fe63bb9670`) es la revisión por defecto: <https://github.com/DavidSM64/Diddy-Kong-Racing>.

Conclusión: el código de descompilación incluye lógica por revisión, pero el port Golden Balloon de upstream no promete soporte de US 1.0. La rama Android de este proyecto había añadido un segundo objetivo nativo v77, aunque su validador de magic codes seguía usando el formato v80.

## Corrección en PATCH28

`platform/asset_swap.c` ahora utiliza un helper validado con layout explícito y selecciona el formato de dos offsets al compilar `VERSION_us_v77`; el motor v80 conserva tres offsets. Se mantienen las comprobaciones de límites, offsets, cadenas NUL y rollback de conversiones parciales. `decrypt_magic_codes()` sigue ejecutándose antes de normalizar los campos de 16 bits y recibe el tamaño en bytes calculado con `sizeof(s32)`.

La prueba nativa incluye una reproducción sintética de la forma observada en el registro (29 entradas, 960 bytes, primer offset 118) y comprueba ambos formatos, errores estructurales y el wrapper de perfil compilado.

## Estado de compatibilidad

El defecto estructural de la primera caída está corregido y probado con datos sintéticos basados en el log. Esto **no** equivale todavía a validar todo el arranque, el menú, el gameplay, el audio, la entrada o las partidas de US 1.0. Tras superar este punto, otra diferencia de recursos de v77 podría aparecer. No hay una ROM comercial incluida en el proyecto ni en el ZIP.

El `git clone` local del repositorio oficial no pudo completarse porque el entorno no pudo resolver `github.com` (`Could not resolve host`). Los archivos públicos relevantes se consultaron mediante la integración de lectura de GitHub; no se afirma que se haya creado una copia Git completa local.
