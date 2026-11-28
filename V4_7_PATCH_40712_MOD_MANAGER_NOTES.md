# Golden Balloon V4.7 · Patch 40712 — gestor de mods por capas

## Arquitectura verificada en el código fuente

- El juego nativo ya resuelve recursos mediante `MdkrModRegistry`/`mdkr_mod_source` y busca una capa de mods antes de recurrir a los recursos originales. El directorio privado Android es `files/mods`.
- `Content.PackDisabled` se persiste a través de `GameActivity.nativeApply` y la API de configuración nativa; requiere reiniciar para que se vuelva a crear el registro. No se escribe ni se altera la ROM original, y no se genera una ROM temporal parcheada: la reversibilidad proviene de montar/desmontar capas de solo lectura.
- La prioridad es la del manifiesto existente `pack.ini`, `pack.priority` (0–9999; por defecto 100); el registro existente ordena por prioridad y el último paquete que coincide gana.
- Los archivos ZIP se importan a un archivo temporal privado y se promueven al catálogo solo después de validar la estructura, rutas seguras, rutas duplicadas/ambiguas, CRC de las entradas y lectura del manifiesto. Si el ZIP envuelto debe normalizarse, se vuelve a verificar el resultado antes de instalarlo. Se calcula y muestra la huella SHA-256 completa del ZIP (UI muestra un prefijo) y se guarda un recibo privado en `mods/.gb-integrity/`, ignorado por el registro nativo. En aperturas posteriores se compara la huella; si cambia, se bloquea la activación y se indica reinstalar. Los ZIP heredados sin recibo pasan una validación CRC antes de registrar su línea base. Esta huella local detecta cambios posteriores, pero no demuestra la autoría del mod ni valida una firma externa confiable.
- El borrado de un ZIP se convierte en retirada reversible: se mueve a `files/mods/.gb-backups/`; el botón «Restaurar último paquete eliminado» recupera la copia más reciente. La carpeta comienza con punto y el registro nativo la ignora.
- El importador y el análisis corren fuera del hilo de UI; el panel muestra bytes y etapa de copia/verificación. Se conserva el límite técnico de 100.000 entradas y los límites de archivo individual del lector nativo: quitar el límite de tamaño total no puede hacer que un único recurso de más de 256 MiB sea legible por el motor actual.

## Manifiesto `pack.ini`

Campos que ya soportaba el motor: `name` (obligatorio), `author`, `version`, `priority` y `enabled`. `pack.version` es la versión declarada por el autor del paquete, no una declaración de versión de motor; el formato suministrado no contiene una clave de versión de juego con la que se pueda confirmar compatibilidad semántica.

La interfaz valida los límites, la sintaxis de los valores y la consistencia del parser nativo. `pack.version` es metadato del autor: al no existir una clave de compatibilidad de motor documentada en los paquetes suministrados, no se inventa una comparación de versión de juego.

Se añaden dos claves opcionales como extensión retrocompatible del `pack.ini` existente:

```ini
[pack]
name = Example Core
version = 1.2.0
priority = 100
enabled = 1
requires = Shared Assets, Example Base
conflicts = Legacy Pack
```

`requires` y `conflicts` aceptan listas separadas por comas, comparadas sin distinguir mayúsculas ASCII. Una relación vacía, demasiado larga o con nombre inseguro invalida el manifiesto. El runtime falla de forma cerrada: un pack que requiera otro inexistente/desactivado queda deshabilitado; si dos packs activos declaran conflicto (desde cualquiera de los lados), ambos quedan deshabilitados. El registro nunca activa automáticamente un paquete ni cambia el orden de las capas.

## Alcance real de los formatos

- `pack.ini`: se reconoce como capa nativa. Rice/GLideN64 PNG se identifica mediante la convención CRC/formato/tamaño que ya implementa el motor. Las rutas genéricas solo tienen efecto si el runtime del juego hace una consulta a la capa para ellas.
- `music/<id>.wav`: existe un punto de extensión nativo específico para sustituciones de música WAV. Otros contenedores/códecs de sonido se detectan como recursos auxiliares, pero no hay un cargador universal de efectos de sonido externos.
- Los archivos de modelos/personajes y rutas con nombres sugerentes se cuentan y se muestran para diagnóstico; esto no añade un parser de modelos nuevos ni nuevos puntos de carga de corredores.
- El formato DKR-R `.dkrmap` se valida y permanece en un catálogo separado, pero el selector/runtíme de carreras de esta versión todavía no monta esas pistas.
- `rt64.json` se conserva y reporta; este motor no aplica directamente el índice RT64.
- DeltaPatcher: el ZIP aportado incluye el wrapper C++ que usa wxWidgets y `xdelta3_wrapper.h`, pero no el contenido del submódulo `libs/xdelta` (ni todos los otros submódulos). No es posible integrar/compilar honestamente ese motor en el CMake Android con el material aportado. Por seguridad, los parches `.xdelta`, `.vcdiff`, `.bps`, `.ips` y `.ups` se siguen rechazando; no se escribe la ROM.

## Compilación Android

Desde la raíz del repositorio, con Android SDK/NDK y CMake instalados (el script dispone de `--install-sdk` para preparar los componentes del proyecto):

```bash
GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a GB_VERSION_CODE=40712 ./tools/android/build_v47.sh
```

El nombre visible permanece `V4.7` y el package ID es `org.goldenballoon.mobile`. Para actualización distribuible se debe usar la clave de firma legítima externa del proyecto; no se incluye material privado.

## Pruebas

```bash
python3 -m pytest -q tests/test_v47_patch_40712_mod_manager.py
```

La prueba indicada compila y ejecuta el parser C del manifiesto cuando hay un compilador host `cc`. Las pruebas host no sustituyen una compilación con Android SDK/NDK ni una prueba en dispositivo; ambas requieren ejecutarse en el entorno de release.
