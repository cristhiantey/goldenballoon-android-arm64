# Golden Balloon V4.7 · Patch 40710 — Importación de ZIP grandes y gestión de mods/texturas

## Identidad y versión

- La versión visible continúa en `V4.7` y el identificador Android sigue siendo `org.goldenballoon.mobile`.
- El código de versión de la siguiente compilación se incrementa a `40710`. Para actualizar una instalación, la compilación debe firmarse con la clave legítima que ya usa el proyecto; no se distribuyen claves privadas.

## Importación y compatibilidad

- Se elimina el límite fijo de **256 MiB para el ZIP completo** y el límite fijo de tamaño expandido total. Los datos se copian en streaming y el espacio libre se comprueba durante las operaciones, reservando 32 MiB para que el almacenamiento no se llene. Continúan los controles contra rutas inseguras, archivos de parches de ROM y ZIP con más de 100 000 entradas.
- Los ZIP nativos se analizan para reconocer `pack.ini` y las texturas PNG Rice/GLideN64 (`_all`, `_rgb`, `_a`, con el segmento opcional de paleta admitido por el identificador). Un ZIP reconocido conserva también sus archivos auxiliares al normalizar la carpeta exterior, evitando perderlos silenciosamente.
- La pantalla de Mods / texturas inspecciona paquetes fuera del hilo de interfaz y muestra formato reconocido, tamaño comprimido, número de entradas, tamaño expandido declarado, total de PNG, texturas Rice, archivos auxiliares, `pack.ini` y avisos de compatibilidad.
- Cada ficha de mod/texturas tiene **Reiniciar** para volver a cargar el registro nativo y **Eliminar** con confirmación. Después de eliminar, se muestra que es necesario reiniciar para que el cambio deje de estar activo. La acción de reinicio explica que terminará la sesión y volverá a abrir el juego si hay ROM instalada.
- La pestaña **Pistas** conserva la administración de paquetes `.dkrmap` DKR-R y el vínculo validado con el ZIP HD asociado.

## Límites que siguen siendo intencionales

- Eliminar el tope global no significa que cualquier archivo pueda decodificarse. El cargador nativo de paquetes limita el tamaño de un archivo individual a 256 MiB y el importador de pistas mantiene un límite de 192 MiB por recurso de pista; los límites de entradas y los controles de espacio permanecen para evitar agotamiento de memoria/almacenamiento.
- Un `rt64.json` de DKR-R no se vuelve compatible solo por conservar el archivo: el motor de Golden Balloon no usa directamente el índice de texturas RT64. Se informa de esta diferencia; se requieren assets convertidos a PNG Rice/GLideN64 reconocibles o una adaptación real del cargador nativo.
- Las pistas DKR-R se pueden validar y catalogar, pero **siguen sin poder seleccionarse/jugarse** hasta integrar el runtime nativo de carga de niveles.
- Xdelta/BPS/IPS no se aplican a la ROM y no se ejecuta código de mods dentro del importador.

## Verificación

- Añadidas pruebas de regresión del contrato de importación de ZIP grandes, del análisis de compatibilidad, de las acciones Reiniciar/Eliminar y del código de versión.
- `tools/android/check_revision.py` comprueba las pruebas nativas/host y el análisis sintáctico de Java disponible en este repositorio. La compilación completa con Android SDK, las pruebas JNI, la interfaz en dispositivo y el reinicio real del proceso aún necesitan validación en un dispositivo/emulador Android.
