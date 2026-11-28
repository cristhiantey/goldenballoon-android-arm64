# Golden Balloon V4.7 · PATCH15 — búsqueda global, P2P y visuales de mods

## Cambios

- `versionCode` incrementado a **40715**. Se mantiene el nombre visible `V4.7` y el paquete `org.goldenballoon.mobile`; no se cambió la configuración de firma. Para que el APK sea una actualización sobre la instalación existente, la compilación debe firmarse con el keystore original autorizado del proyecto.
- La partida rápida ya no redirige silenciosamente a la creación/exploración nativa de salas cuando falta el servicio de señalización. En ese caso informa que hace falta configurar una URL HTTPS compartida; no inventa que encontró a otro jugador.
- Se incorpora una lista REST de salas rápidas incompletas, con búsqueda opcional por nombre. Solo se listan sesiones compatibles con versión, modo, aforo y huella exacta de ROM; la región no actúa como barrera. La lista expone nombre/aforo/estado pero nunca tokens de los jugadores.
- La interfaz deja a la vista el nombre, aforo de 2, 3 o 4 jugadores, preferencia de región (incluidos China/Asia y otras regiones), escaneo y salas disponibles. La selección de región es informativa/preferencia de relay, no un filtro geográfico.
- La cancelación de una búsqueda elimina al participante que se retira sin expulsar automáticamente al resto de una cola de 3/4 jugadores. Las reservas activas renuevan su presencia al seguir haciendo polling.
- En el transporte UDP directo se corrige una condición frágil: un ACK de prueba se aceptaba solo si llevaba el sello de la prueba más reciente, aunque se enviaban pruebas cada 500 ms. Respuestas válidas con más de 500 ms de latencia podían descartarse repetidamente. Ahora se acepta una respuesta reciente de hasta 3 segundos y se valida la antigüedad antes de actualizar la ruta. Se añadió prueba UDP de loopback para el caso de ACK retrasado.
- La tienda de mods/texturas muestra portadas y galería cuando el catálogo publica URLs HTTPS de imágenes; limita tamaño/tipo y evita seguir redirecciones. Si un elemento no aporta imágenes utilizables, mantiene una portada visual por categoría, en vez de mostrar un espacio vacío.
- Requisitos de catálogo se leen del lanzamiento y de la ficha (versión mínima/máxima, ROM, región, SHA-256, dependencias, conflictos, plataforma, memoria, formato, método y orden de carga cuando existan). Estado de compatibilidad diferenciado: incompatible, compatible condicional y pendiente de validar. El estado pendiente ya no se pinta como un resultado aprobado.

## Matching y conexión directa: límites y requisitos reales

El servicio de señalización incluido en `server/p2p-signaling` debe desplegarse en una **URL HTTPS pública** y ponerse en la configuración de ambos dispositivos. Sin un servicio compartido, los teléfonos en redes diferentes no pueden encontrarse entre sí. No se fija una dirección pública inventada ni se asume que el despliegue de este código ya existe.

La región seleccionada no impide coincidir entre Brasil, China, Europa o cualquier otro lugar; sí deben coincidir el build, el modo, el número de jugadores y la huella de ROM. El servicio de señalización organiza la sala y distribuye el estado inicial; no transporta los paquetes de carrera por HTTP.

El motor es direct-first mediante UDP/STUN y mapeo UPnP opcional. En redes donde el NAT simétrico, CGNAT o las políticas del operador bloqueen el establecimiento directo puede usarse el relay existente. No hay una implementación ICE/TURN completa, así que no se promete conexión UDP directa en toda red. La ruta de juego tiene que probarse entre dispositivos y operadores reales.

## Validación ejecutada en esta revisión

- Tests del servidor Node: emparejamiento por 2/3/4 jugadores, sala global, nombre, filtrado por ROM/aforo, salas llenas, cancelación de un participante y lease renovado.
- Prueba C host del datagrama UDP directo, validación del token/peer y ACK retrasado.
- Suite de regresión Python del repositorio y parseo sintáctico Java cuando terminan todas las comprobaciones.
- `bash -n` para el wrapper Android, sintaxis de Node y parsing XML.

**Límite de esta entrega:** este contenedor está sin SDK Android completo y no incluye `android.jar` ni el NDK Android completo; por tanto, aquí no se declara un APK compilado ni una prueba real entre dos teléfonos. El código fuente queda listo para compilar en el entorno Android de proyecto. Los informes de cierre subidos describen cierres solicitados/gestión de memoria y no contienen una traza específica de un fallo P2P.
