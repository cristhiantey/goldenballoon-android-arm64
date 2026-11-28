# Golden Balloon V4.7.1 — PATCH35 (versionCode 40735)

## Objetivo

Hacer visible y reproducible la detección automática de mods VCDIFF/XDelta de Diddy Kong Racing, admitir nombres y extensiones variables, aprovechar metadatos de origen solo como indicio y asegurar que un mod de otro juego nunca quede marcado como compatible por el mero hecho de decodificarse.

## Cambios

1. **Inspección antes del decoder.** `LegacyModManager.describePackage` reconoce archivos VCDIFF y ZIP por bytes, revisa entradas del ZIP, cuenta parches y suma su tamaño. Ignora las extensiones proporcionadas por Android, y conserva límites de tamaño, entradas y rutas seguras.
2. **Clasificación del paquete.** Informa parche individual, ZIP con un parche, variantes independientes o cadena con `patches.txt`/`patches.manifest`. En ZIP con varias variantes sin manifiesto, solo se aplica la opción elegida.
3. **Detección de base orientativa.** Lee con límite la cabecera de aplicación VCDIFF cuando el esquema permite interpretarla. Si el nombre de origen incluye `us.v77`, `V1.0`, `us.v80` o `V1.1`, muestra la revisión sugerida. Este texto nunca reemplaza el hash de la ROM ni se utiliza para aprobar un mod.
4. **Estado visible durante el proceso.** Ajustes muestra el tipo de contenedor, formato y tamaño detectados antes de validar la ROM y decodificar. El estado final continúa siendo persistente.
5. **Rechazo explícito de otros juegos.** Si VCDIFF decodifica pero la salida no supera `dkr_rom_validate_image`, el mensaje muestra el motivo estructural del validador y advierte que puede ser una modificación de otro juego, una ROM base equivocada o una estructura no admitida. Si la salida identifica otra revisión DKR, se muestra la discrepancia.
6. **Identidad de Android.** `versionCode=40735`, `versionName=V4.7.1`, `org.goldenballoon.mobile`; motores `us.v77`/`us.v80` y ABI ARM64/ARMv7 se conservan. La keystore autorizada sigue externa.

## Caso de referencia recibido

`dkr-oot64-1.1(sixtyfour).zip` contiene `DKR-OOT-64-1.1.xdelta` (429.910 bytes) y `DKR-OOT.txt`. El parche empieza con `D6 C3 C4 00` y la cabecera VCDIFF guarda como fuente `Diddy Kong Racing (U) (M2) (V1.0) [!].z64`. El README llama al mod “Diddy Kong Racing - Ocarina of Time”; su “1.1” indica la versión del mod, no el build de la ROM. La captura del usuario muestra el mod instalado sobre base US 1.0, salida de 12 MiB y SHA-256 verificado. No se ha incluido el binario de terceros dentro del ZIP de fuente; solo se conserva un fixture de metadatos.

## Alcance real de XDelta

El decoder del proyecto sigue utilizando xdelta3 3.2.0 con VCDIFF/RFC 3284 y compresores secundarios `none`, DJW, FGK y LZMA. Esto permite los parches XDelta3 que emiten ese formato y usan esos codecs, sin depender de la extensión ni del tamaño exacto del archivo (hasta los límites de seguridad de la app). No equivale a admitir cualquier formato delta que use `.xdelta`: Xdelta 1.x es una línea/formato separado y no queda convertido en VCDIFF por cambiarle la extensión. La documentación oficial de Xdelta3 describe VCDIFF y esos compresores; también distingue la antigua línea 1.x.

Se mantiene la limitación del motor Golden Balloon: ROM DKR limpia US 1.0 o US 1.1, imagen de 12 MiB y salida de 12 MiB con tabla de recursos y revisión preservadas. Mods DKR PAL/Japón, ROMs expandidas o modificaciones que reestructuren recursos que el motor no admite deben aparecer como incompatibles/no aplicadas hasta que el cargador y sus perfiles se amplíen y prueben.
