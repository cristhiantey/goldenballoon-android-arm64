# Golden Balloon V4.7.1 — PATCH32

## Base y objetivo

PATCH32 parte íntegramente de `GoldenBalloon-V4.7.1-PATCH29-SOURCE.zip`, porque PATCH29 es la última base que el usuario identificó como estable para el launcher. No se incorpora el launcher ni los cambios generales de PATCH30/PATCH31.

El objetivo de este parche es reparar el camino nativo de modelos de US 1.0 (`VERSION_us_v77`) sin alterar la selección de ROM, la biblioteca `libmain.so` US 1.1 (`VERSION_us_v80`) ni las funciones ya existentes.

## Causa de código identificada

La comparación con la descompilación pública `DavidSM64/Diddy-Kong-Racing` (`src/object_models.c`) mostró que el loader retail reserva/incrementa `gModelCacheCount` también en US 1.0. En PATCH29, la adaptación nativa movía el incremento al bloque `#if VERSION >= VERSION_79` y lo ejecutaba solo al terminar con éxito. Eso dejaba v77 sin el ciclo de caché que usa el código retail: nuevas entradas no se contabilizaban, aunque la liberación seguía buscando/reutilizando slots mediante el mismo contador.

La referencia DKR-R (`docs/BETA10-REGRESSION-VALIDATION.md`) documenta el defecto complementario de la ruta retail v77: reservar el contador antes de cargar y no revertirlo si falla un paso deja entradas fantasma que pueden llevar un puntero de modelo nulo a `model_instance_init`. La referencia registra cinco rutas de fallo posibles: reserva de modelo, textura, normales, animación e instancia. PATCH32 usa un único ciclo de reserva/rollback para v77 y v80, evitando ambos estados incoherentes.

En el propio PATCH29, `model_instance_init()` imprimía un aviso cuando recibía `model == NULL`, pero continuaba inmediatamente leyendo `model->numberOfAnimations`. En una plataforma nativa eso es una desreferencia nula y coincide con la forma de cierre documentada por el proyecto de referencia. No hay un tombstone del dispositivo del usuario que permita afirmar que esa instrucción concreta fue la excepción de su sesión, pero sí era un defecto real del código fuente.

## Cambios aplicados

1. La reserva de una nueva ranura incrementa `gModelCacheCount` en ambas revisiones, igual que el loader retail v77.
2. La reserva de una ranura libre registra explícitamente si debe restaurarse.
3. Se revierten las reservas tanto si falla `mempool_alloc` como si fallan texturas, validación de lotes, normales, animación o creación de instancia.
4. Una ranura queda marcada `-1/-1` mientras carga; una carga anidada no puede confundir memoria sin inicializar con un modelo válido.
5. Se valida el contador, la pila de ranuras y el índice reutilizado antes de acceder a las tablas.
6. `model_instance_init(NULL, ...)` retorna `NULL` antes de leer cualquier campo del modelo.
7. Se comprueban los rangos/longitudes comprimidos de modelos y animaciones contra el tamaño real de sus secciones ROM; no se reserva usando tamaños derivados de una entrada truncada o negativa.
8. Se comprueba el resultado de DMA e inflación antes de normalizar o leer la estructura del modelo/animación.
9. Los fallos parciales de animación liberan únicamente los bloques realmente reservados y dejan `ObjectModel` en estado vacío para la limpieza común.
10. `free_3d_model()` no libera un modelo dejando una referencia colgante si la pila de ranuras alcanzase un límite inválido.
11. Se conserva la caché de texturas existente: su límite de 700 entradas se comprueba antes de escribir la nueva entrada.

## Compatibilidad que se conserva

- Package ID: `org.goldenballoon.mobile`.
- Nombre visible: `V4.7.1`.
- Código interno de fuente siguiente: `40732`.
- US 1.0: `libmain_us10.so` / `VERSION_us_v77`.
- US 1.1: `libmain.so` / `VERSION_us_v80`.
- ABIs de Android: ARM64 y ARMv7, según la configuración de distribución.
- Keystore, alias y contraseñas: permanecen externos; no se genera una firma nueva ni se incluyen secretos.
- No se eliminan perfiles, ROM, modos de juego, gestores ni recursos.

## Alcance de validación

Se incluyen pruebas estructurales de regresión para el incremento y rollback de las ranuras, los límites de caché, el retorno ante modelo nulo, la preservación de ambos perfiles y la identidad Android.

No se ejecutó compilación NDK/CMake, Gradle, Java/D8, empaquetado APK, ni una partida en dispositivo. El parche corrige defectos observables en la fuente y añade guardas de seguridad, pero la aceptación final de los 20 segundos de gameplay requiere probar US 1.0 en el dispositivo real. No se afirma haber verificado eso sin ejecutar el juego.


### Revisión adicional de robustez v77
- Se acotó la búsqueda del terminador de `ASSET_OBJECT_MODELS_TABLE` usando el tamaño real de la sección y se validaron los tamaños mínimos de las tablas de animación antes de usarlas.
- La reversión de una reserva no reduce el contador si otra carga anidada ya reservó un slot posterior: el hueco se devuelve a la pila libre sin ocultar entradas válidas.
- `gzip_size_uncompressed()` rechaza un encabezado no disponible antes de escribir a la dirección de destino.

- Las búsquedas de caché descartan entradas con ID coincidente pero puntero vacío o nulo; la liberación de una instancia también rechaza un `objModel` nulo.
