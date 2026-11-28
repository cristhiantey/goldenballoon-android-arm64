# Golden Balloon V4.7.1 · PATCH21

## Alcance

Esta entrega cambia únicamente el código fuente. Conserva el package ID `org.goldenballoon.mobile`, `GB_VERSION_NAME=V4.7.1` y la ruta de firma autorizada existente. El código interno predeterminado avanza a `40721`. No se adjunta APK ni se declara una compilación Android de dispositivo como superada.

## Correcciones aplicadas

- **Lobby nativo / partida rápida:** el bloqueo breve de entrada tras cambiar jugadores o región usa un contador propio, separado de `gMenuDelay`, y el lobby continúa dibujándose mientras consume entradas.
- **Volver desde CPU:** B durante la selección de personaje de CPU limpia la selección temporal y devuelve al lobby de multijugador.
- **Ajustes rápidos:** FPS/interpolación utiliza un ancla al control `Video.MotionSmoothing`; los accesos se desplazan hasta la vista concreta. Los botones son `Aplicar` y `Volver al juego`, y Restablecer está arriba, con paleta neutra/violeta. Las paletas rápidas quedaron restringidas a violeta, oro suave, azul acero y grafito, sin los temas naranja/rojo anteriores.
- **Controles táctiles:** la escala inicial y el nuevo perfil pasan al 125 %. El joystick sustituye el diseño tipo esfera-reloj por marcas direccionales y un emblema de mono original adaptativo; el acento utiliza una paleta compatible con el tema.
- **Wizpig Cohete:** L añade elevación limitada en el camino de física aérea/tierra; las pistas de agua conservan el solver nativo de hovercraft. La velocidad, el límite y el mapeo deben validarse también en juego real.
- **Audio:** con el limitador desactivado, el PCM pasa sin atenuación y la ganancia residual se restablece; se añadió una prueba tras una señal que activa el limitador. Esto no demuestra todavía que todos los casos de silencio de dispositivo estén resueltos.
- **Contenido:** la vista Tienda de mods se elimina de Ajustes y deja de crear vistas, consultas o tareas de miniaturas. Permanecen Mods, Texturas, Pistas y Legacy con importación local. La clase auxiliar de descarga verificada se conserva como módulo inactivo para no romper referencias/contratos anteriores; no se instancia desde la interfaz.

## Verificación y límites

Se incluyen contratos de regresión de código, prueba PCM portable y comprobación del servidor de señalización. Estos no equivalen a pruebas del juego en Android. La conexión P2P entre redes externas, NAT simétrico/CGNAT, relay real, audio del dispositivo, navegación táctil y física de L requieren validación con dos dispositivos y redes reales. El servicio de señalización por sí solo no transporta los paquetes de juego ni sustituye un relay/TURN.
