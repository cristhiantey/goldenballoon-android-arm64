# Golden Balloon V4.7 — parche 40707

Este parche conserva `versionName=V4.7`, incrementa `versionCode=40707` y mantiene el paquete `org.goldenballoon.mobile`.

## Corrección del flujo de Wizpig Cohete

- El solver de vuelo/agua se mantiene en la actualización de física, pero la geometría de la estela se genera ahora en `racerfx_update()`, después de intercambiar y reiniciar los búferes nativos de vértices/triángulos. Se evita escribir geometría antes del cambio de búfer y dibujar índices obsoletos.
- La estela selecciona el slot de turbo del corredor válido y conserva el punto de anclaje nativo `VEHICLE_ROCKET`; el solver acuático sigue usando `VEHICLE_HOVERCRAFT`.
- El contador de salida nativo (100) y la velocidad casi nula mantienen el cohete sin estela; en movimiento utiliza el tier de boost activo o los tiers rápidos nativos según la velocidad.
- Se validan el corredor, la tabla de boost, los tipos de boost, el propietario del efecto, las texturas y los límites de los búferes. Si faltan recursos o no cabe otra malla, el efecto se omite en vez de escribir fuera de los límites.
- Se conserva el orden de liberación de los actores visuales del selector antes de liberar su grupo de recursos, y se mantienen el identificador de paquete y el nombre de versión para la actualización Android.

## Pruebas realizadas en código

Se añade `tests/test_v47_patch_40707_rocket_lifecycle.py` y se actualizan las pruebas de contratos estáticos para exigir que el cohete no genere geometría durante la fase física. También se comprueban el anclaje, los límites de los buffers, el flujo de selección y los metadatos de compilación.

## Límites de validación

Estas verificaciones estáticas no equivalen a compilar el APK ni a jugar una carrera. En este entorno faltan Android SDK/NDK, Gradle y SDL2, y no hay un dispositivo Android conectado. Para instalar encima de una copia existente se necesita además la clave privada original de firma; este paquete entrega solo el código fuente.
