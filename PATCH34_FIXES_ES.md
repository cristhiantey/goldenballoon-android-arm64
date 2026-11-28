# Golden Balloon V4.7.1 — PATCH34 (versionCode 40734)

## Objetivo

Ampliar la compatibilidad de importación de mods XDelta/VCDIFF sin debilitar la comprobación de ROM, impedir que variantes independientes dentro de un ZIP se apliquen como si fueran pasos de una misma cadena y mostrar en Ajustes un resultado permanente y específico de la revisión de ROM.

## Cambios realizados

1. **Reconocimiento por firma, no por nombre.** El selector copia el archivo a almacenamiento temporal y lo identifica por su contenido. Acepta VCDIFF estándar con firma `D6 C3 C4 00` aunque el proveedor haya cambiado la extensión. También reconoce `.xdelta`, `.xdelta3`, `.xd3`, `.vcdiff`, `.vcd`, `.delta` y `.patch`; los ZIP se detectan por su cabecera PK.
2. **Variantes de ZIP separadas de cadenas.** Un ZIP con `patches.txt` o `patches.manifest` representa una cadena ordenada y debe enumerar cada parche exactamente una vez. Un ZIP con varios parches y sin manifiesto se presenta como una lista de alternativas; se instala solo la variante elegida. Nunca se encadenan por orden alfabético como comportamiento implícito. Los ZIP con un solo parche siguen importándose directamente.
3. **Manifiesto explícito protegido.** Se conservan los límites de entradas, rutas seguras, tamaño de parche y longitud de cadena. Un manifiesto no válido, una ruta duplicada, una extensión de parche sin firma VCDIFF o un elemento seleccionado que ya no existe produce un error visible.
4. **Compatibilidad comprobada contra ROM real.** Los parches sueltos y ZIP sin `rom-base.json` toman la revisión únicamente de `game.rom` después de verificar su tamaño, huella completa y estructura. Un `rom-base.json` existente sigue fijando la revisión y su huella oficial debe coincidir exactamente. El decoder JNI vuelve a comprobar la revisión de origen y de salida en cada paso.
5. **Estado permanente en Ajustes.** El panel Legacy muestra `ANALIZANDO`, `VALIDANDO`, `MOD COMPATIBLE · Diddy Kong Racing US 1.0 (us.v77)` o `US 1.1 (us.v80)`, `NO APLICADO` con la causa disponible o `IMPORTACIÓN CANCELADA`. La confirmación verde solo aparece tras decodificar y validar la salida de 12 MiB y su tabla de recursos. Los errores ya no dependen de un Toast que desaparece.
6. **Cancelación segura.** Al cancelar la selección de variantes se elimina el ZIP temporal, se informa que no se aplicó ningún parche y la ROM original no se altera.
7. **Identidad de entrega.** Se incrementa `versionCode` a `40734`; se conserva `versionName=V4.7.1`, `org.goldenballoon.mobile`, los perfiles nativos `us.v77`/`us.v80` y las ABI ARM64/ARMv7. La keystore autorizada y la firma de distribución siguen externas; no se sustituyeron.

## Decodificación XDelta y alcance real

El proyecto ya integra xdelta3 `v3.2.0`, con decoder VCDIFF estándar y compresiones secundarias compiladas `none`, `DJW`, `FGK` y `LZMA`. PATCH34 amplía el reconocimiento y la selección de paquetes; no sustituye ese decoder por un intérprete universal de cualquier formato delta.

No es técnicamente correcto prometer compatibilidad con todas las versiones, forks, extensiones o compresiones que se llamen “xDelta”: los formatos que no sean VCDIFF estándar y los codecs secundarios que no estén implementados se rechazan con un error en vez de producir una ROM dudosa. IPS/BPS/UPS/APS y formatos propietarios no se convierten en XDelta por renombrarlos.

Se mantiene el límite del motor actual: ROM DKR US 1.0 (`us.v77`) o US 1.1 (`us.v80`), imagen limpia sin cabecera de 12 MiB, huella de referencia correcta, salida de exactamente 12 MiB y tabla de recursos válida. PAL/Japón y mods que expanden la ROM por encima de 12 MiB no quedan habilitados por este parche. Para admitir ROMs expandidas habría que modificar y probar también el cargador, el mapa de recursos y los motores.

## Archivos de prueba aportados

- `mario (1).xdelta`: firma VCDIFF correcta. Su cabecera de aplicación contiene `baserom.us.v77.z64`, una indicación de base US 1.0; la huella del `game.rom` seguirá siendo la comprobación decisiva.
- `mumbo_jumbo_-_syeo_recomp.xdelta`: firma VCDIFF correcta; sus metadatos contienen una ruta local del creador y mencionan un dump Diddy Kong Racing USA, pero esa ruta no prueba por sí sola si la base es `us.v77` o `us.v80`. Se determina mediante el decoder contra la ROM limpia importada.
- `DKR-Haunter1(sixtyfour) (2).zip`: contiene `DKR-Haunter64.xdelta` y `DKR-Haunter64-adventure.xdelta`. El README indica aplicar el parche a una ROM DKR original v1.0 sin byte-swap. PATCH34 ahora presenta las dos variantes y exige elegir una; no las aplica una detrás de otra.

La inspección de cabeceras y README no demuestra que esos mods concretos generen una salida válida. Para confirmar cada uno se necesita una ROM limpia correspondiente y ejecutar el decoder nativo; no se adjuntó esa ROM.
