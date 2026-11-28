# Golden Balloon V4.7 — parche de mantenimiento 40703

`versionName=V4.7` permanece igual y `versionCode=40703`. El código interno pasa de `40702` a `40703` para que Android trate este paquete como una actualización posterior al parche V4.7 anterior. No se presenta como V4.8.

## Cambios de este parche

- Wizpig Corredor reproduce el clip nativo `WIZPIG_ANIM_WALK` con cadencia progresiva según la velocidad y mantiene la cadencia de cada nivel de turbo sin rebasar el límite de animación validado.
- El modelo de la forma Cohete aumenta ligeramente de escala (0.30 → 0.33). El destello inicial baja considerablemente (rango de escala 0.25–0.64), sube suavemente con la velocidad y el nivel del potenciador, y reutiliza los tipos FAST originales del juego para la estela azulada a velocidades más altas.
- La forma Cohete vuelve a pasar por el ajuste de rendimiento nativo de Wizpig calibrado con parámetros de avión (4 %); la lógica de boost/zip-pad sigue usando el temporizador de potenciador original, cuyo límite ya preserva los aumentos de velocidad.
- La detección de colisiones de la forma Cohete usa el radio y el perfil de candidatos de avión en vez del perfil del kart donante oculto. El cierre de física también aplica el ajuste nativo de Wizpig con calibración de avión y conserva los potenciadores de pista.
- Los controles táctiles pasan de tres a cinco estilos visuales, incluyen iconografía vectorial de flechas, rayo/acción y pausa, y un joystick con anillos, marcas direccionales y perilla resaltada. Se amplían los colores de acento. Los valores 0–2 y los perfiles HUD existentes siguen siendo válidos.
- En la forma Clásica, el turbo usa la variante de arte FAST de nivel equivalente cuando la velocidad sube, y reproduce un whoosh original una sola vez al comenzar cada potenciador; no repite sonido en cada fotograma.
- Se conserva la identidad Android y el nombre visible `V4.7`. Para actualizar desde `40702`, el empaquetador exige `versionCode > 40702`.

## No afirmado como completo

- No se ha creado un modelo 3D de auto exclusivo ni una nueva pintura de Wizpig clásico: los recursos del proyecto no proporcionan un modelo separado listo para esa transformación. Tampoco se inventa un nuevo sonido de motor; se mantienen los efectos existentes.
- Los cambios de física/cámara necesitan comprobación en carrera real: esta entrega se valida estáticamente y no incluye APK compilada.
- La firma de actualización solo se mantiene si el APK final se firma con la clave privada original. Esa clave no se empaqueta.
