# Golden Balloon V4.7 — parche interno (versión visible V4.7)

Este parche conserva `versionName=V4.7` y usa `versionCode=40702` para que Android identifique una actualización por encima de la primera compilación 40701 de V4.7. No cambia el nombre visible a 4.8.

## Cambios
- `Content.BonusRacers` se sincroniza desde la cola de ajustes nativa al guardar el interruptor local. El menú del juego ya no vuelve a apagar la lista de Taj, Wizpig y Terry al regresar desde una carrera. Desactivar la opción vuelve a ocultarlos sin borrar el progreso desbloqueado.
- Wizpig en forma Corredor usa el clip original `WIZPIG_ANIM_WALK`, recorre el ciclo con acumulador y acelera la cadencia según el nivel de nitro, sin mostrar el mesh de escape de vehículo. El modelo Cohete y el destello son un poco mayores en escala de modelo, pero su pulso base baja; la intensidad sube moderadamente con la velocidad y el nivel de turbo.
- Terry en forma Vuelo acelera el clip original de aleteo según el nivel de turbo y deja de mostrar el efecto de nitro del vehículo.
- El menú del mando ahora alterna abrir/cerrar con el botón central. L1 y R1 recorren las pestañas de Ajustes, y la guía muestra esos mismos botones.
- Los trucos de Ajustes quedan organizados solo en dos pestañas: `Personajes` y `Poderes`. Los códigos nativos, globos, turbo y la fase cohete quedan agrupados en `Poderes`.

## Límites pendientes y validación
- No se incorporó un doble destello de alfombra específico para Taj: el render actual de BOOST tiene un único objeto/índice por corredor y necesita una ampliación de geometría/propiedad de render probada para duplicarlo correctamente. No se simula con una copia superpuesta que pueda causar artefactos.
- El parche no añade nuevos modelos ni convierte otro jefe en corredor jugable: requiere rig, físicas, identidad y guardado completos.
- Pruebas estáticas se incluyen en el repositorio. La compilación Android y la prueba física requieren el Android NDK y un dispositivo/ROM de prueba.
- Mantener el paquete y la firma de actualización exige la misma clave privada de publicación usada en la instalación existente; no se incluye en el código fuente.
