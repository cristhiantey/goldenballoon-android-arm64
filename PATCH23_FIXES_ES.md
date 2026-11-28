# Golden Balloon V4.7.1 · PATCH23 — interfaz adaptable y aviso de ROM

## Base y alcance

Actualización de PATCH23 que conserva los cambios de interfaz y restaura el comportamiento de rutas privadas internas de PATCH21. Se revisó también la pantalla equivalente de V4.6: no añadía los insets de las barras del sistema al launcher y daba por hecho que las filas podían permanecer horizontales. Se conserva la identidad del paquete y la configuración de firma existente.

## Cambios

- La pantalla principal respeta los insets del sistema para la barra de estado, navegación y áreas laterales de recorte/notch. Evita que el botón de configuración y el contenido del pie queden debajo de los iconos de Android.
- En ventanas de tablet amplias, el contenido queda centrado con un máximo de 760 dp; en móviles utiliza el ancho disponible y mantiene el scroll vertical.
- Las filas de acciones cambian de orientación según el ancho disponible. En ventanas compactas apilan los botones y les permiten ocupar todo el ancho; en pantallas más amplias conserva columnas iguales. Se desactivó el texto de una sola línea en estas acciones y se permite el ajuste de hasta cuatro líneas.
- El botón de configuración usa un glifo de engranaje de 28 dp centrado en un área táctil de 56 dp. Los accesos de importar ROM y comprobar actualizaciones incorporan iconos vectoriales reconocibles; la configuración conserva etiquetas accesibles y texto emergente.
- Se añade una tarjeta visible de requisitos de ROM y un icono vectorial de documento/verificación.
- El aviso coincide con la tabla de revisiones de `platform/rom_id.c` y el validador: exige una imagen limpia sin cabecera de exactamente 12 MiB (12.582.912 bytes) en `.z64`, `.v64` o `.n64`; la aplicación admite Diddy Kong Racing US 1.1 (NTSC-U Rev 1) y European 1.1 (PAL Rev 1). Se indica que el usuario debe utilizar una ROM obtenida legalmente, que la app no incluye ni distribuye ROMs, y que US 1.0, la revisión japonesa, otras revisiones y copias modificadas/dañadas no son compatibles. Se aclara que algunos mods Legacy requieren específicamente US 1.1.
- Se conserva `org.goldenballoon.mobile`, el nombre visible `V4.7.1` y la configuración de firma. El `versionCode` de prueba es `40723`; no se incluye ni se genera una nueva keystore.
- **Almacenamiento restaurado a PATCH21:** todos los gestores Java vuelven a `getFilesDir()` y el motor nativo a `SDL_AndroidGetInternalStoragePath()`. Se eliminan `AppStorage.java`, los perfiles `internal/external`, sus scripts de build y la macro CMake. No hay cambio de almacenamiento ni dos variantes en esta entrega.

## Compilación

- `bash tools/android/build_v47.sh`

Para un APK de distribución firmado hace falta la keystore original autorizada. La firma debug local no es equivalente a la firma de lanzamiento y no se incluye en el ZIP.
