# Golden Balloon V4.7 — parche 40705

Este parche conserva el nombre visible **V4.7** y utiliza `versionCode=40705` para que Android distinga esta compilación de mantenimiento de la anterior (`40704`). El `applicationId` permanece `org.goldenballoon.mobile`.

```text
versionName=V4.7
versionCode=40705
applicationId=org.goldenballoon.mobile
```

## Correcciones

- Cierra los selectores visuales de Taj, Wizpig y Terry antes de liberar el grupo de objetos de selección. Los módulos Wizpig/Terry mantenían punteros prestados a objetos del menú; liberarlos tarde podía dejar referencias inválidas al entrar en una pista.
- El selector de Wizpig solo ofrece Clásico y Cohete. La opción antigua Corredor no aparece en la interfaz; al migrar preferencias existentes, un valor guardado de corredor vuelve a Clásico y la forma Cohete se conserva.
- La estela visual del cohete usa siempre el punto de anclaje nativo `VEHICLE_ROCKET` (boquilla del cañón), incluso sobre agua. La resolución física de agua continúa utilizando el solver `VEHICLE_HOVERCRAFT`.
- El menú nativo P2P deja tres acciones: Partida rápida, Crear sala privada y Entrar a sala privada, más Volver. El flujo de entrar ya no permite saltarse la captura del código de cuatro caracteres.
- El servicio de señalización (versión de servicio 4.7.0; conserva el campo de protocolo cliente `build=4.6`) ofrece `GET /v1/relays`. Los clientes pueden enviar tiempos de conexión TCP observados para hosts permitidos. En partida rápida, el servidor evalúa las observaciones de los jugadores emparejados para devolver el mismo relay candidato a todos. La cola sigue siendo global por versión/protocolo, modo y capacidad; la región no bloquea el emparejamiento.

## Límites de validación

- La selección por latencia es una heurística basada en la apertura de conexión TCP al puerto de relay. No garantiza el RTT del tráfico real de carrera ni disponibilidad de terceros; la ruta directa UDP y su ping deben probarse entre dispositivos reales.
- No se agregan nuevos jefes como corredores jugables incompletos. Aunque hay recursos de jefe en los datos del juego, integrarlos de extremo a extremo requiere identidad, rig/animaciones, física, sonido y guardado.
- Debe probarse la selección seguida de carga de pista en Android real para confirmar que la corrección de ciclo de vida evita todos los cierres.
- La compilación completa no puede validarse en este entorno: faltan Android SDK/NDK, Gradle y SDL2 para la ruta nativa.
- Para instalar como actualización sobre una build existente debe conservarse la clave privada original de firma; el ZIP contiene solo fuente.
